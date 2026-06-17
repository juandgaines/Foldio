package com.plcoding.foldio.sync.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.plcoding.foldio.conflicts.domain.ConflictRecord
import com.plcoding.foldio.conflicts.domain.ConflictRepository
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.core.presentation.util.UiText
import com.plcoding.foldio.downloads.domain.DownloadRepository
import com.plcoding.foldio.downloads.domain.DownloadState
import com.plcoding.foldio.downloads.domain.DownloadStatus
import com.plcoding.foldio.filemanagement.domain.FileRepository
import com.plcoding.foldio.sync.domain.SyncPreferences
import com.plcoding.foldio.sync.domain.SyncRepository
import com.plcoding.foldio.sync.domain.SyncStatus
import com.plcoding.foldio.upload.domain.BackgroundUploadScheduler
import com.plcoding.foldio.upload.domain.UploadProgressObserver
import com.plcoding.foldio.upload.domain.UploadTerminalEvent
import com.plcoding.foldio.upload.domain.UploadRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.sync_discard_conflict_failed
import foldio.composeapp.generated.resources.sync_retry_enqueue_failed

/**
 * ViewModel for the Sync tab (W5a-1 shell + durable activity feed — ADR-017).
 *
 * Scope contract (AC-W5a-1-003): this VM does NOT own the SSE lifecycle. The
 * connection is opened by the long-lived `SyncEventDispatcher` (a Koin
 * `single` started at app launch), so subscribing to [SyncRepository.status]
 * here is a pure read — it never opens or closes the socket. The VM:
 *  - mirrors `status` + `syncWifiOnly` into [SyncState] for the header/banners,
 *  - tracks whether at least one [SyncStatus.SYNCED] has been seen (to pick
 *    the empty-state copy — AC-W5a-1-011/012),
 *  - owns the selected scope chip (AC-W5a-1-009),
 *  - forwards the Retry action to [SyncRepository.retry] (AC-006-105),
 *  - projects the DURABLE upload-activity feed into [SyncState] (ADR-017): one
 *    collector on `UploadProgressObserver.observeActivity()` →
 *    [SyncActivityAggregator.setActivity]. The feed is derived from the
 *    persisted `pending_uploads` table ⨝ live work-state, so Queued / Uploading
 *    / Failed uploads survive process death and stay retryable. A completed
 *    upload's row is deleted, so it disappears from the feed (no Done state).
 *
 * Observation bootstraps on the FIRST collection of [state] via the `.onStart{}`
 * operator (AC-W5a-1-004), guarded by [hasLoadedInitialData]. The
 * `SharingStarted.WhileSubscribed(SUBSCRIPTION_TIMEOUT_MS)` grace window keeps
 * the single collector set alive across short configuration changes (REL-001);
 * the flag prevents a SECOND set from being launched on >5s re-entry (the
 * collectors are rooted in `viewModelScope`, not in the `stateIn` upstream, so
 * they outlive the upstream's cancellation — re-running `.onStart{}` unguarded
 * would accumulate duplicate collectors per re-entry, ERR-W5a-002). The
 * `initialValue` is seeded from the hot status StateFlow's current value so the
 * header is correct on the very first frame (ERR-W5a-004).
 *
 * The [aggregator] is a DI `single` (not owned here): the Sync screen is
 * recreated on tab re-entry but must keep its latest activity snapshot across
 * those recreations. The VM merely feeds it and mirrors its [SyncActivityState]
 * into [SyncState].
 *
 * SEC-001/002: the VM reads only `uploadId`, `displayName`, `sizeBytes`,
 * `parentId`, `fraction`, and the persisted `errorCode` — never file content or
 * keys — and never logs them.
 *
 * The transient terminal-snackbar path (`observe()` with first-emission dedup)
 * is owned elsewhere (the global batch-upload sheet) and is NOT consumed here:
 * the durable feed populates the LIST only, so there is no ghost-snackbar storm
 * on cold start (ADR-017 — snackbars and the list are deliberately separate).
 */
