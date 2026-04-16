package com.plcoding.foldio.filemanagement.presentation.move

import com.plcoding.foldio.core.presentation.util.UiText

sealed interface MovePickerEvent {
    /**
     * Emitted when the move API call completes successfully. The picker has
     * already performed the PATCH + cache upsert — the caller only needs to
     * pop back. No targetParentId is returned because the move is already
     * durable on both server and local Room at this point (AC-002-094).
     */
    data object MoveSucceeded : MovePickerEvent
    data object NavigateBack : MovePickerEvent
    data class ShowError(val message: UiText) : MovePickerEvent
}
