package com.plcoding.foldio.filemanagement.presentation.search

import com.plcoding.foldio.filemanagement.domain.Item

sealed interface SearchAction {
    data class OnQueryChange(val query: String) : SearchAction
    data object ClearQuery : SearchAction
    data class OnResultClick(val item: Item) : SearchAction
    data object ToggleSearchEverywhere : SearchAction
    data object GoBack : SearchAction
}
