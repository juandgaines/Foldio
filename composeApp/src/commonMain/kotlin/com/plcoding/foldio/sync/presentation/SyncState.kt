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
 * @param conflictsCount conflict feed size. Still 0 (W5a-4).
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
    val conflictsCount: Int = 0,
    /**
     * Live "Failed" section rows from the durable feed (ADR-017). This device's
     * terminally-failed uploads, retained across restarts until the user retries
     * or clears them. Mirrored from [SyncActivityState.failed].
     */
    val failed: List<SyncFailedRow> = emptyList(),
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
}
