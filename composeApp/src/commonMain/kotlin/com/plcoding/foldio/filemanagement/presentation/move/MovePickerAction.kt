package com.plcoding.foldio.filemanagement.presentation.move

sealed interface MovePickerAction {
    data class ToggleFolder(val folderId: String) : MovePickerAction
    data class SelectFolder(val folderId: String) : MovePickerAction
    data object ConfirmMove : MovePickerAction
    data object GoBack : MovePickerAction
}
