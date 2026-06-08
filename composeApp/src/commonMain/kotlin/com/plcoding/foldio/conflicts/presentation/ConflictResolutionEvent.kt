package com.plcoding.foldio.conflicts.presentation

import com.plcoding.foldio.core.designsystem.components.FoldioSnackbarKind
import com.plcoding.foldio.core.presentation.util.UiText

/**
 * One-time UI events emitted by [ConflictResolutionViewModel]. Consumed via
 * [com.plcoding.foldio.core.presentation.util.ObserveAsEvents] from the dialog
 * host so they don't replay across recomposition (kmp-observe-events pattern).
 */
sealed interface ConflictResolutionEvent {

    /**
     * The resolution succeeded — dismiss the dialog and surface a one-time
     * snackbar with [message] (SUCCESS kind) to the host screen so the user
     * sees confirmation in context (the dialog itself is now gone).
     */
    data class DismissWithSuccess(val message: UiText) : ConflictResolutionEvent

    /**
     * Show a snackbar without dismissing the dialog (e.g. a 409 stale-base
     * retry, or any other failure during the API call). Per AC-W5p-B-043 the
     * dialog stays open so the user can retry or pick a different CTA.
     */
    data class ShowError(val message: UiText, val kind: FoldioSnackbarKind = FoldioSnackbarKind.ERROR) : ConflictResolutionEvent

    /** Pure dismiss request (× close or scrim tap) — no snackbar. */
    data object Dismiss : ConflictResolutionEvent
}
