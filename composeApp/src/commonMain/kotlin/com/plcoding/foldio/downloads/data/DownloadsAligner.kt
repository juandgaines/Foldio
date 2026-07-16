package com.plcoding.foldio.downloads.data

import com.plcoding.foldio.core.logging.FoldioLogger
import com.plcoding.foldio.core.database.DownloadDao
import com.plcoding.foldio.core.database.RefreshBudgetDao
import com.plcoding.foldio.core.database.RefreshBudgetEntity
import com.plcoding.foldio.core.database.RefreshBudgetStatus
import com.plcoding.foldio.downloads.domain.BackgroundRefreshScheduler
import com.plcoding.foldio.downloads.domain.DownloadRepository
import com.plcoding.foldio.downloads.domain.DownloadState
import com.plcoding.foldio.downloads.domain.OpenEditGuard
import com.plcoding.foldio.filemanagement.domain.FileRepository
import com.plcoding.foldio.filemanagement.domain.Item
import com.plcoding.foldio.sync.domain.SyncPreferences
import com.plcoding.foldio.upload.domain.PendingUploadQuery
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.Result
import kotlin.time.Clock

/**
 * Bridges item-lifecycle changes (SSE-driven or local-action-driven) onto
 * the [DownloadRepository] / `downloads` Room table so the offline cache
 * stays aligned with the canonical item state.
 *
 * Why this exists: the `downloads` table mirrors a subset of `items`
 * (`displayName`, version pointer) for offline rendering, but historically had
 * no listener for item updates. So a renamed item would show its old name in
 * Offline Files forever, and a server-deleted item would leave an orphan
 * download row pointing at a file that no longer exists. (Phase 6c device
 * triage — issue #150.)
 *
 * Called from `SyncEventDispatcher` after the file repository has refreshed /
 * invalidated its own state. Each method is a no-op when the file isn't in
 * the user's downloads — keeping it idempotent across the (most common)
 * not-downloaded case.
 *
 * **Phase J (issue #199):** also the trigger for proactive background refresh
 * of pinned (offline) files. [onItemUpdated] (live, SSE-driven) and
 * [reconcileAll] (app-start catch-up) both run the SAME budget [maybeEnqueueRefresh]
 * gate, which — when every check passes — upserts a `refresh_budget` PENDING
 * row and asks the [scheduler] to drain it. **This class NEVER mutates the live
 * `downloads` row or calls `refreshDownload` directly** — that is exclusively
 * the Slice 3/4 runner's job, preserving the no-break-offline invariant
 * (ADR-026 §5): `refreshDownload` is the only writer of the row's
 * `(versionId, wrappedDek, localCiphertextPath)` triple and swaps it atomically.
 */
