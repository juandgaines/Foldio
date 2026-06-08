package com.plcoding.foldio.sync.presentation

import com.plcoding.foldio.core.presentation.util.UiText

/**
 * One-time events emitted by [SyncViewModel] (W5a-1 shell + W5a-3 Failed
 * section). Collected once in the `SyncRoute` `ObserveAsEvents` block.
 */
sealed interface SyncEvent {

    /**
     * Show a one-time error snackbar (W5a-3 review WARN-2). Emitted when a
     * retry re-enqueue fails so the failure is surfaced to the user — the
     * failed row is KEPT (not dropped) so they can retry again
     * (REL-W5a-3-004).
     */
    data class ShowError(val message: UiText) : SyncEvent

    /**
     * W5' (AC-W5p-B-001 / -002) — user tapped a conflict row in the Conflicts
     * section, or the foreground conflict-detected snackbar's "Resolve" action.
     * The host navigates to the [com.plcoding.foldio.conflicts.presentation.ConflictResolutionScreen]
     * modal dialog route for [fileId]; the row stays in the Sync feed until
     * SSE clears it post-resolution.
     */
    data class OpenConflictResolution(val fileId: String) : SyncEvent

    /**
     * W5' (AC-W5p-B-048) — a brand-new conflict landed via SSE (or an
     * existing conflict observation re-emitted with a previously-unseen fileId)
     * while the Sync tab is foregrounded. The host renders a WARNING-kind
     * snackbar with a "Resolve" action button; tapping the action opens the
     * modal dialog for [fileId] (same path as [OpenConflictResolution]).
     *
     * Backlog discipline: the first observation snapshot at cold start is
     * SEEDED into the dedup set without firing — only conflicts that arrive
     * AFTER first observation trigger the snackbar (matches the
     * first-emission flush pattern used for upload terminals,
     * [[feedback_first_emission_flush_workinfos_flow]]).
     */
    data class ShowConflictDetectedSnackbar(
        val fileId: String,
        val displayName: String,
    ) : SyncEvent
}
