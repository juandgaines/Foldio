package com.plcoding.foldio.filemanagement.presentation.move

import com.plcoding.foldio.core.presentation.util.UiText

sealed interface MovePickerEvent {
    data class MoveConfirmed(val targetParentId: String) : MovePickerEvent
    data object NavigateBack : MovePickerEvent
    data class ShowError(val message: UiText) : MovePickerEvent
}
