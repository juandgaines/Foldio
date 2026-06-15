package com.plcoding.foldio.filemanagement.presentation.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.PagingData
import androidx.paging.cachedIn
import com.plcoding.foldio.core.data.network.NetworkObserver
import com.plcoding.foldio.filemanagement.domain.FileRepository
import com.plcoding.foldio.filemanagement.domain.Item
import com.plcoding.foldio.filemanagement.domain.ItemPathResolver
import com.plcoding.foldio.filemanagement.domain.RecentSearchesRepository
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.milliseconds

@OptIn(FlowPreview::class, kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class SearchViewModel(
    private val fileRepository: FileRepository,
    private val networkObserver: NetworkObserver,
    private val itemPathResolver: ItemPathResolver,
    private val recentSearchesRepository: RecentSearchesRepository,
    currentFolderId: String? = null,
    currentFolderName: String? = null,
) : ViewModel() {

    /**
     * AC-W6-016: looks up the parent-folder breadcrumb for a result row.
     * The screen calls this from a `produceState` per row; the resolver
     * walks Room and caches results. Suspended (not `state`-based) because
     * the per-item path is independent of the screen's main StateFlow and
     * caching is the resolver's responsibility.
     */
    suspend fun resolveParentPath(itemId: String): String =
        itemPathResolver.resolve(itemId)

    private val _state = MutableStateFlow(
        SearchState(
            currentFolderId = currentFolderId,
            currentFolderName = currentFolderName,
            // AC-W6-013: default to Current when launched inside a folder;
            // root entry (no current folder) falls back to Everywhere — the
            // chips strip hides Current in that case per AC-W6-030.
            scope = if (currentFolderId != null) SearchScope.Current else SearchScope.Everywhere,
        )
    )
    val state = _state.asStateFlow()

    private val eventChannel = Channel<SearchEvent>()
    val events = eventChannel.receiveAsFlow()

    private var started = false

    /**
     * Idempotent first-collection hook called by the screen from
     * `LaunchedEffect(Unit)`. Subscribes to the connectivity observer so
     * [SearchState.isOffline] stays in sync — driving the "Everywhere" chip
     * enabled state and the offline banner (OFF-002 / AC-W6-015). Matches
     * the standing project pattern (see RecentsViewModel.onStart) per
     * `feedback_presentation_patterns`.
     */
    fun onStart() {
        if (started) return
        started = true
        networkObserver.isConnected
            .onEach { connected ->
                _state.update { it.copy(isOffline = !connected) }
            }
            .launchIn(viewModelScope)

        // Mirror persisted recent searches into state so the screen can
        // render `FoldioRecentSearchesList` when the query is blank and the
        // user has prior history. The repo's `observeRecent` is backed by a
        // Room Flow — emissions are automatic on save/delete/clearAll.
        recentSearchesRepository.observeRecent(limit = RECENTS_LIMIT)
            .onEach { recents ->
                _state.update { it.copy(recentSearches = recents.map { entry -> entry.query }) }
            }
            .launchIn(viewModelScope)
    }

    /**
     * Debounced, auto-cancelling paged search. The flow reacts to changes in
     * the (query, scope, currentFolderId) tuple:
     *   - On each keystroke, waits [DEBOUNCE] before hitting the API (avoids
     *     burst traffic for rapid typing).
     *   - `flatMapLatest` cancels the in-flight paging scope when any input
     *     changes, so stale responses never reach the UI.
     *   - Blank queries emit an empty `PagingData` so the UI shows the default
     *     empty state instead of loading.
     *   - `.cachedIn(viewModelScope)` keeps paging state across config changes
     *     and reuses fetched pages on recomposition.
     *
     * Scope handling (AC-W6-030):
     *   - [SearchScope.Current] forwards [SearchState.currentFolderId] as
     *     `parentId`. When the user is at root (currentFolderId == null) the
     *     scope falls back to Everywhere — the chips strip is responsible
     *     for not letting the user reach Current in that case, but the data
     *     layer still does the safe thing.
     *   - [SearchScope.Everywhere] passes `parentId = null`.
     */
    val pagedResults: Flow<PagingData<Item>> = _state
        .map { SearchInputs(it.query, it.scope, it.currentFolderId) }
        .distinctUntilChanged()
        .debounce(DEBOUNCE)
        .flatMapLatest { inputs ->
            if (inputs.query.isBlank()) {
                flowOf(PagingData.empty())
            } else {
                val parentId = when (inputs.scope) {
                    SearchScope.Current -> inputs.currentFolderId
                    SearchScope.Everywhere -> null
                }
                fileRepository.searchPaged(query = inputs.query, parentId = parentId)
            }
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
                // Search-as-you-type: tapping a result is a real "commit"
                // signal, so seed the recents list here too — most users never
                // press the IME Search key, so SubmitQuery alone left the
                // recents table permanently empty. Mirrors the SubmitQuery path.
                val trimmed = _state.value.query.trim()
                viewModelScope.launch {
                    if (trimmed.isNotEmpty()) recentSearchesRepository.save(trimmed)
                    eventChannel.send(
                        SearchEvent.NavigateToItem(
                            itemId = action.item.id,
                            parentId = action.item.parentId,
                        )
                    )
                }
            }
            is SearchAction.SetScope -> {
                _state.update { it.copy(scope = action.scope) }
            }
            SearchAction.GoBack -> {
                viewModelScope.launch { eventChannel.send(SearchEvent.NavigateBack) }
            }
            SearchAction.SubmitQuery -> {
                val trimmed = _state.value.query.trim()
                if (trimmed.isEmpty()) return
                viewModelScope.launch { recentSearchesRepository.save(trimmed) }
            }
            is SearchAction.PickRecent -> {
                _state.update { it.copy(query = action.query) }
                // Re-save so picking a recent bumps it to the top of the
                // list — `lastUsedAt` refreshes on duplicate insertion per
                // the repo contract.
                viewModelScope.launch { recentSearchesRepository.save(action.query) }
            }
            is SearchAction.RemoveRecent -> {
                viewModelScope.launch { recentSearchesRepository.delete(action.query) }
            }
            SearchAction.ClearAllRecents -> {
                viewModelScope.launch { recentSearchesRepository.clearAll() }
            }
        }
    }

    private data class SearchInputs(
        val query: String,
        val scope: SearchScope,
        val currentFolderId: String?,
    )

    private companion object {
        val DEBOUNCE = 300.milliseconds
        const val RECENTS_LIMIT = 10
    }
}
