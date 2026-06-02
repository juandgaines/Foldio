package com.plcoding.foldio.filemanagement.presentation.recents

import com.plcoding.foldio.core.presentation.util.UiText

sealed interface RecentsEvent {
    data class NavigateToItem(val itemId: String, val parentId: String?) : RecentsEvent

    // Issue #182 — per-row action-sheet outcomes. Mirrors HomeEvent.
    data object ShowCopySuccessSnackbar : RecentsEvent
    data object ShowCopyInflightSnackbar : RecentsEvent
    data object ShowDeleteSuccessSnackbar : RecentsEvent
    data class ShowDownloadStartedSnackbar(val displayName: String) : RecentsEvent
    data class ShowError(val message: UiText) : RecentsEvent
    data object ShowShareNotYetSnackbar : RecentsEvent
    data class OpenInFilesForRename(val itemId: String, val parentId: String?) : RecentsEvent
    data class OpenInFilesForMove(val itemId: String, val parentId: String?) : RecentsEvent
    data class OpenInFilesForEdit(val itemId: String, val parentId: String?) : RecentsEvent
    data class NavigateToVersions(val itemId: String, val itemName: String) : RecentsEvent
}
