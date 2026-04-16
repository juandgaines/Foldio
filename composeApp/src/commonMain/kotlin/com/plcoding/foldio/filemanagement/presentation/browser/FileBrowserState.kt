package com.plcoding.foldio.filemanagement.presentation.browser

import com.plcoding.foldio.core.presentation.util.UiText
import com.plcoding.foldio.filemanagement.domain.Item
import com.plcoding.foldio.filemanagement.domain.StorageUsage

/**
 * File browser state. The item list is NOT part of state — it is a
 * `LazyPagingItems<Item>` collected directly in the screen from
 * [FileBrowserViewModel.pagedItems]. Loading / error / empty states are
 * derived from `LoadState` on the paging items, not from ViewModel booleans.
 */
data class FileBrowserState(
    val currentFolder: Item? = null,
    val folderStack: List<Item> = emptyList(),
    val viewMode: ViewMode = ViewMode.LIST,
    val storageUsage: StorageUsage? = null,
    val isOffline: Boolean = false,
    val selectedItem: Item? = null,
    val showCreateFolderDialog: Boolean = false,
    val showRenameDialog: Boolean = false,
    val showDeleteDialog: Boolean = false,
    /**
     * Cached child count for the folder that's about to be deleted (AC-002-041).
     * `null` means either "not yet loaded" or "the selected item is a file".
     * Populated by `FileBrowserViewModel.ShowDeleteDialog` via `ItemDao.countByParent`.
     */
    val deleteTargetChildCount: Int? = null,
    val showMovePickerFor: Item? = null,
    val dialogError: UiText? = null,
    val isDialogLoading: Boolean = false,
)

enum class ViewMode { LIST, GRID }
