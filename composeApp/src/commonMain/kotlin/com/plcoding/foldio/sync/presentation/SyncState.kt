package com.plcoding.foldio.sync.presentation

import com.plcoding.foldio.sync.domain.SyncStatus

/**
 * Immutable UI state for the Sync tab (W5a-1).
 *
 * Derived entirely from `SyncRepository.status` + `SyncPreferences.syncWifiOnly`
 * plus the locally-tracked [hasSyncedAtLeastOnce] flag and the user's chip
 * selection. The transferring / queued / conflict counts are hard-zero in this
 * PR (the feeds ship in W5a-2 / W5a-4) — they live in state now so the chip
 * badges and section bodies have a stable shape to grow into.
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
 * @param transfers live "Transferring" section rows from [SyncActivityAggregator]
 *   (W5a-2). This device's in-flight uploads only, ordered by first-seen time
 *   (AC-W5a-2-014) — in-flight progress is local-only (DEV-W5a-2-003).
 * @param transferringCount live count of active (non-terminal) transfer rows,
 *   wired to the "Transferring" chip badge (AC-W5a-2-023). Was hard-zero in W5a-1.
 * @param transfersDoneCount / transfersTotalCount / transfersFailedCount footer
 *   pill aggregates for "N of M done" (AC-W5a-2-018). Derived from [transfers].
 * @param queuedCount / conflictsCount section feed sizes. Still 0 (W5a-3 / W5a-4).
 */
data class SyncState(
    val status: SyncStatus = SyncStatus.CONNECTING,
    val wifiOnly: Boolean = false,
    val selectedChip: SyncScopeChip = SyncScopeChip.ALL,
    val hasSyncedAtLeastOnce: Boolean = false,
    val transfers: List<SyncTransferRow> = emptyList(),
    val transferringCount: Int = 0,
    val transfersDoneCount: Int = 0,
    val transfersFailedCount: Int = 0,
    val transfersTotalCount: Int = 0,
    val queuedCount: Int = 0,
    val conflictsCount: Int = 0,
    /**
     * Live "Failed" section rows from [SyncActivityAggregator] (W5a-3). This
     * device's terminally-failed uploads, retained until the user retries or
     * clears them (AC-W5a-3-005). Mirrored from [SyncActivityState.failed].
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
