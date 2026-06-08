package com.plcoding.foldio.versioning.presentation

import com.plcoding.foldio.core.designsystem.components.FoldioSnackbarKind
import com.plcoding.foldio.core.presentation.util.UiText

/**
 * One-time UI events emitted by [FileVersionsViewModel] — navigation and
 * snackbars. Consumed via [com.plcoding.foldio.core.presentation.util.ObserveAsEvents]
 * so they don't replay across recompositions.
 *
 * W5' preview pivot — the prior `OpenPreview(fileId, versionId)` event was
 * removed (closes #165 / #172). View + Download now delegate directly to the
 * [com.plcoding.foldio.externaledit.domain.ExternalEditor] from inside the
 * ViewModel; only navigation-back and snackbar messages flow through this
 * sealed type today.
 */
internal sealed interface FileVersionsEvent {
    /** Top-bar back arrow → pop the back stack. */
    data object NavigateBack : FileVersionsEvent

    /**
     * Snackbar message. [kind] drives the DS [FoldioSnackbarKind] tint /
     * glyph so success / error / info read distinctly.
     */
    data class ShowSnackbar(val message: UiText, val kind: FoldioSnackbarKind) : FileVersionsEvent
}
