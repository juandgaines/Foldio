package com.plcoding.foldio.conflicts.presentation

/**
 * User interactions on the W5' conflict-resolution dialog. Routed through
 * [ConflictResolutionViewModel.onAction].
 *
 * ADR-025 collapsed resolution into three client-local paths (`keepMine`,
 * `saveAsNew`, `discardLocal`). The dialog still exposes five CTA actions to
 * keep D1 / D2 button copy and snackbar messages distinct:
 *
 *  - **D1 (EditEdit):** [OnKeepMine], [OnSaveAsNew] (the middle button, previously
 *    "Keep Both"), [OnKeepTheirs] (semantically `discardLocal` — accept server).
 *  - **D2 (DeletedElsewhere):** [OnDiscard] (also `discardLocal`), [OnSaveAsNew].
 *
 * [OnDismiss] handles both the × close icon and any host-side dismiss (e.g. a
 * successful resolution emits dismiss-with-success which the host translates
 * back into [OnDismiss] on the nav stack).
 */
sealed interface ConflictResolutionAction {

    /** D1 — re-upload the preserved local edits via `/uploads/initiate` with `overwrite=true`. */
    data object OnKeepMine : ConflictResolutionAction

    /** D1 — adopt the server version, discard local pending (client-local cleanup). */
    data object OnKeepTheirs : ConflictResolutionAction

    /** D2 — wipe the local pending upload + cached bytes; no server call. */
    data object OnDiscard : ConflictResolutionAction

    /** D1 + D2 — re-upload the preserved temp under a renamed display name as a brand-new file. */
    data object OnSaveAsNew : ConflictResolutionAction

    /** × close icon, scrim tap (when not loading), or back press. */
    data object OnDismiss : ConflictResolutionAction
}
