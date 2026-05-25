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
 * @param transferringCount / queuedCount / conflictsCount section feed sizes.
 *   Always 0 in W5a-1.
 */
data class SyncState(
    val status: SyncStatus = SyncStatus.CONNECTING,
    val wifiOnly: Boolean = false,
    val selectedChip: SyncScopeChip = SyncScopeChip.ALL,
    val hasSyncedAtLeastOnce: Boolean = false,
    val transferringCount: Int = 0,
    val queuedCount: Int = 0,
    val conflictsCount: Int = 0,
)
