package com.plcoding.foldio.filemanagement.presentation.browser

import com.plcoding.foldio.core.presentation.util.UiText

sealed interface FileBrowserEvent {
    data class ShowError(val message: UiText) : FileBrowserEvent
    data class NavigateToFileDetail(val itemId: String) : FileBrowserEvent
    data object NavigateToSearch : FileBrowserEvent
    data class NavigateToMovePicker(val itemId: String) : FileBrowserEvent

    /**
     * UPG-013-007: navigate to the batch (multi-item) move picker. Carries
     * the snapshot of `selectedIds` taken at the moment the user tapped
     * the Move icon — selection state is preserved on the FileBrowserVM
     * so a picker-cancel returns to the same selection (R-013-003).
     */
    data class NavigateToBatchMovePicker(val itemIds: List<String>) : FileBrowserEvent

    // UPG-010 E-flow-1: batch-outcome snackbars

    /**
     * UPG-010-015: post-delete `FoldioSnackbar(Kind=Success)` — "N items
     * deleted". No Undo action (deferred per GAP-010-002 — backend has no
     * soft-delete/restore endpoint).
     */
    data class ShowDeleteSuccessSnackbar(val deletedCount: Int) : FileBrowserEvent

    /**
     * UPG-010-016/029: post-delete `FoldioSnackbar(Kind=Error)` + Retry. Carries
     * [retryIds] so the Retry tap can dispatch [FileBrowserAction.RetryBatchDelete]
     * with the same set.
     */
    data class ShowDeleteErrorSnackbar(
        val failedCount: Int,
        val retryIds: List<String>,
    ) : FileBrowserEvent

    /**
     * UPG-010-026: post-drop `FoldioSnackbar(Kind=Move)` — "Moved to [folder
     * name]". Drag-drop only; the action-sheet Move uses MovePicker.
     */
    data class ShowMoveSuccessSnackbar(val folderName: String) : FileBrowserEvent

    /**
     * UPG-010-027/031: post-move `FoldioSnackbar(Kind=Error)` + Retry. Carries
     * [retryIds] + [targetParentId] for the Retry tap.
     */
    data class ShowMoveErrorSnackbar(
        val failedCount: Int,
        val retryIds: List<String>,
        val targetParentId: String?,
    ) : FileBrowserEvent
}
