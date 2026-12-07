package com.plcoding.foldio.sync.data

import com.plcoding.foldio.auth.data.token.ForcedSessionTeardown
import com.plcoding.foldio.conflicts.domain.ConflictKind
import com.plcoding.foldio.conflicts.domain.ConflictRecord
import com.plcoding.foldio.conflicts.domain.ConflictRepository
import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.core.domain.util.onFailure
import com.plcoding.foldio.core.domain.util.onSuccess
import com.plcoding.foldio.core.logging.FoldioLogger
import com.plcoding.foldio.filemanagement.domain.FileItemChecker
import com.plcoding.foldio.filemanagement.domain.FileRepository
import com.plcoding.foldio.upload.domain.BackgroundUploadScheduler
import com.plcoding.foldio.upload.domain.PendingUploadQuery
import com.plcoding.foldio.sync.domain.SyncDispatcher
import com.plcoding.foldio.sync.domain.SyncDispatcherEvent
import com.plcoding.foldio.sync.domain.SyncEvent
import com.plcoding.foldio.sync.domain.SyncPreferences
import com.plcoding.foldio.sync.domain.SyncRepository
import com.plcoding.foldio.versioning.domain.VersionRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Long-lived consumer of [SyncRepository.events]. Translates SSE events into local
 * cache invalidations and auth teardowns, and surfaces one-shot UI signals via
 * [dispatcherEvents] for presentation-layer consumption.
 *
 * Implements [SyncDispatcher] (domain interface) so the presentation layer never
 * imports this data-layer class directly (ARCH-002).
 *
 * **Lifetime:** the collector launches in [init] on the shared
 * `ApplicationScopeQualifier` scope so it outlives every ViewModel and only stops
 * when the app process dies. The Koin binding is `createdAtStart = true` so the
 * dispatcher is constructed (and the collector starts) before any UI appears —
 * preserving the previous "explicit start() from initKoin" behavior without an
 * imperative call.
 *
 * Because the dispatcher is the only always-on subscriber to
 * [SyncRepository.events], its subscription is also what keeps the SSE socket
 * open via the repository's `WhileSubscribed` policy.
 *
 * **Wave 3 scope:**
 * - `ItemCreated` / `ItemUpdated` / `ItemDeleted` → `fileRepository.invalidateItem(id)`.
 * - `FullSyncRequired` → `invalidateAll()` then `GET /sync/status`; emits [SyncDispatcherEvent.FullSync]; then reconciles deleted uploads (D2 Path III) AND pinned-file freshness ([DownloadsAligner.reconcileAll], Phase J).
 * - `SessionRevoked` → [ForcedSessionTeardown] (incl. every `localDek`, ADR-038) + emit
 *   [SyncDispatcherEvent.SessionRevoked]. The
 *   SSE connection is torn down by the repository itself when this event arrives
 *   (the repository sets its internal `sessionRevoked` flag, which flips the
 *   gate combine and cancels the socket).
 * - Upload/Operation events → log only (Wave 4 consumers).
 * - `Unknown` → log only (ERR-001).
 */
