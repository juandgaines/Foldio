package com.plcoding.foldio.versioning.presentation

import com.plcoding.foldio.core.designsystem.components.FoldioSnackbarKind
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

    /**
     * Snackbar message. [kind] drives the DS [FoldioSnackbarKind] tint /
     * glyph so success / error / info read distinctly (Item Q ext-review
     * fix — without the kind threaded through, every emission rendered
     * with INFO styling because the screen's cast against
     * `FoldioSnackbarVisuals` always failed against the bare-String
     * `showSnackbar` overload that was previously used).
     */
    data class ShowSnackbar(val message: UiText, val kind: FoldioSnackbarKind) : FileVersionsEvent
}
