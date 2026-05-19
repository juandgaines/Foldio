package com.plcoding.foldio.filemanagement.presentation.search

/**
 * Search screen state. The result list is NOT part of state — it's a
 * `LazyPagingItems<Item>` collected directly in the screen from
 * [SearchViewModel.pagedResults]. Load/error/empty states come from
 * `LoadState` on the paging items, not from ViewModel state.
 *
 * [currentFolderId] is the folder the user opened Search from (null when
 * Search was launched from Home / root). It drives:
 *   - whether the "Current" scope chip is shown at all (hidden when null),
 *   - the effective `parentId` sent to `GET /search` when [scope] is
 *     [SearchScope.Current] (AC-W6-030).
 *
 * [scope] is the currently selected scope chip. Default is
 * [SearchScope.Current] when [currentFolderId] != null, else
 * [SearchScope.Everywhere] (decided by the VM at construction time).
 */
data class SearchState(
    val query: String = "",
    val currentFolderId: String? = null,
    val currentFolderName: String? = null,
    val scope: SearchScope = SearchScope.Everywhere,
    val isOffline: Boolean = false,
    /**
     * Most-recent-first list of saved query strings. Populated by
     * `RecentSearchesRepository.observeRecent(limit=10)`. When the query
     * field is blank and this list is non-empty the screen renders the
     * recents section instead of the no-input empty state.
     */
    val recentSearches: List<String> = emptyList(),
)
