package com.plcoding.foldio.filemanagement.presentation.picker

/**
 * UPG-013 — one-time events emitted by [BatchMovePickerViewModel].
 *
 * Unlike the single-item `MovePickerViewModel` (which performs the move
 * PATCH inside the VM and emits `MoveSucceeded`), the batch picker is a
 * thin target-selection UI: the actual `fileRepository.batchMove` call
 * lives in `FileBrowserViewModel.batchMove(...)`. On confirm, the picker
 * emits [MoveConfirmed] carrying [targetParentId]; the NavGraph stores it
 * on `previousBackStackEntry.savedStateHandle` and pops back so the
 * FileBrowser's existing `LaunchedEffect(savedStateHandle)` re-dispatches
 * `FileBrowserAction.ConfirmBatchMove(targetParentId)`.
 *
 * On error (e.g. user taps Move into a folder that's a descendant of the
 * selection), the FileBrowserVM owns the snackbar / retry surface — the
 * picker has nothing to handle.
 */
sealed interface BatchMovePickerEvent {
    /**
     * User confirmed a move-target. [targetParentId] is the folder the
     * batch should be moved into (never null — root-level targets land
     * via the synthetic "Root" entry on the tree, which carries the real
     * folder id, not `null`; the picker does not expose a "move to root"
     * shortcut today).
     */
    data class MoveConfirmed(val targetParentId: String) : BatchMovePickerEvent

    /** User tapped back / system back without confirming. Pop without dispatch. */
    data object NavigateBack : BatchMovePickerEvent
}
