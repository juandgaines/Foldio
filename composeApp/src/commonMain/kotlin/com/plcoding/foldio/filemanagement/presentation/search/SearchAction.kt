package com.plcoding.foldio.filemanagement.presentation.search

import com.plcoding.foldio.filemanagement.domain.Item

sealed interface SearchAction {
    data class OnQueryChange(val query: String) : SearchAction
    data object ClearQuery : SearchAction
    /**
     * User tapped a search-result row. Navigates to the item and persists the
     * active query to recent searches — tapping a result is a "commit" signal
     * in this search-as-you-type screen, so it seeds recents even when the user
     * never pressed the IME Search key (see [SubmitQuery]).
     */
    data class OnResultClick(val item: Item) : SearchAction
    data class SetScope(val scope: SearchScope) : SearchAction
    data object GoBack : SearchAction

    /**
     * User submitted the current query (e.g. tapped the IME Search action).
     * Triggers a `RecentSearchesRepository.save(query)` so the entry shows
     * up in the recents row next time the field is blank.
     */
    data object SubmitQuery : SearchAction

    /** User tapped a row in the recents section. Populates the query. */
    data class PickRecent(val query: String) : SearchAction

    /**
     * User asked to remove a single recent entry (per-row delete). Wiring
     * the affordance is deferred until the DS atom exposes a per-row
     * delete control — for now the VM can handle it but the screen has
     * no trigger.
     */
    data class RemoveRecent(val query: String) : SearchAction

    /** User tapped "Clear all" in the recents header. */
    data object ClearAllRecents : SearchAction
}
