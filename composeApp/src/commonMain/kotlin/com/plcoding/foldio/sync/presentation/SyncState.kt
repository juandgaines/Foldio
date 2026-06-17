package com.plcoding.foldio.sync.presentation

import com.plcoding.foldio.sync.domain.SyncStatus

/**
 * Immutable UI state for the Sync tab (W5a-1).
 *
 * Derived from `SyncRepository.status` + `SyncPreferences.syncWifiOnly` plus the
 * locally-tracked [hasSyncedAtLeastOnce] flag, the user's chip selection, and
 * the durable upload-activity feed (ADR-017 — `observeActivity()`).
 *
 * @param status latest sync state from the repository. Starts [SyncStatus.CONNECTING]
 *   so the header is never blank on cold launch (REL-W5a-001).
 * @param wifiOnly the user's Wi-Fi-only preference. Distinguishes the
 *   "Waiting for Wi-Fi" banner from the generic "Sync paused" banner when
 *   [status] is [SyncStatus.PAUSED] (AC-006-103).
 * @param selectedChip currently-selected scope chip; defaults to [SyncScopeChip.ALL]
 *   (AC-W5a-1-007).
 * @param hasSyncedAtLeastOnce flips true on the first [SyncStatus.SYNCED] emission.
 *   Picks between the "Everything's synced" empty state (after a sync) and the
 *   "No syncs yet" empty state (fresh, before the first sync) — AC-W5a-1-011/012.
 * @param transfers live "Transferring" section rows (Queued + Uploading) from the
 *   durable feed (ADR-017). Survive process death; ordered by the feed.
 * @param transferringCount live count of active (Queued + Uploading) transfer
 *   rows, wired to the "Transferring" chip badge (AC-W5a-2-023).
 * @param transfersFailedCount / transfersTotalCount footer pill aggregates,
 *   derived from the durable feed. There is no "done" count anymore (ADR-017):
 *   completions delete their durable row and disappear from the feed.
 * @param queuedCount live count of Queued (ENQUEUED/BLOCKED) rows, wired to the
 *   "Queued" chip badge (ADR-017 — the state the live-only feed could never
 *   surface).
 * @param conflicts live "Conflicts" section rows from
 *   `ConflictRepository.observeConflicts()` (W5a-4). Read-only; each row deep-links
 *   to the W5' resolution screen in a later wave. [conflictsCount] is derived from
 *   `.size` so the chip badge can never drift from the rendered rows.
 */
data class SyncState(
    val status: SyncStatus = SyncStatus.CONNECTING,
    val wifiOnly: Boolean = false,
    val selectedChip: SyncScopeChip = SyncScopeChip.ALL,
    val hasSyncedAtLeastOnce: Boolean = false,
    val transfers: List<SyncTransferRow> = emptyList(),
    val transferringCount: Int = 0,
    val transfersFailedCount: Int = 0,
    val transfersTotalCount: Int = 0,
    val queuedCount: Int = 0,
    /**
     * Live "Failed" section rows from the durable feed (ADR-017). This device's
     * terminally-failed uploads, retained across restarts until the user retries
     * or clears them. Mirrored from [SyncActivityState.failed].
     */
    val failed: List<SyncFailedRow> = emptyList(),
    /**
     * Live "Conflicts" section rows from the conflict feed (W5a-4). Read-only;
     * the tap is a no-op stub until the W5' resolution screen lands.
     */
    val conflicts: List<SyncConflictRow> = emptyList(),
    /**
     * Live in-flight download rows from `DownloadRepository.observeDownloads()`
     * (W5b / ADR-018 unified transfers). Only QUEUED / DOWNLOADING / PAUSED /
     * FAILED downloads reach here — a COMPLETED download leaves the feed for the
     * Offline Files screen. Rendered in the Transferring / Queued sections
     * alongside upload rows, direction-aware (⬇ download vs ⬆ upload).
     */
    val downloads: List<SyncDownloadRow> = emptyList(),
    /**
     * Live in-flight pinned-refresh rows from
     * `DownloadRepository.observeRefreshing()` (#282). A pinned file refreshing
     * to a newer server version keeps its `downloads` row COMPLETED, so the
     * refresh is invisible to [downloads]; these rows surface it as indeterminate
     * "Updating…" entries in the Transferring section. A refresh is atomic — no
     * progress fraction.
     */
    val refreshing: List<SyncRefreshRow> = emptyList(),
    /**
     * Aggregate fill for the footer pill — mean of every row's fraction
     * (PERF-003). Threaded straight from [SyncActivityState.aggregateFraction]
     * (the aggregator is the single source of truth) rather than re-derived
     * here, so the two can never drift (WARN-002).
     */
    val transfersAggregateFraction: Float = 0f,
) {
    /**
     * Count wired to the "Failed" chip badge (AC-W5a-3-005/022). Derived from
     * [failed] so it can never drift from the rendered rows.
     */
    val failedCount: Int get() = failed.size

    /**
     * Count wired to the "Conflicts" chip badge + its amber attention dot
     * (AC-W5a-4-002/003/004). Derived from [conflicts] so it can never drift from
     * the rendered rows — only `STATUS_DETECTED` / `STATUS_RESOLVING` conflicts
     * reach this list (the VM filters out `STATUS_RESOLVED` before projecting).
     */
    val conflictsCount: Int get() = conflicts.size

    // --- Unified-transfer counts (ADR-018) -------------------------------------
    // Downloads are a SECOND in-flight source. Each download row contributes to
    // the same Transferring / Queued / Failed buckets as an upload row, so the
    // chip badges + footer pill summarise BOTH directions. Derived from
    // [downloads] so they can never drift from the rendered download rows.

    /** DOWNLOADING rows — added to the "Transferring" bucket alongside uploads. */
    val downloadingCount: Int get() = downloads.count { it.state == SyncDownloadState.Downloading }

    /** QUEUED + PAUSED download rows — added to the "Queued" bucket. */
    val downloadQueuedCount: Int
        get() = downloads.count {
            it.state == SyncDownloadState.Queued || it.state == SyncDownloadState.Paused
        }

    /** FAILED download rows — added to the "Failed" bucket. */
    val downloadFailedCount: Int get() = downloads.count { it.state == SyncDownloadState.Failed }

    /** In-flight pinned refreshes (#282) — each is an active transfer. */
    val refreshingCount: Int get() = refreshing.size

    /**
     * Combined Transferring count (uploads + active downloads + pinned refreshes)
     * for the chip + pill. A refresh IS an active transfer, so it folds into the
     * transferring bucket — never the queued or failed buckets (#282).
     */
    val combinedTransferringCount: Int get() = transferringCount + downloadingCount + refreshingCount

    /** Combined Queued count (uploads + queued/paused downloads) for the chip. */
    val combinedQueuedCount: Int get() = queuedCount + downloadQueuedCount

    /** Combined Failed count (uploads + failed downloads) for the chip. */
    val combinedFailedCount: Int get() = failedCount + downloadFailedCount

    /**
     * Combined "All" total: every in-flight upload + every download row + every
     * in-flight refresh + open conflicts. The feeds are disjoint sets (a
     * refreshing file's download row is COMPLETED and therefore not in
     * [downloads]), so summing never double-counts. Drives the "All" chip badge.
     */
    val combinedTotalCount: Int
        get() = transfersTotalCount + downloads.size + refreshingCount + conflictsCount
}
