package com.plcoding.foldio.filemanagement.presentation.browser

import com.plcoding.foldio.core.presentation.util.UiText

sealed interface FileBrowserEvent {
    data class ShowError(val message: UiText) : FileBrowserEvent
    data class NavigateToFileDetail(val itemId: String) : FileBrowserEvent
    /**
     * AC-W6-030: carries the user's current folder id so the Search screen
     * can default to the "Current" scope chip. Null when the user is at
     * root — the Search screen then hides "Current" and runs Everywhere-only.
     *
     * [currentFolderName] is plumbed to the Search screen so the "Current"
     * scope-chip label can show the actual folder name ("Projects") instead
     * of the generic "Current". Null when at root (chip hidden anyway).
     */
    data class NavigateToSearch(
        val currentFolderId: String?,
        val currentFolderName: String?,
    ) : FileBrowserEvent
    // UPG-014: NavigateToMovePicker / NavigateToBatchMovePicker removed.
    // The Move picker is now a dialog hosted from FileBrowserScreen and
    // driven by `showMovePickerFor` / `showBatchMovePickerForIds` state
    // fields — no NavGraph round-trip.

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
