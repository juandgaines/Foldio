# ViewModel Patterns

## Basic Loading Pattern

```kotlin
private fun loadItems() {
    viewModelScope.launch {
        _state.update { it.copy(isLoading = true) }
        service.getItems()
            .onSuccess { items ->
                _state.update { it.copy(
                    items = items.map { it.toUi() },
                    isLoading = false
                )}
            }
            .onFailure { error ->
                _state.update { it.copy(
                    error = error.toUiText(),
                    isLoading = false
                )}
            }
    }
}
```

## Debounced Search

```kotlin
class SearchViewModel(private val searchService: SearchService) : ViewModel() {

    private val _state = MutableStateFlow(SearchState())
    val state = _state
        .onStart { observeSearchQuery() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), SearchState())

    private fun observeSearchQuery() {
        snapshotFlow { _state.value.searchQuery }
            .debounce(300L)
            .filter { it.length >= 2 }
            .distinctUntilChanged()
            .onEach { query ->
                _state.update { it.copy(isSearching = true) }
                searchService.search(query)
                    .onSuccess { results ->
                        _state.update { it.copy(results = results, isSearching = false) }
                    }
                    .onFailure { error ->
                        _state.update { it.copy(error = error.toUiText(), isSearching = false) }
                    }
            }
            .launchIn(viewModelScope)
    }
}
```

## Combining Multiple Flows

```kotlin
val state = combine(
    _uiState,
    repository.observeItems(),
    sessionStorage.observeAuthInfo()
) { uiState, items, authInfo ->
    uiState.copy(
        items = items.map { it.toUi() },
        currentUser = authInfo?.userId
    )
}
.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), InitialState())
```

## Lazy Initial Load (Load Once)

```kotlin
private var hasLoadedInitialData = false

private fun loadInitialData() {
    if (hasLoadedInitialData) return
    hasLoadedInitialData = true

    viewModelScope.launch {
        // Load data...
    }
}
```
