package com.plcoding.foldio.filemanagement.presentation.move

import com.plcoding.foldio.core.presentation.util.UiText

/**
 * UPG-014: one-time events from the single-item Move picker.
 *
 * The single-item picker performs the move PATCH itself (AC-002-094) so it
 * can stay open on CIRCULAR_MOVE / VERSION_CONFLICT. On success the host
 * (FileBrowserScreen) dismisses the dialog and triggers a refresh.
 */
sealed interface MovePickerEvent {
    /**
     * Emitted when the move PATCH completes successfully. The picker has
     * already performed the PATCH + cache upsert. Host should dismiss the
     * dialog and trigger Refresh on the surrounding feature. [folderName] is
     * the destination folder's display name, carried so the host can show the
     * unified "Moved to X" snackbar (the destination isn't on screen).
     */
    data class MoveSucceeded(val folderName: String) : MovePickerEvent

    /** User cancelled / dismissed the picker. Host should dismiss the dialog. */
    data object Cancelled : MovePickerEvent

    data class ShowError(val message: UiText) : MovePickerEvent
}
