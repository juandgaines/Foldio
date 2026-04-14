package com.plcoding.foldio.filemanagement.presentation.recents

sealed interface RecentsEvent {
    data class NavigateToItem(val itemId: String, val parentId: String?) : RecentsEvent
}
