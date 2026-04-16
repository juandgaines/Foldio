package com.plcoding.foldio.filemanagement.presentation.browser

import com.plcoding.foldio.filemanagement.domain.Item

sealed interface FileBrowserAction {
    data class NavigateToFolder(val folder: Item) : FileBrowserAction

    /**
     * Deep-link into a folder by id (AC-002-057, AC-002-063). The VM fetches
     * the folder via FileRepository.getItem, then delegates to the regular
     * NavigateToFolder path so the stack + top-bar title stay consistent with
     * hand-navigation.
     */
    data class OpenFolder(val folderId: String) : FileBrowserAction
    data object NavigateUp : FileBrowserAction
    data object NavigateToRoot : FileBrowserAction
    data object ToggleViewMode : FileBrowserAction
    data object Refresh : FileBrowserAction
    data class OnItemClick(val item: Item) : FileBrowserAction
    data class OnItemLongPress(val item: Item) : FileBrowserAction
    data object OnFabClick : FileBrowserAction

    // Dialog actions
    data class CreateFolder(val name: String) : FileBrowserAction
    data class RenameItem(val newName: String) : FileBrowserAction
    data class ConfirmDelete(val item: Item) : FileBrowserAction
    data object DismissDialog : FileBrowserAction
    data object ShowCreateFolderDialog : FileBrowserAction
    data class ShowRenameDialog(val item: Item) : FileBrowserAction
    data class ShowDeleteDialog(val item: Item) : FileBrowserAction
    data class ShowMovePicker(val item: Item) : FileBrowserAction
    data object OnSearchClick : FileBrowserAction

    // Wave 3 sync indicator (AC-006-105, AC-006-101 auto-hide)
    data object RetrySyncConnection : FileBrowserAction
    data object HideSyncPill : FileBrowserAction
}
