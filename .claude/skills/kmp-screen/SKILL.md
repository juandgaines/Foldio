---
name: kmp-screen
description: Create MVVM screens with Screen.kt, ViewModel, State, Action, and Event files plus DI and navigation wiring. Use when building a new screen, page, or composable view in Android or Compose Multiplatform.
---

# KMP Screen Creator

Every screen consists of **5 files** plus DI and navigation wiring, living in a feature's presentation module:

```
<name>/presentation/src/commonMain/kotlin/com/<yourcompany>/<name>/presentation/
  my_screen/
    MyScreenAction.kt     ← User interactions (sealed interface)
    MyScreenEvent.kt      ← One-time UI events like navigation (sealed interface)
    MyScreenState.kt      ← Immutable UI state (data class with defaults)
    MyScreenViewModel.kt  ← State management + business logic
    MyScreen.kt           ← Two composables: Root (stateful) + Screen (stateless)
```

## Core Concepts

**Action** = user input flowing **into** the ViewModel (button clicks, text input). Navigation-only actions are handled in Root with `else -> Unit` in ViewModel.

**Event** = one-time signals flowing **out** of the ViewModel (navigate, show snackbar). Sent via `Channel`, collected with `ObserveAsEvents`.

**Root/Screen split** = Root is stateful (ViewModel, state collection, event handling, navigation callbacks). Screen is stateless (receives `state` + `onAction`, fully previewable).

## Key Patterns

- State: `MutableStateFlow` → `.stateIn(viewModelScope, WhileSubscribed(5_000L), InitialState())`
- Events: `Channel<Event>` → `.receiveAsFlow()`
- Initial load: `.onStart { }` block on the state flow
- Action routing: `when (action) { ... else -> Unit }` for navigation-only actions

## Code Templates & Examples

- For the **5-file template** with full code, see [examples/screen-template.md](examples/screen-template.md)
- For **State file patterns** (forms, lists, detail, search), see [examples/state-examples.md](examples/state-examples.md)
- For **ViewModel patterns** (loading, debounce, combine flows), see [examples/viewmodel-patterns.md](examples/viewmodel-patterns.md)

## See Also

- **kmp-navigation** — Wiring screens into navigation graphs
- **kmp-error-handling** — Converting errors to UiText in ViewModels
- **kmp-di-module** — Registering ViewModels with Koin
- **kmp-design-system** — Using ChirpButton, ChirpTextField, and other UI components
- **kmp-dispatcher-provider** — Controlling coroutine dispatchers in ViewModels

## Conventions

- **Package naming**: snake_case for screen packages (e.g., `chat_detail`, `create_chat`)
- **Compose imports**: `collectAsStateWithLifecycle`, NOT `collectAsState`
- **Koin injection**: `org.koin.compose.viewmodel.koinViewModel`
- **Error display**: `DataError.toUiText()` from `core:presentation`
- **String resources**: `UiText.Resource(Res.string.xxx)` for user-facing text, `UiText.DynamicString` for server messages
- **Screen wrapper**: Use your design system's scaffold component for standard screens
