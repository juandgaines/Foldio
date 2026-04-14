package com.plcoding.foldio.filemanagement.presentation.browser

import com.plcoding.foldio.core.presentation.util.UiText

sealed interface FileBrowserEvent {
    data class ShowError(val message: UiText) : FileBrowserEvent
    data class NavigateToFileDetail(val itemId: String) : FileBrowserEvent
    data object NavigateToSearch : FileBrowserEvent
    data class NavigateToMovePicker(val itemId: String) : FileBrowserEvent
}
