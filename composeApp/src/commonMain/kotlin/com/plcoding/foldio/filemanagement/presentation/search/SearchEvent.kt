package com.plcoding.foldio.filemanagement.presentation.search

sealed interface SearchEvent {
    data class NavigateToItem(val itemId: String, val parentId: String?) : SearchEvent
    data object NavigateBack : SearchEvent
}
