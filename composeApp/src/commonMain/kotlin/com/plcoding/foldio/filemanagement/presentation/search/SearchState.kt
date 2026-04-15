package com.plcoding.foldio.filemanagement.presentation.search

/**
 * Search screen state. The result list is NOT part of state — it's a
 * `LazyPagingItems<Item>` collected directly in the screen from
 * [SearchViewModel.pagedResults]. Load/error/empty states come from
 * `LoadState` on the paging items, not from ViewModel state.
 */
data class SearchState(
    val query: String = "",
    val searchEverywhere: Boolean = false,
)
