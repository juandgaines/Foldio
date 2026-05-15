package com.plcoding.foldio.filemanagement.presentation.picker

/**
 * UPG-014 — one-time events from the batch (multi-item) Move picker.
 *
 * Unlike the single-item picker (which performs the move PATCH inside its
 * VM and emits `MoveSucceeded`), the batch picker is a thin target-selection
 * UI: the actual `fileRepository.batchMove` call lives in
 * `FileBrowserViewModel.batchMove(...)`. On confirm the picker emits
 * [MoveConfirmed] carrying the chosen target id; the host dispatches
 * `FileBrowserAction.ConfirmBatchMove(targetParentId)` which keeps the
 * existing snackbar / retry / refresh surface intact (UPG-010-031).
 */
sealed interface BatchMovePickerEvent {
    /**
     * User confirmed a move target.
     *
     * @param targetParentId Destination parent. `null` means root (batchMove
     *  accepts a nullable parent id; the dialog's "Move" CTA at root level
     *  emits null here).
     */
    data class MoveConfirmed(val targetParentId: String?) : BatchMovePickerEvent

    /** User cancelled. Host dismisses dialog with no dispatch; selection preserved. */
    data object Cancelled : BatchMovePickerEvent
}
