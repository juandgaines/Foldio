package com.plcoding.foldio.filemanagement.presentation.picker

/**
 * UPG-014 — actions for the batch (multi-item) Move picker dialog.
 *
 * Mirrors the drill-down shape of [com.plcoding.foldio.filemanagement.presentation.move.MovePickerAction]
 * but scoped to the batch case. The picker does NOT call
 * `fileRepository.batchMove` itself — on [ConfirmMove] it emits
 * [BatchMovePickerEvent.MoveConfirmed] carrying the current drill level's
 * id, and the host dispatches `FileBrowserAction.ConfirmBatchMove` to the
 * existing FileBrowserViewModel.batchMove path.
 */
sealed interface BatchMovePickerAction {
    /** Drill into [folderId]: load its children and push it onto the drill stack. */
    data class DrillInto(val folderId: String) : BatchMovePickerAction

    /** Drill back up via a breadcrumb crumb tap. 0 = root. */
    data class DrillUp(val crumbIndex: Int) : BatchMovePickerAction

    /** Confirm the move into the current drill level. */
    data object ConfirmMove : BatchMovePickerAction

    /** Dismiss without confirming (cancel button, outside tap, system back). */
    data object Cancel : BatchMovePickerAction
}