internal class DownloadsAligner(
    private val downloadDao: DownloadDao,
    private val downloadRepository: DownloadRepository,
    private val refreshBudgetDao: RefreshBudgetDao,
    private val openEditGuard: OpenEditGuard,
    // Issue #1 (offline-edit data-loss) — used to skip a proactive refresh
    // when the file has an unresolved local edit pending upload (see the
    // step-4b guard in maybeEnqueueRefresh).
    private val pendingUploads: PendingUploadQuery,
    private val syncPreferences: SyncPreferences,
    private val scheduler: BackgroundRefreshScheduler,
    private val bandwidthStore: RefreshBandwidthStore,
    private val fileRepository: FileRepository,
    private val logger: FoldioLogger,
    private val clock: Clock = Clock.System,
) {

    /**
     * Sync the downloads row's mirrored fields (currently just `displayName`)
     * to the freshly-refreshed [item]. Wired from SSE `ITEM_CREATED` /
     * `ITEM_UPDATED` (rename is folded into `ITEM_UPDATED` server-side per
     * `docs/backend-api/05-sse-events.md`).
     */
    suspend fun onItemUpserted(item: Item) {
        downloadDao.updateDisplayNameIfPresent(
            fileId = item.id,
            displayName = item.name,
        )
    }

    /**
     * Server confirmed deletion of the item — drop any persistent download
     * for it. Idempotent: `evictDownload` no-ops if the file isn't tracked.
     */
    suspend fun onItemDeleted(itemId: String) {
        downloadRepository.evictDownload(itemId)
    }

    /**
     * Phase J live trigger (issue #199). Wired from `SyncEventDispatcher.refreshItem`
     * right after [onItemUpserted] — when the server advances a pinned file's
     * version (SSE `ITEM_UPDATED`), run the budget gate and (if it passes)
     * enqueue a proactive background refresh. A no-op for the common case where
     * the file isn't pinned / hasn't advanced (the gate's first two checks).
     */
    suspend fun onItemUpdated(item: Item) {
        maybeEnqueueRefresh(item)
    }

    /**
     * Phase J app-start catch-up reconcile (issue #199). Covers `ITEM_UPDATED`
     * events missed while the app was killed beyond the SSE `Last-Event-ID`
     * replay window. Walks every COMPLETED `downloads` row, fetches the fresh
     * canonical [Item] from the server, and runs the SAME [maybeEnqueueRefresh]
     * gate — so only stale pins (server version != cached version) get enqueued.
     *
     * Fan-out is `Semaphore(4)`-bounded inside a `supervisorScope` so a transient
     * failure on one pin can't tear down the rest (kmp-coroutines). Per-item
     * failures are caught + logged (CancellationException rethrown — NO
     * runCatching).
     */
    suspend fun reconcileAll() {
        val completed = try {
            downloadDao.observeAll().first()
                .filter { it.state == DownloadState.COMPLETED.name }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logger.warn(TAG, "reconcileAll: failed to read completed downloads", e)
            return
        }
        if (completed.isEmpty()) return

        val gate = Semaphore(RECONCILE_CONCURRENCY)
        supervisorScope {
            completed.forEach { row ->
                launch {
                    gate.withPermit {
                        try {
                            when (val r = fileRepository.refreshItem(row.fileId)) {
                                // Updated (or unchanged) → refresh the pin if the
                                // server version advanced.
                                is Result.Success -> maybeEnqueueRefresh(r.data)
                                is Result.Failure ->
                                    if (r.error == DataError.Remote.NOT_FOUND) {
                                        // Deleted on the server (another device) →
                                        // propagate the delete to the local pin, the
                                        // same as the live SSE ITEM_DELETED path
                                        // (onItemDeleted → evictDownload). Covers
                                        // delete events missed while offline past the
                                        // SSE replay window (T6). 404 is specifically
                                        // "gone", not a transient error.
                                        logger.info(
                                            TAG,
                                            "reconcileAll: ${row.fileId.take(8)} deleted on server (404) -> evicting pin",
                                        )
                                        onItemDeleted(row.fileId)
                                    } else {
                                        // Transient (5xx / timeout / offline) — leave
                                        // the pin; the next reconcile retries.
                                        logger.debug(
                                            TAG,
                                            "reconcileAll: refreshItem(${row.fileId.take(8)}) failed: ${r.error}",
                                        )
                                    }
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            logger.warn(
                                TAG,
                                "reconcileAll: per-item refresh threw for ${row.fileId.take(8)}",
                                e,
                            )
                        }
                    }
                }
            }
        }
    }

    /**
     * The Phase J gate, shared by the live ([onItemUpdated]) and reconcile
     * ([reconcileAll]) paths. Runs the checks in order and returns (skips) on
     * the first that fails; only when ALL pass does it upsert a `refresh_budget`
     * PENDING row (coalescing an SSE storm to ONE row at the latest target) and
     * ask the scheduler to drain it. Never touches the live `downloads` row.
     */
    private suspend fun maybeEnqueueRefresh(item: Item) {
        // 1. Must be a pinned (offline), fully-cached file.
        val row = downloadDao.byFileId(item.id)
        if (row == null || row.state != DownloadState.COMPLETED.name) return

        // 2. Server must have actually advanced past the cached version.
        val target = item.currentVersionId
        if (target == null || target == row.versionId) return

        // From here the file is a pinned, fully-cached pin whose server version
        // advanced — so a skip below is "interesting" and gets logged (the #1/#2
        // returns above fire for nearly every event and are intentionally silent).
        val short = item.id.take(8)

        // 3. User toggle (default ON). Off → Phase I lazy refresh-on-Edit still runs.
        if (!syncPreferences.autoRefreshOffline.first()) {
            logger.info(TAG, "refresh SKIP (autoRefresh off) fileId=$short")
            return
        }

        // 4. Mid-edit guard — never swap bytes under an open external-edit session.
        if (openEditGuard.isOpenForEdit(item.id)) {
            logger.info(TAG, "refresh SKIP (open for edit) fileId=$short")
            return
        }

        // 4b. Offline-edit guard (Issue #1 / ADR-026 §6). [openEditGuard] only
        // covers a file open in the editor RIGHT NOW; the OCC pin is cleared at
        // edit-close, so a file the user edited offline (save-back enqueued but
        // not yet uploaded) is no longer "open" yet still has an unresolved
        // local edit. Refreshing its pin to the server's version here would let
        // the Slice 3/4 runner swap the persistent bytes to the OTHER device's
        // version, discarding the local edit before its upload Worker can 409.
        // Skip while any pending upload (IN_FLIGHT save-back or AWAITING_
        // CONFLICT_RESOLUTION) exists for the file; the conflict path resolves it.
        val hasPendingLocalEdit = try {
            pendingUploads.findByFileId(item.id) != null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logger.warn(TAG, "refresh: pending-upload probe threw fileId=$short", e)
            false
        }
        if (hasPendingLocalEdit) {
            logger.info(TAG, "refresh SKIP (unresolved local edit pending) fileId=$short")
            return
        }

        val now = clock.now().toEpochMilliseconds()

        // 5. Daily bandwidth cap (estimate from cached size; null → 0 so it
        //    can't over-block). NOTE: there is deliberately NO time-window /
        //    rate limit — every ITEM_UPDATED reacts immediately and the
        //    scheduler REPLACEs any in-flight refresh for this file with one at
        //    the latest version (cancel-previous + start-new, "latest wins").
        //    The bandwidth cap is the only remaining backstop. See ADR-026
        //    addendum (2026-06-10).
        val estimate = row.sizeBytes ?: 0L
        if (bandwidthStore.usedToday() + estimate > DAILY_BANDWIDTH_CAP_BYTES) {
            logger.info(TAG, "refresh SKIP (daily bandwidth cap) fileId=$short")
            return
        }

        // 6. Enqueue at the latest target. `lastRefreshAt` is preserved purely
        //    as informational metadata now (the runner re-stamps it on success);
        //    it no longer gates anything.
        val priorLastRefreshAt = refreshBudgetDao.byFileId(item.id)?.lastRefreshAt
        refreshBudgetDao.upsert(
            RefreshBudgetEntity(
                fileId = item.id,
                targetVersionId = target,
                status = RefreshBudgetStatus.PENDING.name,
                lastRefreshAt = priorLastRefreshAt,
                createdAt = now,
            ),
        )
        logger.info(TAG, "refresh ENQUEUE fileId=$short ${row.versionId.take(8)} -> ${target.take(8)}")
        scheduler.enqueueRefresh(item.id)
    }

    private companion object {
        const val TAG = "DownloadsAligner"
        const val RECONCILE_CONCURRENCY = 4
        const val DAILY_BANDWIDTH_CAP_BYTES = 500L * 1024L * 1024L // 500 MB
    }
}
