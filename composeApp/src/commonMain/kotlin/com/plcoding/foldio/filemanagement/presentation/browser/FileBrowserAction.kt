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
    /**
     * UPG-010 UX FIX: explicit per-row overflow (kebab) tap. Opens the
     * single-item FileContextMenu by setting [FileBrowserState.selectedItem].
     * Does NOT enter selection mode — long-press is the only way to do that.
     */
    data class OnItemOverflowClick(val item: Item) : FileBrowserAction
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
     * UPG-010-011: open the multi-item delete confirmation dialog. The Delete
     * action in the batch action bar dispatches this; the dialog's confirm
     * button dispatches [ConfirmBatchDelete].
     */
    data object ShowBatchDeleteDialog : FileBrowserAction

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

    // UPG-010 E-flow-1: drag + multi-select + delete additions

    /**
     * UPG-010-018/019: a drag gesture started on [item]. Routes into either
     * `SingleItemDrag` (if `isSelectionMode == false`) or `MultiSelectDrag`
     * (if `isSelectionMode == true`). Offline-gated by the VM (UPG-010-028).
     */
    data class DragStarted(val item: Item) : FileBrowserAction

    /**
     * UPG-010-021/022/023: drag pointer is hovering [hoveredItemId] (null
     * when off-list / over the source row). Updates `hoveredTargetId` on the
     * active drag variant. Chip offset is NOT propagated through this action —
     * it's held in a screen-local `mutableStateOf<Offset>` per UPG-010-020.
     */
    data class DragUpdated(val hoveredItemId: String?) : FileBrowserAction

    /**
     * UPG-010-025: drag released over an invalid target (file row, source row,
     * empty space). Resets `dragState` to `Idle`. No API call. Preserves
     * `isSelectionMode` and `selectedIds` in the `MultiSelectDrag` case.
     */
    data object DragCancelled : FileBrowserAction

    /**
     * UPG-010-024: drag released over a valid folder target. The VM extracts
     * item IDs from the active drag variant and dispatches `batchMove`,
     * resets `dragState` to `Idle`, and exits selection mode if it was a
     * `MultiSelectDrag`. [targetFolderName] is captured for the success
     * snackbar copy "Moved to [folder name]" (UPG-010-026).
     */
    data class DragDropped(
        val targetFolderId: String,
        val targetFolderName: String,
    ) : FileBrowserAction

    /**
     * UPG-010 UX FIX: drag-drop now stages the move in `pendingMoveTarget`
     * and asks the user to confirm before firing batchMove. This dispatches
     * the confirmed batchMove on the staged target.
     */
    data object ConfirmPendingMove : FileBrowserAction

    /**
     * UPG-010 UX FIX: user cancelled the drag-drop confirmation dialog.
     * Clears `pendingMoveTarget`. No API call. Selection mode preserved
     * for MultiSelectDrag origin so the user can re-drag.
     */
    data object CancelPendingMove : FileBrowserAction

    /**
     * UPG-010-029/031/032: dismiss the most recent batch error snackbar.
     * Clears [FileBrowserState.batchDeleteRetryIds] and
     * [FileBrowserState.batchMoveRetryTarget] so a future error has clean
     * slate state. Selection mode is preserved.
     */
    data object DismissErrorSnackbar : FileBrowserAction

    /**
     * UPG-010-030: Retry tapped in the delete-error snackbar. Re-submits the
     * same [itemIds] via `batchDelete`, bypassing the confirmation dialog
     * (the user has already confirmed once).
     */
    data class RetryBatchDelete(val itemIds: List<String>) : FileBrowserAction

    /**
     * UPG-010-031: Retry tapped in the move-error snackbar. Re-submits the
     * same [itemIds] to [targetParentId] via `batchMove`. `null` target = root.
     */
    data class RetryBatchMove(
        val itemIds: List<String>,
        val targetParentId: String?,
    ) : FileBrowserAction
}
