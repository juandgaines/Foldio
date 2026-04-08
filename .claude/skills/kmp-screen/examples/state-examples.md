# State File Patterns

## Simple Form Screen

```kotlin
data class LoginState(
    val email: String = "",
    val password: String = "",
    val isPasswordVisible: Boolean = false,
    val isLoggingIn: Boolean = false,
    val error: UiText? = null
)
```

## List Screen

```kotlin
data class ItemListState(
    val items: List<ItemUi> = emptyList(),
    val error: UiText? = null,
    val isUserMenuOpen: Boolean = false,
    val selectedItemId: String? = null,
    val isLoading: Boolean = false,
)
```

## Detail Screen

```kotlin
data class ItemDetailState(
    val itemId: String? = null,
    val title: String = "",
    val content: String = "",
    val isLoading: Boolean = false,
    val error: UiText? = null,
    val isEditing: Boolean = false,
)
```

## Search Screen

```kotlin
data class SearchState(
    val searchQuery: String = "",
    val searchResults: List<SearchResultUi> = emptyList(),
    val selectedResults: List<SearchResultUi> = emptyList(),
    val isSearching: Boolean = false,
    val error: UiText? = null
)
```

## Key Patterns

1. **All fields have defaults** — enables `MutableStateFlow(MyState())` initialization
2. **UiText for errors** — never raw strings for user-facing error messages
3. **UI model types** (e.g., `ItemUi`) — domain models mapped to presentation-layer models before entering state
4. **Boolean flags** for UI state (loading, visibility toggles, dialog state)
5. **Nullable optional state** (e.g., `selectedItemId: String? = null`) — null means "not selected"