internal class SyncEventDispatcher(
    private val syncRepository: SyncRepository,
    private val syncApiService: SyncApiService,
    private val fileItemChecker: FileItemChecker,
    private val syncPreferences: SyncPreferences,
    private val fileRepository: FileRepository,
    private val forcedSessionTeardown: ForcedSessionTeardown,
    private val conflictRepository: ConflictRepository,
    private val downloadsAligner: com.plcoding.foldio.downloads.data.DownloadsAligner,
    private val editEnvelopeAligner: com.plcoding.foldio.externaledit.data.EditEnvelopeAligner,
    private val versionRepository: VersionRepository,
    private val pendingUploads: PendingUploadQuery,
    // #299 — used to stop a LOCAL in-flight upload when an UPLOAD_CANCELLED SSE
    // arrives for one of this device's upload ids (cross-device cancel).
    private val backgroundUploadScheduler: BackgroundUploadScheduler,
    private val applicationScope: CoroutineScope,
    private val dispatchers: DispatcherProvider,
    private val logger: FoldioLogger,
) : SyncDispatcher {

    /**
     * One-shot UI signals. `DROP_OLDEST` because both event types are idempotent if
     * replayed, and conflation keeps a slow consumer from blocking collection.
     */
    private val _dispatcherEvents = Channel<SyncDispatcherEvent>(
        capacity = Channel.BUFFERED,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    override val dispatcherEvents: Flow<SyncDispatcherEvent> = _dispatcherEvents.receiveAsFlow()

    /**
     * Per-event-type receipt counter. Logged on every event so the user can
     * `adb logcat -s SyncDispatcher:I` and correlate the running totals
     * against the backend's `Sync event persisted: id=N type=…` log lines.
     * Helps triage multi-device sync drift (issue #111) where it's currently
     * impossible to tell whether the client missed an event or applied it
     * silently.
     */
    private val receivedCounts: MutableMap<String, Long> = mutableMapOf()
    private val countMutex = Mutex()

    init {
        applicationScope.launch {
            syncRepository.events.collect { event ->
                try {
                    logReceipt(event)
                    handle(event)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // One bad event must not kill the whole dispatcher — log and continue.
                    logger.debug(TAG, "Dispatcher handler failed for ${event::class.simpleName}", e)
                }
            }
        }
    }

    /**
     * Single-line per-event log with stable fields. Matches the backend's
     * `id=…` + `itemId=…` shorthand so a grep on either side lines up. The
     * `totals=` running map makes "did we miss any?" diagnosable at a glance.
     */
    private suspend fun logReceipt(event: SyncEvent) {
        val type = event::class.simpleName ?: "Unknown"
        val id = event.eventId
        val (itemId, parentId, operationId) = when (event) {
            is SyncEvent.ItemCreated -> Triple(event.itemId, event.parentId, null)
            is SyncEvent.ItemUpdated -> Triple(event.itemId, event.parentId, null)
            is SyncEvent.ItemDeleted -> Triple(event.itemId, null, null)
            is SyncEvent.ItemOperationFailed -> Triple(event.itemId, null, event.operationId)
            is SyncEvent.OperationProgress -> Triple(null, null, event.operationId)
            is SyncEvent.OperationCompleted -> Triple(null, null, event.operationId)
            is SyncEvent.OperationFailed -> Triple(null, null, event.operationId)
            else -> Triple(null, null, null)
        }
        countMutex.withLock {
            receivedCounts[type] = (receivedCounts[type] ?: 0L) + 1L
        }
        val totalsSnapshot = countMutex.withLock { receivedCounts.toMap() }
        logger.info(
            tag = TAG,
            message = buildString {
                append("RX ")
                append(type)
                append(" id=").append(id)
                append(" itemId=").append(itemId?.take(8) ?: "-")
                append(" parent=").append(parentId?.take(8) ?: "-")
                if (operationId != null) append(" op=").append(operationId.take(8))
                append(" totals=").append(totalsSnapshot)
            },
        )
    }

    private suspend fun handle(event: SyncEvent) {
        when (event) {
            // Phase 6c device triage (issue #155): CREATED + UPDATED route to
            // refreshItem (refetch-then-upsert) so Paging observes a single
            // atomic row update — no delete-then-reappear flicker. DELETED
            // stays on invalidateItem since the row really is gone. After the
            // refresh, the downloads aligner mirrors the new displayName onto
            // the downloads table (issue #150).
            is SyncEvent.ItemCreated -> refreshItem(event.itemId)
            is SyncEvent.ItemUpdated -> {
                refreshItem(event.itemId)
                // AC-005-017 / AC-005-020 / REL-002: a remote restore /
                // pin / unpin / cleanup surfaces as ITEM_UPDATED for the
                // file. Hand it to the version repo, which refreshes the
                // list ONLY when a `observeVersions(itemId)` subscriber is
                // active — satisfying ERR-008's "no network call when the
                // versions screen isn't open".
                runCatching {
                    withContext(dispatchers.io) {
                        versionRepository.onItemUpdated(event.itemId)
                    }
                }.onFailure {
                    if (it is CancellationException) throw it
                    logger.warn(TAG, "versionRepository.onItemUpdated failed for ${event.itemId}", it)
                }
            }
            is SyncEvent.ItemDeleted -> {
                // W5' D2 synthesis (Path X): if this client has a pending or
                // failed UPDATE upload for the deleted file (i.e. baseVersionId
                // != null on the pending row), surface a DeletedElsewhere
                // conflict BEFORE invalidating the local cache. The conflict
                // row carries the pending upload's metadata so the
                // ConflictResolutionDialog can show "your version: $size
                // $deviceName" without re-deriving anything.
                //
                // Only update-uploads (baseVersionId != null) qualify — a
                // brand-new file upload (baseVersionId == null) wouldn't have
                // surfaced as a conflict server-side either (no prior version
                // to race against), and a FILE_DELETED on a fileId we never
                // owned is just a normal cross-device delete.
                //
                // Helper lives on ConflictRepository so Paths II (initiate
                // 404) and III (FULL_SYNC_REQUIRED reconcile) share the same
                // upsert body; de-dup is implicit via the `conflicts` PK +
                // @Upsert.
                runCatching {
                    conflictRepository.synthesizeDeletedElsewhere(event.itemId)
                }.onSuccess { r ->
                    if (r is Result.Failure) {
                        logger.warn(
                            TAG,
                            "D2 Path X synthesis returned Failure for ${event.itemId}: ${r.error}",
                        )
                    }
                }.onFailure {
                    if (it is CancellationException) throw it
                    logger.warn(TAG, "D2 Path X synthesis threw for ${event.itemId}", it)
                }

                invalidate(event.itemId)
                runCatching {
                    withContext(dispatchers.io) {
                        downloadsAligner.onItemDeleted(event.itemId)
                    }
                }.onFailure {
                    if (it is CancellationException) throw it
                    logger.warn(TAG, "downloads aligner onItemDeleted failed for ${event.itemId}", it)
                }
                // ADR-026 §7 — drop the warm cache for the deleted item
                // (file + Room rows for every version). Sibling to the
                // downloads aligner above.
                runCatching {
                    withContext(dispatchers.io) {
                        editEnvelopeAligner.onItemDeleted(event.itemId)
                    }
                }.onFailure {
                    if (it is CancellationException) throw it
                    logger.warn(
                        TAG,
                        "edit-envelope aligner onItemDeleted failed for ${event.itemId}",
                        it,
                    )
                }
            }

            is SyncEvent.FullSyncRequired -> handleFullSync()

            is SyncEvent.SessionRevoked -> handleSessionRevoked()

            is SyncEvent.UploadProgress,
            is SyncEvent.OperationProgress,
            is SyncEvent.OperationCompleted,
            is SyncEvent.OperationFailed -> {
                // Wave 4 consumers — log only (AC-006-062, AC-006-073).
                logger.debug(TAG, "Deferred event ignored: ${event::class.simpleName}")
            }

            is SyncEvent.UploadCancelled -> handleUploadCancelled(event)

            is SyncEvent.ItemOperationFailed -> {
                // UPG-R4-006: log-only. Distinct from `OperationFailed` (which is a
                // batch-level failure) — per-item failures are surfaced through the
                // future per-item operation status UI, not by writing to Room here.
                // Bursts for the same `operationId` are naturally idempotent because
                // we never touch state (UPG-R4-007).
                logger.debug(
                    TAG,
                    "ITEM_OPERATION_FAILED itemId=${event.itemId} " +
                        "operationId=${event.operationId} errorCode=${event.errorCode}",
                )
            }

            is SyncEvent.FileVersionConflictDetected -> handleConflictDetected(event)
            is SyncEvent.FileVersionConflictResolved -> handleConflictResolved(event)

            is SyncEvent.Unknown -> {
                // ERR-001: silently discard unknown event types.
                logger.debug(TAG, "Unknown SSE event type=${event.raw} id=${event.eventId}")
            }
        }
    }

    private suspend fun invalidate(itemId: String) {
        withContext(dispatchers.io) {
            fileRepository.invalidateItem(itemId)
        }
    }

    /**
     * SSE ITEM_CREATED / ITEM_UPDATED handler: refetch the item and upsert it
     * (no delete-then-reappear flicker, issue #155). On success, mirrors any
     * relevant field changes onto the downloads row via [downloadsAligner]
     * (issue #150 — keeps Offline Files in step with renames).
     *
     * Failures are logged and absorbed; the dispatcher loop must not crash on
     * a single failed event (a transient network hiccup or 404 on a
     * just-deleted item is fine to ignore — the next REFRESH will reconcile).
     */
    private suspend fun refreshItem(itemId: String) {
        withContext(dispatchers.io) {
            try {
                fileRepository.refreshItem(itemId).onSuccess { item ->
                    runCatching { downloadsAligner.onItemUpserted(item) }
                        .onFailure {
                            if (it is CancellationException) throw it
                            logger.warn(TAG, "downloads aligner onItemUpserted failed for $itemId", it)
                        }
                    // ── Offline-edit data-loss guard (Issue #1 / ADR-026 §6).
                    // If THIS device has an unresolved local edit for the file
                    // (a pending IN_FLIGHT save-back or an AWAITING_CONFLICT_
                    // RESOLUTION row), a remote ITEM_UPDATED must NOT advance
                    // the local caches to the server's version — doing so would
                    // (a) swap the persistent cache out from under the pending
                    // upload via the Phase-J refresh enqueue and (b) evict the
                    // warm entry the local edit still needs, silently dropping
                    // the user's offline edit before its upload Worker can 409.
                    // `OpenEditGuard` only covers files open RIGHT NOW; the pin
                    // is cleared at edit-close, so the post-save/pre-upload
                    // window is otherwise unprotected. We still mirror the
                    // displayName above (onItemUpserted) — that never touches
                    // bytes or the version pointer — and let the conflict path
                    // surface once the Worker re-initiates on reconnect.
                    //
                    // Intentional double-guard with DownloadsAligner.maybeEnqueueRefresh
                    // (step-4b): the aligner's guard is independently required for
                    // the reconcileAll path (which bypasses this dispatcher-level
                    // refreshItem), and THIS guard is independently required to also
                    // skip editEnvelopeAligner.onItemVersionAdvanced below — which
                    // the aligner does not cover. Neither check is dead code.
                    val hasPendingLocalEdit = try {
                        // A pending_uploads row covers the post-initiate (online) case;
                        // hasPendingExternalEditUpload covers the offline / pre-initiate
                        // case (Issue 1) AND the reconnect race where SSE ITEM_UPDATED
                        // arrives before the save-back Worker re-initiates and creates
                        // the row.
                        pendingUploads.findByFileId(item.id) != null ||
                            backgroundUploadScheduler.hasPendingExternalEditUpload(item.id)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Throwable) {
                        // A probe failure must not crash the dispatcher; default
                        // to "no pending edit" so a transient DAO hiccup doesn't
                        // permanently freeze cache-advance for the file.
                        logger.warn(TAG, "offline-edit guard: pending-edit probe threw for ${item.id}", e)
                        false
                    }
                    if (hasPendingLocalEdit) {
                        logger.info(
                            TAG,
                            "ITEM_UPDATED cache-advance SKIP for ${item.id.take(8)} — " +
                                "unresolved local edit pending (offline-edit guard)",
                        )
                        return@onSuccess
                    }
                    // Phase J (issue #199) — proactive background refresh trigger.
                    // `item.currentVersionId` is already populated here (used by
                    // editEnvelopeAligner below), so no extra fetch. The aligner's
                    // budget gate decides whether to enqueue; it NEVER mutates the
                    // live downloads row (Slice 3/4 runner does that).
                    runCatching { downloadsAligner.onItemUpdated(item) }
                        .onFailure {
                            if (it is CancellationException) throw it
                            logger.warn(TAG, "downloads aligner onItemUpdated failed for $itemId", it)
                        }
                    // ADR-026 §7 — drop stale-version warm-cache entries
                    // for this file. The current version's entry (if any)
                    // survives; older versions are dead weight because the
                    // editor always pins open-time `currentVersionId`.
                    item.currentVersionId?.let { currentVersionId ->
                        runCatching {
                            editEnvelopeAligner.onItemVersionAdvanced(item.id, currentVersionId)
                        }.onFailure {
                            if (it is CancellationException) throw it
                            logger.warn(
                                TAG,
                                "edit-envelope aligner onItemVersionAdvanced failed for $itemId",
                                it,
                            )
                        }
                    }
                }.onFailure { error ->
                    logger.debug(TAG, "refreshItem failed for $itemId: $error")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                logger.warn(TAG, "refreshItem threw for $itemId", e)
            }
        }
    }

    private suspend fun handleFullSync() {
        // AC-006-080..084: clear cache, fetch fresh cursor, then let the mediator
        // re-populate on next access. All DB + network on io per PERF-001.
        //
        // NOTE: if getStatus() fails, the file browser is temporarily empty until
        // the user pulls to refresh. This is intentional — we do NOT issue a plain
        // items fetch without an event-id anchor (approved decision: AC-006-ERR-006).
        withContext(dispatchers.io) {
            fileRepository.invalidateAll()

            // No cursor dependency — must not be gated behind a slow/failing getStatus.
            reconcileDeletedUploads()

            syncApiService.getStatus()
                .onSuccess { status ->
                    val latest = status.latestEventId
                    // #199 cursor-reanchor triage (2026-06-10): log what the server
                    // actually returned so we can tell a genuine "no events" (null,
                    // which clears the cursor) apart from an unexpected null that
                    // would silently wipe the resume anchor after a FULL_SYNC.
                    logger.info(
                        TAG,
                        "Full-sync re-anchor: getStatus latestEventId=$latest pending=${status.pendingEventCount}",
                    )
                    if (latest != null) {
                        // Anchor our resume cursor so the next reconnect skips pre-fullsync events.
                        syncPreferences.setLastEventId(latest.toString())
                    } else {
                        // No events in the retention window. CLEAR the cursor (don't write
                        // "null"/"0") so the next reconnect omits Last-Event-ID and starts
                        // fresh — otherwise it would re-trigger FULL_SYNC_REQUIRED against a
                        // deleted id and loop (#199).
                        syncPreferences.clearLastEventId()
                    }
                    _dispatcherEvents.trySend(SyncDispatcherEvent.FullSync(success = true))
                }
                .onFailure { error ->
                    logger.debug(TAG, "Full-sync status fetch failed: $error")
                    _dispatcherEvents.trySend(SyncDispatcherEvent.FullSync(success = false))
                }

            // Phase J — pinned-file catch-up. FULL_SYNC_REQUIRED means we were
            // disconnected past the SSE replay window, so any number of
            // ITEM_UPDATED events for pinned (offline) files may have been
            // missed AND cannot be replayed. Walk the COMPLETED pins against the
            // freshly-synced server version (direct GET — no replay dependency)
            // and refresh the stale ones through the same budget gate. This is
            // what makes pinned bytes — not just item metadata — current again
            // on a foreground/reconnect after the window lapsed (ADR-026), so we
            // don't have to wait for the 15-min periodic worker. Best-effort:
            // reconcileAll absorbs its own per-pin failures.
            try {
                downloadsAligner.reconcileAll()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logger.warn(TAG, "Full-sync downloads reconcile failed", e)
            }
        }
    }

    /**
     * W5' D2 Path III reconcile. Lists pending update-uploads
     * (`baseVersionId != null`) and probes the server for each fileId. If the
     * server returns 404, calls [ConflictRepository.synthesizeDeletedElsewhere]
     * to mint a `DeletedElsewhere` conflict; 200 → no-op; other errors → log
     * and skip the row (don't block siblings).
     *
     * Fan-out via `coroutineScope { async }` because N is small (typically
     * 0-3) and the per-row GET is independent — sequential would add
     * unnecessary latency on the reconnect path.
     */
    private suspend fun reconcileDeletedUploads() {
        val pending = try {
            pendingUploads.findAllWithBaseVersionId()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            logger.warn(TAG, "Path III: findAllWithBaseVersionId threw", e)
            return
        }
        if (pending.isEmpty()) return

        try {
            coroutineScope {
                pending.map { row ->
                    async { checkAndSynthesizeIfDeleted(row.fileId) }
                }.awaitAll()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            // Defensive — per-row work is already wrapped in try/catch inside
            // checkAndSynthesizeIfDeleted, but if a sibling's CancellationException
            // tears down the scope, we still want to log instead of bubbling out
            // and breaking the dispatcher loop.
            logger.warn(TAG, "Path III: reconcile fan-out failed", e)
        }
    }

    /**
     * Per-fileId D2 Path III worker. `GET /files/{id}` → 404 calls into the
     * shared synthesis helper; 200 is a no-op; any other failure is logged.
     */
    private suspend fun checkAndSynthesizeIfDeleted(fileId: String) {
        try {
            when (val r = fileItemChecker.exists(fileId)) {
                is Result.Success -> if (!r.data) {
                    // server says it's gone — the D2 condition.
                    when (val s = conflictRepository.synthesizeDeletedElsewhere(fileId)) {
                        is Result.Success -> logger.info(
                            TAG,
                            "D2 Path III synthesis for fileId=$fileId -> ${s.data}",
                        )
                        is Result.Failure -> logger.warn(
                            TAG,
                            "D2 Path III synthesis returned Failure for $fileId: ${s.error}",
                        )
                    }
                } // else: still there — no D2 condition
                is Result.Failure -> {
                    // Transient error — log + skip so siblings still run.
                    // NOT_FOUND is folded into `Success(false)` upstream, so any
                    // Failure here is genuinely non-404.
                    logger.debug(
                        TAG,
                        "Path III: exists($fileId) failed, skipping: ${r.error}",
                    )
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            logger.warn(TAG, "Path III: checkAndSynthesizeIfDeleted threw for $fileId", e)
        }
    }

    private suspend fun handleConflictDetected(event: SyncEvent.FileVersionConflictDetected) {
        // UPG-R4-010 / -011: PK on `fileId` makes the upsert idempotent for a burst
        // of detect events for the same file. `detectedAt` falls back to the eventId
        // when the server omits a timestamp on this DTO path.
        withContext(dispatchers.io) {
            conflictRepository.upsertConflict(
                ConflictRecord(
                    fileId = event.fileId,
                    mineVersionId = event.mineVersionId,
                    detection = ConflictRecord.Detection.EditEdit(event.theirsVersionId),
                    kind = null,
                    status = ConflictRecord.STATUS_DETECTED,
                    detectedAt = event.mineModifiedAt
                        ?: event.theirsModifiedAt
                        ?: event.eventId,
                    mineDeviceName = event.mineDeviceName,
                    theirsDeviceName = event.theirsDeviceName,
                    mineSizeBytes = event.mineSizeBytes,
                    theirsSizeBytes = event.theirsSizeBytes,
                ),
            )
        }
    }

    private suspend fun handleConflictResolved(event: SyncEvent.FileVersionConflictResolved) {
        // UPG-R4-014 / -015: delete is a no-op on an empty row, so a resolved event
        // without a prior detect (e.g. fan-out received first on another device) is
        // silently ignored. UPG-R4-016: log the `newFileId` for the FINALIZED step
        // — the surfaced item itself arrives via a separate `ITEM_CREATED` event.
        val kind = event.kind
        if (kind is ConflictKind.KeepBoth.Finalized) {
            logger.debug(
                TAG,
                "Conflict ${event.fileId} resolved as KEEP_BOTH FINALIZED " +
                    "→ newFileId=${kind.newFileId}",
            )
        }
        withContext(dispatchers.io) {
            conflictRepository.deleteConflict(event.fileId)
        }
    }

    /**
     * #299 — an upload session was cancelled server-side (folder deleted, or
     * cancelled from another device). If [SyncEvent.UploadCancelled.uploadId]
     * matches a LOCAL in-flight pending upload, stop its Worker / BGTask
     * cleanly so this device halts within one event cycle (REL-Q001).
     * Otherwise the event is for a remote-only upload — log only, mutate
     * nothing. `parentId` may be `null` (root uploads); it is not consulted
     * here so existing consumers are unaffected.
     */
    private suspend fun handleUploadCancelled(event: SyncEvent.UploadCancelled) {
        val local = try {
            withContext(dispatchers.io) { pendingUploads.findByUploadId(event.uploadId) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            logger.warn(TAG, "UPLOAD_CANCELLED: findByUploadId threw for ${event.uploadId}", e)
            null
        }
        if (local == null) {
            // Remote-only session (another device's upload) — nothing local to
            // tear down. Log at debug and move on (AC-Q047).
            logger.debug(
                TAG,
                "UPLOAD_CANCELLED uploadId=${event.uploadId} reason=${event.reason} (no local row)",
            )
            return
        }
        logger.info(
            TAG,
            "UPLOAD_CANCELLED halting local upload uploadId=${event.uploadId} reason=${event.reason}",
        )
        try {
            backgroundUploadScheduler.cancelUpload(event.uploadId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            // Best-effort — a scheduler hiccup must not crash the dispatcher.
            logger.warn(TAG, "UPLOAD_CANCELLED: cancelUpload failed for ${event.uploadId}", e)
        }
    }

    private suspend fun handleSessionRevoked() {
        // The SSE socket is torn down by the repository when this event arrives —
        // it sets its internal `sessionRevoked` flag inside the SSE consumer, which
        // flips the upstream gate and cancels the callbackFlow. Here we tear the
        // session down like any forced logout and surface the UI signal.
        withContext(dispatchers.io) {
            forcedSessionTeardown.tearDown()
            // Drop the resume cursor so a future login starts fresh.
            syncPreferences.clearLastEventId()
        }
        _dispatcherEvents.trySend(SyncDispatcherEvent.SessionRevoked)
    }

    private companion object {
        const val TAG = "SyncDispatcher"
    }
}
