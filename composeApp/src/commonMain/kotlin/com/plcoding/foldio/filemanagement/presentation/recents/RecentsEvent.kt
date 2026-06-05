package com.plcoding.foldio.filemanagement.presentation.recents

import com.plcoding.foldio.core.presentation.util.UiText

sealed interface RecentsEvent {
    data class NavigateToItem(val itemId: String, val parentId: String?) : RecentsEvent

    // Issue #182 — per-row action-sheet outcomes. Mirrors HomeEvent.
    // Issue #194 (scope correction): Copy stages to the app-global clipboard
    // and fires no snackbar from Recents — the visible Paste here button on
    // Files is the user-facing confirmation. ShowCopySuccessSnackbar and
    // ShowCopyInflightSnackbar are no longer emitted from Recents and have
    // been removed.
    /**
     * Issue #194 polish-1 — fired the moment Copy is tapped on a Recents row
     * after [com.plcoding.foldio.filemanagement.domain.clipboard.CopyClipboard.stage].
     * The NavGraph renders an Info snackbar carrying the staged file name so
     * the user knows the clipboard is armed without needing to navigate to
     * Files yet.
     */
    data class ShowClipboardStagedSnackbar(val displayName: String) : RecentsEvent
    data object ShowDeleteSuccessSnackbar : RecentsEvent
    /**
     * W5' preview pivot — emitted by [OnItemAvailableOfflineClick]. Renamed
     * from `ShowDownloadStartedSnackbar` (the old kebab Download semantic
     * matched this internal-cache pin, but is now split off onto the new
     * Available-offline row).
     */
    data class ShowAvailableOfflineStartedSnackbar(val displayName: String) : RecentsEvent
    /**
     * W5' preview pivot — emitted when `ExternalEditor.download` returns
     * FAILED on the SAF Download row. Mirrors the `external_download_failed`
     * snackbar from FileVersionsViewModel. LAUNCHED / CANCELLED are silent.
     */
    data class ShowDownloadFailedSnackbar(val displayName: String) : RecentsEvent
    data class ShowError(val message: UiText) : RecentsEvent
    data object ShowShareNotYetSnackbar : RecentsEvent
    data class OpenInFilesForRename(val itemId: String, val parentId: String?) : RecentsEvent
    data class OpenInFilesForMove(val itemId: String, val parentId: String?) : RecentsEvent
    data class OpenInFilesForEdit(val itemId: String, val parentId: String?) : RecentsEvent
    data class NavigateToVersions(val itemId: String, val itemName: String) : RecentsEvent
}
