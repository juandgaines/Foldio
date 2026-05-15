package com.plcoding.foldio.filemanagement.presentation.picker

/**
 * UPG-013 — actions for [BatchMovePickerScreen].
 *
 * Mirrors `MovePickerAction` but scoped to the batch case where the picker
 * is invoked for `N` items (selectedIds set on FileBrowser at the moment
 * the user tapped Move). The picker does NOT call `fileRepository.batchMove`
 * itself — on [ConfirmMove] it emits a [BatchMovePickerEvent.MoveConfirmed]
 * event that the NavGraph translates into a `FileBrowserAction.ConfirmBatchMove`
 * dispatch on pop-back. This keeps the existing `FileBrowserViewModel.batchMove`
 * path as the single source of truth for the move RPC + retry + refresh.
 */
sealed interface BatchMovePickerAction {
    data class ToggleFolder(val folderId: String) : BatchMovePickerAction
    data class SelectFolder(val folderId: String) : BatchMovePickerAction
    data object ConfirmMove : BatchMovePickerAction
    data object GoBack : BatchMovePickerAction
}
