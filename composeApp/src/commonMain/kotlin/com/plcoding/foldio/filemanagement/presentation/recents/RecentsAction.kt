package com.plcoding.foldio.filemanagement.presentation.recents

import com.plcoding.foldio.filemanagement.domain.Item

sealed interface RecentsAction {
    data class OnItemClick(val item: Item) : RecentsAction
    data object Refresh : RecentsAction
}
