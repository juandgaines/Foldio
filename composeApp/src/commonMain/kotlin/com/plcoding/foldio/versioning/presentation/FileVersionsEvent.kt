package com.plcoding.foldio.versioning.presentation

import com.plcoding.foldio.core.presentation.util.UiText

/**
 * One-time UI events emitted by [FileVersionsViewModel] — navigation and
 * snackbars. Consumed via [com.plcoding.foldio.core.presentation.util.ObserveAsEvents]
 * so they don't replay across recompositions.
 */
internal sealed interface FileVersionsEvent {
    /** Top-bar back arrow → pop the back stack. */
    data object NavigateBack : FileVersionsEvent

    /**
     * Open the read-only preview surface for [versionId] of [fileId]
     * (AC-005-010). The host renders this via the existing decrypt-on-access
     * viewer path (R5.4 / ADR-019). The route does not exist yet — the
     * NavGraph stub is a no-op until the viewer feature lands; the action
     * dispatch is correct end-to-end and only the navigation handler is
     * stubbed.
     */
    data class OpenPreview(val fileId: String, val versionId: String) : FileVersionsEvent

    /** Snackbar message (success or error). */
    data class ShowSnackbar(val message: UiText) : FileVersionsEvent
}
