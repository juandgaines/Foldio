package com.plcoding.foldio.sync.presentation

/**
 * The four scope chips of the Sync tab (AC-W5a-1-006). Order matches the
 * design-cache sub-header strip: All → Transferring → Queued → Conflicts.
 *
 * Selecting a chip filters the (future) section body. In W5a-1 every section
 * is empty — the chips render with zero counts and the selection only drives
 * which empty-state copy is shown ([CONFLICTS] → "No conflicts", others →
 * "All synced" / "No syncs yet"). The transferring / queued / conflict feeds
 * arrive in W5a-2 / W5a-4.
 */
enum class SyncScopeChip {
    ALL,
    TRANSFERRING,
    QUEUED,
    CONFLICTS,
}
