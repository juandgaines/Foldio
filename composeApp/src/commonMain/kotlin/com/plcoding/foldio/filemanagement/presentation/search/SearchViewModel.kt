package com.plcoding.foldio.filemanagement.presentation.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.PagingData
import androidx.paging.cachedIn
import com.plcoding.foldio.filemanagement.domain.FileRepository
import com.plcoding.foldio.filemanagement.domain.Item
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.milliseconds

@OptIn(FlowPreview::class, kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class SearchViewModel(
    private val fileRepository: FileRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(SearchState())
    val state = _state.asStateFlow()

    private val eventChannel = Channel<SearchEvent>()
    val events = eventChannel.receiveAsFlow()

    /**
     * Debounced, auto-cancelling paged search. The flow reacts to [SearchState.query]
     * changes:
     *   - On each keystroke, waits [DEBOUNCE_MS] before hitting the API (avoids
     *     burst traffic for rapid typing).
     *   - `flatMapLatest` cancels the in-flight paging scope when the query
     *     changes, so stale responses never reach the UI.
     *   - Blank queries emit an empty `PagingData` so the UI shows the default
     *     empty state instead of loading.
     *   - `.cachedIn(viewModelScope)` keeps paging state across config changes
     *     and reuses fetched pages on recomposition.
     */
    val pagedResults: Flow<PagingData<Item>> = _state
        .map { it.query }
        .debounce(DEBOUNCE)
        .flatMapLatest { query ->
            if (query.isBlank()) flowOf(PagingData.empty())
            else fileRepository.searchPaged(query)
        }
        .cachedIn(viewModelScope)

    fun onAction(action: SearchAction) {
        when (action) {
            is SearchAction.OnQueryChange -> {
                _state.update { it.copy(query = action.query) }
            }
            SearchAction.ClearQuery -> {
                _state.update { it.copy(query = "") }
            }
            is SearchAction.OnResultClick -> {
                viewModelScope.launch {
                    eventChannel.send(
                        SearchEvent.NavigateToItem(
                            itemId = action.item.id,
                            parentId = action.item.parentId,
                        )
                    )
                }
            }
            SearchAction.ToggleSearchEverywhere -> {
                _state.update { it.copy(searchEverywhere = !it.searchEverywhere) }
                // Query stays the same; paging flow is unaffected since searchEverywhere
                // is not yet wired into the API (Wave 2 scope limitation).
            }
            SearchAction.GoBack -> {
                viewModelScope.launch { eventChannel.send(SearchEvent.NavigateBack) }
            }
        }
    }

    private companion object {
        val DEBOUNCE = 300.milliseconds
    }
}