class SyncViewModel(
    private val syncRepository: SyncRepository,
    private val syncPreferences: SyncPreferences,
    private val uploadProgressObserver: UploadProgressObserver,
    private val aggregator: SyncActivityAggregator,
    private val uploadScheduler: BackgroundUploadScheduler,
    private val uploadRepository: UploadRepository,
    private val fileRepository: FileRepository,
    private val conflictRepository: ConflictRepository,
    private val downloadRepository: DownloadRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(
        SyncState(status = syncRepository.status.value),
    )

    /**
     * In-VM cache mapping a `parentId` → its resolved folder display name
     * (sync-rows-spec §0 — the first metadata segment is the FOLDER name). Filled
     * lazily by [resolveFolderNames] via `FileRepository.getCachedItem`; read by
     * [withResolvedFolders] when projecting the aggregator state into [SyncState].
     * A plain mutable map guarded by the single-threaded `viewModelScope` Main
     * dispatcher (all reads/writes happen inside Main-confined flow collectors and
     * launches) — no `null` value is ever cached, so a miss always re-attempts.
     */
    private val folderNameCache = mutableMapOf<String, String>()

    /**
     * parentIds with an in-flight [resolveFolderNames] request, so a burst of
     * activity emissions for the same folder doesn't fan out duplicate lookups.
     */
    private val resolvingParentIds = mutableSetOf<String>()

    /**
     * In-VM cache mapping a conflict's `fileId` → its resolved file display name
     * (W5a-4). Filled lazily by [resolveConflictFileNames] via
     * `FileRepository.getCachedItem`; read by [republishConflicts] when projecting
     * the conflict feed into [SyncState]. Separate from [folderNameCache] because
     * conflicts key on the FILE id (the conflicting file itself), whereas transfer
     * rows key on the destination FOLDER id. Same single-threaded-Main discipline:
     * never caches `null`, so a miss always re-attempts.
     */
    private val fileNameCache = mutableMapOf<String, String>()

    /** fileIds with an in-flight [resolveConflictFileNames] request (de-dup). */
    private val resolvingFileIds = mutableSetOf<String>()

    /**
     * fileIds we have already seen via the durable conflict feed. Used by
     * [observeConflicts] to fire a foreground WARNING snackbar exactly once
     * per NEW conflict arrival (AC-W5p-B-048) while staying silent for the
     * cold-start backlog. The first emission seeds this set without firing
     * any snackbar (mirrors the first-emission flush pattern documented in
     * [[feedback_first_emission_flush_workinfos_flow]]). Same single-threaded
     * Main confinement as the name caches.
     */
    private val snackbarFiredFileIds = mutableSetOf<String>()

    /** Tracks whether [observeConflicts] has processed its first emission. */
    private var hasSeededConflictSnackbarDedup = false

    /**
     * Latest open-conflict snapshot from `observeConflicts()`, held so a folder/
     * file-name resolution that lands AFTER the feed tick can re-stamp the same
     * set without re-reading the feed. Only `STATUS_DETECTED` / `STATUS_RESOLVING`
     * records reach here — [observeConflicts] filters out `STATUS_RESOLVED`
     * (AC-W5a-4-006). The list is the single source of truth for [SyncState.conflicts].
     */
    private var latestConflicts: List<ConflictRecord> = emptyList()

    /**
     * Guards against launching a SECOND set of collectors on screen re-entry.
     * The observation collectors are rooted in `viewModelScope` (via `.launchIn`),
     * NOT in the `stateIn` upstream — so when `WhileSubscribed(5s)` cancels the
     * upstream after the screen leaves for >5s, the collectors survive. Without
     * this flag the next subscription would run `.onStart {}` again and launch a
     * duplicate set, accumulating one extra per re-entry. The flag makes the
     * bootstrap one-shot for the VM's lifetime.
     */
    private var hasLoadedInitialData = false

    val state: StateFlow<SyncState> = _state
        .onStart {
            if (!hasLoadedInitialData) {
                observeStatus()
                observeWifiOnly()
                observeActivity()
                observeAggregate()
                observeConflicts()
                observeDownloads()
                observeRefreshing()
                hasLoadedInitialData = true
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(SUBSCRIPTION_TIMEOUT_MS),
            initialValue = _state.value,
        )

    private val eventChannel = Channel<SyncEvent>()
    val events = eventChannel.receiveAsFlow()

    fun onAction(action: SyncAction) {
        when (action) {
            SyncAction.OnRetryClick -> syncRepository.retry()
            is SyncAction.OnChipSelected -> {
                _state.update { it.copy(selectedChip = action.chip) }
            }
            is SyncAction.OnCancelTransfer -> cancelTransfer(action.uploadId)
            is SyncAction.OnRetryFailed -> retryFailed(listOf(action.uploadId))
            is SyncAction.OnClearFailed -> clearFailed(listOf(action.uploadId))
            SyncAction.OnRetryAllFailed ->
                retryFailed(_state.value.failed.map { it.uploadId })
            SyncAction.OnClearAllFailed ->
                clearFailed(_state.value.failed.map { it.uploadId })
            is SyncAction.OnConflictClick -> {
                // W5' wire-up (AC-W5p-B-001) — replaces the W5a-4 no-op stub.
                // Emits a one-shot event the SyncRoute translates into a modal
                // dialog nav action. The row stays in the Sync feed until SSE
                // clears it post-resolution (ADR-017 — feed is the SoT).
                viewModelScope.launch {
                    eventChannel.send(SyncEvent.OpenConflictResolution(action.fileId))
                }
            }
            is SyncAction.OnCancelDownload -> cancelDownload(action.fileId)
            is SyncAction.OnRetryDownload ->
                retryDownload(action.fileId, action.versionId, action.displayName)
            is SyncAction.OnDiscardConflict -> discardConflict(action.fileId)
        }
    }

    /** Local-only discard — accept server version, drop local edit; failure is surfaced so the user can retry (ADR-017). */
    private fun discardConflict(fileId: String) {
        viewModelScope.launch {
            try {
                val result = conflictRepository.discardLocal(fileId)
                if (result is Result.Failure) {
                    eventChannel.send(
                        SyncEvent.ShowError(
                            UiText.Resource(Res.string.sync_discard_conflict_failed),
                        ),
                    )
                }
            } catch (e: Throwable) {
                coroutineContext.ensureActive()
                eventChannel.send(
                    SyncEvent.ShowError(
                        UiText.Resource(Res.string.sync_discard_conflict_failed),
                    ),
                )
            }
        }
    }

    /**
     * Cancel the in-flight download for [fileId] (the row's × affordance). Routes
     * to [DownloadRepository.cancelDownload], which aborts the transfer and drops
     * partial bytes — the row disappears from the next `observeDownloads()`
     * emission (no optimistic view-side removal; the feed is the single source of
     * truth). `cancelDownload` is best-effort and does not return a result, so
     * there is no failure path to surface. `CancellationException` propagates so
     * VM teardown cancels cleanly.
     */
    private fun cancelDownload(fileId: String) {
        viewModelScope.launch {
            try {
                downloadRepository.cancelDownload(fileId)
            } catch (e: Throwable) {
                coroutineContext.ensureActive()
                // Best-effort — the durable feed reconciles on the next emission.
            }
        }
    }

    /**
     * Retry a FAILED download by re-queuing it for the same version
     * ([DownloadRepository.queueDownload] is idempotent). The row reclassifies
     * Failed→Queued/Downloading via the next `observeDownloads()` emission, so no
     * optimistic mutation is needed. On a `Result.Failure` a one-time
     * [SyncEvent.ShowError] is emitted so the failure is visible rather than
     * silently swallowed (mirrors the upload-retry path). `CancellationException`
     * propagates so VM teardown cancels cleanly.
     */
    private fun retryDownload(fileId: String, versionId: String, displayName: String) {
        viewModelScope.launch {
            try {
                // ARCH-001: pass the row's already-resolved name straight back so
                // the re-queue never re-resolves it from the file-management layer.
                val result = downloadRepository.queueDownload(fileId, versionId, displayName)
                if (result is Result.Failure) {
                    eventChannel.send(
                        SyncEvent.ShowError(
                            UiText.Resource(Res.string.sync_retry_enqueue_failed),
                        ),
                    )
                }
            } catch (e: Throwable) {
                coroutineContext.ensureActive()
                eventChannel.send(
                    SyncEvent.ShowError(
                        UiText.Resource(Res.string.sync_retry_enqueue_failed),
                    ),
                )
            }
        }
    }

    /**
     * Retry the given failed [uploadIds], routing each by its persisted
     * [SyncFailedRow.errorCode] (AC-W5a-3-014/018).
     *
     *  - A row whose code is [SESSION_EXPIRED_CODE] has a DEAD server session
     *    (past its `expiresAt`): re-enqueuing the Worker would just re-resume the
     *    dead session and fail again. Instead we call [UploadRepository.reinitiate],
     *    which opens a FRESH session, reuses the existing temp cipher blob, and
     *    re-enqueues on the new id (no re-encryption — see `reinitiate` KDoc).
     *  - Any other code is a normal resumable failure (checksum, file-too-large,
     *    transient network): we keep the existing [BackgroundUploadScheduler]
     *    re-enqueue, which resumes from `lastSuccessfulChunk + 1`.
     *
     * A row that is no longer in [SyncState.failed] (e.g. it cleared between the
     * tap and this launch) is skipped — its `errorCode` is unknown, so we cannot
     * route it; the durable feed is the source of truth and will not show it.
     *
     * The row is NOT removed optimistically — the durable feed is the single
     * source of truth (ADR-017): a successful retry reclassifies the
     * `pending_uploads` row Queued→Uploading via the next `observeActivity()`
     * emission, so the row updates in place. On failure (a thrown error OR a
     * `Result.Failure` from `reinitiate`) the row stays Failed and a one-time
     * [SyncEvent.ShowError] is emitted so the failure is visible (REL-W5a-3-004)
     * rather than silently swallowed.
     *
     * The master key is NOT touched here — the Worker reads it independently via
     * `WorkerMasterKeyProvider` (ADR-011 / SEC-W5a-3-003). Per-id failures do not
     * abort the loop (AC-W5a-3-016); `CancellationException` is rethrown so VM
     * teardown cancels in-flight retries cleanly (ERR-W5a-3-008). For "Retry all"
     * a single aggregate error is surfaced if at least one retry failed (one
     * snackbar, not one per failing row).
     */
    private fun retryFailed(uploadIds: List<String>) {
        if (uploadIds.isEmpty()) return
        // Snapshot the failed rows once so each id's errorCode is resolvable for
        // routing (reinitiate vs re-enqueue) without re-reading the live state.
        val failedById = _state.value.failed.associateBy { it.uploadId }
        viewModelScope.launch {
            var anyFailed = false
            for (uploadId in uploadIds) {
                val row = failedById[uploadId] ?: continue
                try {
                    if (row.errorCode == SESSION_EXPIRED_CODE) {
                        // Dead session — open a fresh one; a Result.Failure leaves
                        // the dead row intact so the user can retry again.
                        val result = uploadRepository.reinitiate(uploadId)
                        if (result is Result.Failure) anyFailed = true
                    } else {
                        // Normal resumable failure — resume from the last chunk.
                        uploadScheduler.enqueueUpload(uploadId)
                        // Clear the persisted error so the durable feed
                        // reclassifies the row Failed→Queued immediately. On
                        // Android this is cosmetic (WorkInfo flips to ENQUEUED
                        // right away), but the iOS feed classifies purely by
                        // `lastErrorCode != null`, so without this the row stays
                        // in the Failed section until BGTask next wakes. Cleared
                        // AFTER enqueue so a throwing enqueue leaves the code
                        // intact and the row stays Failed (reinitiate already
                        // clears it by replacing the row wholesale).
                        uploadRepository.clearErrorCode(uploadId)
                    }
                } catch (e: Throwable) {
                    coroutineContext.ensureActive()
                    anyFailed = true
                }
            }
            if (anyFailed) {
                eventChannel.send(
                    SyncEvent.ShowError(
                        UiText.Resource(Res.string.sync_retry_enqueue_failed),
                    ),
                )
            }
        }
    }

    /**
     * Clear (per-row ×) or Clear all the given failed [uploadIds] — DESTRUCTIVE
     * under the durable model (ADR-017). A "Clear" is the user giving up on a
     * dead upload that never committed a server file, so it must DELETE the
     * durable `pending_uploads` record (+ temp cipher file) via
     * [UploadRepository.cancel]; a view-only removal would just reappear on the
     * next `observeActivity()` emission. The row vanishes from the feed once the
     * delete lands — no optimistic view-side removal is needed (and none is
     * possible: the aggregator is a pure projection of the durable feed).
     *
     * `cancel` is best-effort + idempotent (it also does a best-effort server
     * cancel for a never-completed upload, which is correct here). Per-id failures
     * do not abort the loop. We do not surface a snackbar on a failed clear: the
     * row simply persists and the user can clear again. `CancellationException`
     * propagates so VM teardown cancels cleanly.
     */
    private fun clearFailed(uploadIds: List<String>) {
        if (uploadIds.isEmpty()) return
        viewModelScope.launch {
            for (uploadId in uploadIds) {
                try {
                    uploadRepository.cancel(uploadId)
                } catch (e: Throwable) {
                    coroutineContext.ensureActive()
                    // Best-effort — the row stays in the feed; the user retries the clear.
                }
            }
        }
    }

    /**
     * Cancel the in-flight upload for [uploadId] (the row's × affordance). Routes
     * to [UploadRepository.cancel], which aborts the transfer and DELETES the
     * durable `pending_uploads` record (+ temp cipher file) — the row disappears
     * from the next `observeActivity()` emission (ADR-017). No optimistic
     * view-side removal: the durable feed is the single source of truth. We do
     * not surface a snackbar on cancel failure (the upload either already
     * terminated or the next feed tick reconciles). `CancellationException`
     * propagates (via [ensureActive]) so VM teardown cancels cleanly; any other
     * throwable is swallowed — cancel is best-effort and must never crash the VM
     * (code-review note 1). The durable feed re-emits to reflect the actual
     * deletion regardless of whether this call threw.
     */
    private fun cancelTransfer(uploadId: String) {
        viewModelScope.launch {
            try {
                uploadRepository.cancel(uploadId)
            } catch (e: Throwable) {
                coroutineContext.ensureActive()
                // Best-effort — the durable feed reconciles on the next emission.
            }
        }
    }

    /**
     * Project the [aggregator]'s [SyncActivityState] into [SyncState], stamping
     * each row's resolved [SyncTransferRow.folderName] / [SyncFailedRow.folderName]
     * from [folderNameCache] (sync-rows-spec §0). Rows whose `parentId` is not yet
     * cached render with no folder segment until [resolveFolderNames] fills it on a
     * later emission — the row is shown IMMEDIATELY, never blocked on the lookup.
     */
    private fun SyncActivityState.withResolvedFolders(): Pair<List<SyncTransferRow>, List<SyncFailedRow>> {
        val resolvedTransfers = transfers.map { row ->
            val name = row.parentId?.let { folderNameCache[it] }
            if (name != null) row.copy(folderName = name) else row
        }
        val resolvedFailed = failed.map { row ->
            val name = row.parentId?.let { folderNameCache[it] }
            if (name != null) row.copy(folderName = name) else row
        }
        return resolvedTransfers to resolvedFailed
    }

    /**
     * Resolve the folder name for every still-unresolved `parentId` in
     * [parentIds] via `FileRepository.getCachedItem` — a ROOM-ONLY lookup that
     * never hits the network (the parent folder is already in the local cache
     * because the user navigated into it to start the upload). A cache miss
     * (`null`) is left unresolved — the row simply keeps showing no folder
     * segment rather than a broken one. De-duped via [resolvingParentIds] so a
     * burst of emissions for one folder triggers a single lookup. Confined to
     * [viewModelScope]'s Main dispatcher, so the cache/set mutations need no extra
     * synchronisation.
     */
    private fun resolveFolderNames(parentIds: Set<String>) {
        val pending = parentIds.filter {
            it !in folderNameCache && it !in resolvingParentIds
        }
        if (pending.isEmpty()) return
        resolvingParentIds += pending
        viewModelScope.launch {
            for (parentId in pending) {
                fileRepository.getCachedItem(parentId)?.let { item ->
                    folderNameCache[parentId] = item.name
                }
                resolvingParentIds -= parentId
            }
            // Re-project so rows for the now-resolved folders pick up their name.
            republishWithResolvedFolders()
        }
    }

    /** Re-stamp folder names onto the current rows (after a resolution lands). */
    private fun republishWithResolvedFolders() {
        val (transfers, failed) = aggregator.state.value.withResolvedFolders()
        _state.update { it.copy(transfers = transfers, failed = failed) }
    }

    /**
     * Mirrors `SyncRepository.status` into [SyncState] and latches
     * [SyncState.hasSyncedAtLeastOnce] on the first [SyncStatus.SYNCED] (so the
     * empty body switches from "No syncs yet" to "Everything is up to date").
     */
    private fun observeStatus(): Job =
        syncRepository.status
            .onEach { status ->
                _state.update {
                    it.copy(
                        status = status,
                        hasSyncedAtLeastOnce =
                            it.hasSyncedAtLeastOnce || status == SyncStatus.SYNCED,
                    )
                }
            }
            .launchIn(viewModelScope)

    /** Mirrors the Wi-Fi-only preference into [SyncState] (AC-006-103). */
    private fun observeWifiOnly(): Job =
        syncPreferences.syncWifiOnly
            .onEach { wifiOnly ->
                _state.update { it.copy(wifiOnly = wifiOnly) }
            }
            .launchIn(viewModelScope)

    /**
     * Feeds the DURABLE upload-activity snapshot into the [aggregator] (ADR-017).
     * `observeActivity()` re-emits the full `pending_uploads` ⨝ work-state list
     * on every change (and on cold start), so a single `setActivity` projection
     * fully describes the Transferring / Queued / Failed feed — Queued / Failed
     * rows survive process death and stay retryable.
     *
     * This must NOT fire snackbars — the durable feed populates the LIST only;
     * the transient terminal snackbar path (`observe()` first-emission dedup)
     * lives in the global batch sheet and is untouched (ADR-017). If the feed
     * errors the section is simply absent — the empty body still renders
     * (REL-002), so the collector swallows upstream failures rather than crashing
     * the screen.
     */
    private fun observeActivity(): Job =
        uploadProgressObserver.observeActivity()
            .catch { /* REL-002 — feed failure must not blank the screen. */ }
            .onEach { activities -> aggregator.setActivity(activities) }
            .launchIn(viewModelScope)

    /**
     * Mirrors the [aggregator]'s [SyncActivityState] into [SyncState] (the
     * transfer + failed rows + the derived counts that drive the chip badges and
     * footer pill). Kept as a one-way projection so the aggregate fraction can
     * never drift from the row map (PERF-003).
     */
    private fun observeAggregate(): Job =
        aggregator.state
            .onEach { activity ->
                // Stamp already-cached folder names onto the rows; rows whose
                // parentId isn't cached yet render with no folder segment until
                // resolveFolderNames fills it (the row is never blocked on the
                // lookup — sync-rows-spec §0).
                val (transfers, failed) = activity.withResolvedFolders()
                _state.update {
                    it.copy(
                        transfers = transfers,
                        failed = failed,
                        transferringCount = activity.activeCount,
                        queuedCount = activity.queuedCount,
                        transfersFailedCount = activity.failedCount,
                        transfersTotalCount = activity.totalCount,
                        transfersAggregateFraction = activity.aggregateFraction,
                    )
                }
                // Fire-and-forget resolution for any parentId we haven't resolved
                // yet (across both sections). De-duped inside resolveFolderNames.
                val unresolvedParents = buildSet {
                    activity.transfers.forEach { it.parentId?.let(::add) }
                    activity.failed.forEach { it.parentId?.let(::add) }
                }
                if (unresolvedParents.isNotEmpty()) {
                    resolveFolderNames(unresolvedParents)
                }
            }
            .launchIn(viewModelScope)

    /**
     * Projects `ConflictRepository.observeConflicts()` into [SyncState.conflicts]
     * (W5a-4). The durable Room feed re-emits the full conflict list on every
     * change (and on cold start), so a single projection fully describes the
     * Conflicts section. Only OPEN conflicts (`STATUS_DETECTED` / `STATUS_RESOLVING`)
     * are surfaced — `STATUS_RESOLVED` rows are filtered out so a resolved conflict
     * does not increment the count or render a stale row (AC-W5a-4-006/017). Upsert
     * semantics in the data layer guarantee one record per `fileId`, so the section
     * never double-counts a re-detected file (ERR-W5a-4-002).
     *
     * Each conflict's FILE display name is resolved from
     * `FileRepository.getCachedItem(fileId)` via the [fileNameCache] (same lazy,
     * fire-and-forget, never-block pattern as the folder-name resolution). A cache
     * miss renders the row with an empty name (the UI substitutes a generic
     * fallback) but never blocks the row.
     *
     * REL-W5a-4-001/016: a feed error must NOT blank the screen — `.catch {}`
     * swallows upstream failures so the Conflicts section simply falls back to
     * absent / the empty state, and the header + chips keep rendering. SEC-W5a-4-002:
     * `mineVersionId` / `theirsVersionId` are never read here — only `fileId`.
     */
    private fun observeConflicts(): Job =
        conflictRepository.observeConflicts()
            .catch { /* REL-W5a-4-016 — feed failure must not blank the screen. */ }
            .onEach { records ->
                latestConflicts = records.filter {
                    it.status == ConflictRecord.STATUS_DETECTED ||
                        it.status == ConflictRecord.STATUS_RESOLVING
                }
                // AC-W5p-B-048: fire a one-time WARNING snackbar for every conflict
                // fileId we have NOT seen before. The first observation is the
                // cold-start backlog — seed the dedup set silently and skip emission
                // so the user does not get a snackbar storm for pre-existing
                // unresolved conflicts (same pattern as the upload-terminal flush in
                // [[feedback_first_emission_flush_workinfos_flow]]). Subsequent
                // emissions surface a snackbar per new id, carrying the resolved
                // display name when available (or a generic fallback otherwise; the
                // route host swaps in the localised text).
                val currentIds = latestConflicts.map { it.fileId }.toSet()
                if (!hasSeededConflictSnackbarDedup) {
                    snackbarFiredFileIds += currentIds
                    hasSeededConflictSnackbarDedup = true
                } else {
                    val freshIds = currentIds - snackbarFiredFileIds
                    if (freshIds.isNotEmpty()) {
                        snackbarFiredFileIds += freshIds
                        viewModelScope.launch {
                            freshIds.forEach { fileId ->
                                eventChannel.send(
                                    SyncEvent.ShowConflictDetectedSnackbar(
                                        fileId = fileId,
                                        displayName = fileNameCache[fileId] ?: "",
                                    ),
                                )
                            }
                        }
                    }
                    // Prune ids that have disappeared from the feed so a re-detect
                    // of the same file LATER (post resolution) fires again.
                    snackbarFiredFileIds.retainAll(currentIds)
                }
                republishConflicts()
                // Fire-and-forget resolution for any fileId we haven't resolved yet.
                val unresolved = latestConflicts.map { it.fileId }.toSet()
                if (unresolved.isNotEmpty()) {
                    resolveConflictFileNames(unresolved)
                }
            }
            .launchIn(viewModelScope)

    /**
     * Projects `DownloadRepository.observeDownloads()` into [SyncState.downloads]
     * (W5b / ADR-018 unified transfers). The durable download feed re-emits the
     * full list on every change (and on cold start), so a single projection fully
     * describes the download rows. COMPLETED downloads are filtered out here — a
     * finished download leaves the IN-FLIGHT Sync feed for the Offline Files
     * screen; only QUEUED / DOWNLOADING / PAUSED / FAILED rows remain.
     *
     * The domain [DownloadState] is mapped to the presentation [SyncDownloadState]
     * at this boundary so the Sync UI never imports the downloads domain enum.
     *
     * REL: a feed error must NOT blank the screen — `.catch {}` swallows upstream
     * failures so the download rows simply fall away while the rest of the Sync
     * screen keeps rendering (mirrors the upload/conflict collectors).
     */
    private fun observeDownloads(): Job =
        downloadRepository.observeDownloads()
            .catch { /* REL — feed failure must not blank the screen. */ }
            .onEach { statuses ->
                val rows = statuses
                    .mapNotNull { it.toSyncDownloadRowOrNull() }
                _state.update { it.copy(downloads = rows) }
            }
            .launchIn(viewModelScope)

    /**
     * Projects refreshing pinned files into [SyncState.refreshing] (#282). Separate
     * from [observeDownloads] because their `downloads` row stays COMPLETED during
     * the refresh, so they'd otherwise be invisible to the feed.
     */
    private fun observeRefreshing(): Job =
        downloadRepository.observeRefreshing()
            .catch { /* REL — feed failure must not blank the screen. */ }
            .onEach { refreshing ->
                val rows = refreshing.map { r ->
                    SyncRefreshRow(
                        fileId = r.fileId,
                        displayName = r.displayName,
                        versionNumber = r.versionNumber,
                    )
                }
                _state.update { it.copy(refreshing = rows) }
            }
            .launchIn(viewModelScope)

    /**
     * Resolve the file display name for every still-unresolved `fileId` via
     * `FileRepository.getCachedItem` — a ROOM-ONLY lookup (the conflicting file is
     * already cached because the device synced it). A miss is left unresolved (the
     * row keeps showing the generic fallback). De-duped via [resolvingFileIds].
     * Confined to [viewModelScope]'s Main dispatcher, so the cache/set mutations
     * need no extra synchronisation.
     */
    private fun resolveConflictFileNames(fileIds: Set<String>) {
        val pending = fileIds.filter {
            it.isNotEmpty() && it !in fileNameCache && it !in resolvingFileIds
        }
        if (pending.isEmpty()) return
        resolvingFileIds += pending
        viewModelScope.launch {
            for (fileId in pending) {
                fileRepository.getCachedItem(fileId)?.let { item ->
                    fileNameCache[fileId] = item.name
                }
                resolvingFileIds -= fileId
            }
            republishConflicts()
        }
    }

    /**
     * Re-project [latestConflicts] into [SyncState.conflicts], stamping each row's
     * display name from [fileNameCache]. A `fileId` not yet cached projects an
     * empty [SyncConflictRow.displayName] — the row is shown IMMEDIATELY with the
     * UI's generic fallback, never blocked on the lookup.
     */
    private fun republishConflicts() {
        val rows = latestConflicts.map { record ->
            SyncConflictRow(
                fileId = record.fileId,
                displayName = fileNameCache[record.fileId] ?: "",
            )
        }
        _state.update { it.copy(conflicts = rows) }
    }

    companion object {
        const val SUBSCRIPTION_TIMEOUT_MS = 5_000L

        /**
         * The persisted error code for a session-expired upload — the value
         * produced by `UploadError.SessionExpired.toErrorCode()` (data layer) and
         * carried onto the Failed row as [SyncFailedRow.errorCode]. A Failed row
         * with this code routes Retry to [UploadRepository.reinitiate] (fresh
         * session) instead of [BackgroundUploadScheduler.enqueueUpload] (which
         * would just re-resume the dead session). Kept as a local constant rather
         * than importing `toErrorCode` — the data-layer mapper is off-limits to
         * presentation, and this is the same stable string `uploadErrorCodeToUiText`
         * already keys off (`upload/presentation/UploadErrorToUiText.kt`).
         */
        const val SESSION_EXPIRED_CODE = "SESSION_EXPIRED"
    }
}

/**
 * Map a domain [DownloadStatus] to its in-flight [SyncDownloadRow], or `null` for
 * a COMPLETED download (which leaves the Sync feed for the Offline Files screen —
 * ADR-018). The presentation [SyncDownloadState] mirror keeps the downloads
 * domain enum out of the Sync UI. The fraction is coerced to `0f..1f` for safety.
 */
private fun DownloadStatus.toSyncDownloadRowOrNull(): SyncDownloadRow? {
    val mapped = when (state) {
        DownloadState.QUEUED -> SyncDownloadState.Queued
        DownloadState.DOWNLOADING -> SyncDownloadState.Downloading
        DownloadState.PAUSED -> SyncDownloadState.Paused
        DownloadState.FAILED -> SyncDownloadState.Failed
        DownloadState.COMPLETED -> return null
    }
    return SyncDownloadRow(
        fileId = fileId,
        versionId = versionId,
        displayName = displayName,
        state = mapped,
        progressFraction = progressFraction.coerceIn(0f, 1f),
        sizeBytes = sizeBytes,
    )
}
