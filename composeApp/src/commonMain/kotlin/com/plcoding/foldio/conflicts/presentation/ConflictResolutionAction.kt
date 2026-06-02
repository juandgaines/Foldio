package com.plcoding.foldio.conflicts.presentation

/**
 * User interactions on the W5' conflict-resolution dialog. Routed through
 * [ConflictResolutionViewModel.onAction].
 *
 * The five CTAs split across the two dialog variants:
 *  - **D1 (EditEdit):** [OnKeepMine], [OnKeepBoth], [OnKeepTheirs]
 *  - **D2 (DeletedElsewhere):** [OnDiscard], [OnSaveAsNew]
 *
 * [OnDismiss] handles both the × close icon and any host-side dismiss (e.g. a
 * successful resolution emits dismiss-with-success which the host translates
 * back into [OnDismiss] on the nav stack).
 */
sealed interface ConflictResolutionAction {

    /** D1 — keep the local version, discard the server version. */
    data object OnKeepMine : ConflictResolutionAction

    /** D1 — keep both versions (re-upload mine as a separate file). */
    data object OnKeepBoth : ConflictResolutionAction

    /** D1 — adopt the server version, discard local pending. */
    data object OnKeepTheirs : ConflictResolutionAction

    /** D2 — wipe the local pending upload + cached bytes; no server call. */
    data object OnDiscard : ConflictResolutionAction

    /** D2 — re-upload mine as a brand-new file with a "(recovered)" suffix. */
    data object OnSaveAsNew : ConflictResolutionAction

    /** × close icon, scrim tap (when not loading), or back press. */
    data object OnDismiss : ConflictResolutionAction
}
