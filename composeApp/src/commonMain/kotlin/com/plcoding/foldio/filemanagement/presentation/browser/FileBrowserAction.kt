package com.plcoding.foldio.filemanagement.presentation.browser

import com.plcoding.foldio.filemanagement.domain.FileKind
import com.plcoding.foldio.filemanagement.domain.Item
import com.plcoding.foldio.filemanagement.domain.SortBy
import com.plcoding.foldio.filemanagement.domain.SortOrder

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

    // UPG-002 R3: sort + filter (AC UPG-002-016, UPG-002-019..021)

    /**
     * Open / close the combined sort+filter bottom sheet. Both summary chips
     * dispatch this; the sheet itself is the only place where SetSort /
     * SetKindFilter are emitted from.
     */
    data class SetSortFilterSheetOpen(val open: Boolean) : FileBrowserAction

    /**
     * Apply a new sort key + direction (UPG-002-016). Restarts the
     * `pagedItems` flow via the ViewModel's sortFlow, which propagates the
     * new params to `FilesApiService.getItems`.
     */
    data class SetSort(
        val sortBy: SortBy,
        val sortOrder: SortOrder,
    ) : FileBrowserAction

    /**
     * Apply a new kind filter (UPG-002-020). `null` = "All". Same restart
     * semantics as [SetSort].
     */
    data class SetKindFilter(val kind: FileKind?) : FileBrowserAction

    // UPG-002 R3: batch selection + ops (AC UPG-002-027..031)

    /**
     * Enter selection mode and pre-select [item] (long-press on a row).
     */
    data class EnterSelectionMode(val item: Item) : FileBrowserAction

    /**
     * Leave selection mode and clear [FileBrowserState.selectedIds].
     */
    data object ExitSelectionMode : FileBrowserAction

    /**
     * Toggle [item] in/out of [FileBrowserState.selectedIds] while in
     * selection mode. Removing the last selected item leaves selection mode.
     */
    data class ToggleItemSelected(val item: Item) : FileBrowserAction

    /**
     * Trigger a batch delete of [FileBrowserState.selectedIds]. The VM
     * routes to the sync or async endpoint based on the selection size
     * (UPG-002-027).
     */
    data object ConfirmBatchDelete : FileBrowserAction

    /**
     * Trigger a batch move of [FileBrowserState.selectedIds] to
     * [targetParentId]. Null target = move to root.
     */
    data class ConfirmBatchMove(val targetParentId: String?) : FileBrowserAction

    /**
     * Dismiss the live async batch progress card (after completion or after
     * the user acknowledges a failure).
     */
    data object DismissBatchProgress : FileBrowserAction
}
