package com.plcoding.foldio.filemanagement.presentation.browser

import com.plcoding.foldio.filemanagement.domain.Item

sealed interface FileBrowserAction {
    data class NavigateToFolder(val folder: Item) : FileBrowserAction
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
    data class MoveItem(val targetParentId: String) : FileBrowserAction
    data object DismissDialog : FileBrowserAction
    data object ShowCreateFolderDialog : FileBrowserAction
    data class ShowRenameDialog(val item: Item) : FileBrowserAction
    data class ShowDeleteDialog(val item: Item) : FileBrowserAction
    data class ShowMovePicker(val item: Item) : FileBrowserAction
    data object OnSearchClick : FileBrowserAction
}
