package com.plcoding.foldio.sync.presentation

/**
 * The scope chips of the Sync tab (AC-W5a-1-006 / AC-W5a-3-021). Order matches
 * the design-cache sub-header strip: All → Transferring → Queued → Conflicts →
 * Failed ([FAILED] was added after [CONFLICTS] in W5a-3).
 *
 * Selecting a chip filters the section body. [TRANSFERRING] shows only the
 * Transferring section, [FAILED] shows only the Failed section, [ALL] stacks
 * Transferring then Failed; [QUEUED] / [CONFLICTS] have no content yet and the
 * selection drives which empty-state copy is shown ([CONFLICTS] → "No
 * conflicts", others → "All synced" / "No syncs yet"). The queued / conflict
 * feeds arrive in later waves.
 */
enum class SyncScopeChip {
    ALL,
    TRANSFERRING,
    QUEUED,
    CONFLICTS,
    FAILED,
}
