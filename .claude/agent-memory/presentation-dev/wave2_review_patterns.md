---
name: Wave 2 review patterns — presentation layer
description: Recurring UI / ViewModel / DS-component findings from the Wave 2 retrofit review (PRs #8–#15, 2026-04-15). Apply proactively when writing screens, ViewModels, navigation wiring, and design-system components.
type: feedback
---

Bake these into new presentation work up-front. Full rationale in the main
Claude-level memory entries `feedback_presentation_patterns` and
`feedback_error_layer_boundaries`.

## ViewModels: `onStart()`, not `init { load() }`

```kotlin
class FooViewModel(...) : ViewModel() {
    private var started = false

    fun onStart() {
        if (started) return
        started = true
        networkObserver.isConnected.onEach { ... }.launchIn(viewModelScope)
        loadFoo()
    }
}

// Route composable
val viewModel = koinViewModel<FooViewModel>()
LaunchedEffect(Unit) { viewModel.onStart() }
```

Ties load timing to the UI lifecycle instead of VM construction (= DI wiring
time). Tests don't implicitly hit the network. Reloads restart on
re-subscription.

## `LaunchedEffect` for side effects in nav graph composables

Any `savedStateHandle.get()` / `remove()` / `vm.onAction()` /
`navController.popBackStack()` called from nav-graph result handling must
be wrapped — recomposition can re-fire it.

```kotlin
val savedStateHandle = navController.currentBackStackEntry?.savedStateHandle
LaunchedEffect(savedStateHandle) {
    val result = savedStateHandle?.get<String>("key") ?: return@LaunchedEffect
    savedStateHandle.remove<String>("key")
    viewModel.onAction(SomeAction(result))
}
```

## `MutableStateFlow.update { }` lambdas stay pure

`update` is a non-suspend CAS-retry loop. Suspend work inside doesn't
compile, and if it did, would re-invoke under contention (network call
fires N times per toggle). Compute outside, copy inside:

```kotlin
viewModelScope.launch {
    val newTree = toggleInList(_state.value.rootFolders, id)  // suspend work outside
    _state.update { it.copy(rootFolders = newTree) }          // pure copy inside
}
```

Bigger win: flatten state so `update { }` is always a trivial `copy`
(e.g. `Set<String> expandedIds` + `Map<String, List<_>> childrenById` instead
of rewriting a deep tree).

## Click lambdas capture a state snapshot — no while-loops

```kotlin
// no — `state` here is the snapshot; currentFolder never re-reads
onItemClick = { id ->
    if (id == null) {
        while (state.currentFolder != null) onAction(NavigateUp)
    }
}

// yes — single atomic VM action
onItemClick = { id ->
    if (id == null) onAction(NavigateToRoot)
}

// VM side
NavigateToRoot -> {
    _state.update { it.copy(currentFolder = null, folderStack = emptyList()) }
    parentIdFlow.value = null
}
```

## `kotlin.time.Duration` for durations

```kotlin
import kotlin.time.Duration.Companion.milliseconds
private companion object { val DEBOUNCE = 300.milliseconds }

.debounce(DEBOUNCE)
```

Never `.debounce(300L)` — raw Long leaves units ambiguous at the call site.

## Every user-facing string via `stringResource`

No hardcoded English in screens, VMs, or design-system components — including
DS component defaults. If a DS component has a default icon with a
contentDescription, put the `stringResource(...)` call inside the @Composable
default lambda or drop the default and make callers pass it.

`contentDescription = syncStatus.name` or `contentDescription = "More options"`
are both violations. Decorative icons → `contentDescription = null` and never
use a text glyph (`" > "`) as a screen-reader-audible separator.

## Composable early `return` → wrap in `if` instead

```kotlin
// yes
if (path.size > 1) {
    Row(...) { ... }
}

// no
if (path.size <= 1) return
Row(...) { ... }
```

Early returns in composables don't throw — the UI just disappears, hiding
rendering bugs.

## Design-system components

- **Semantic colors through `MaterialTheme.colorScheme.*` and
  `MaterialTheme.colorScheme.extended.*`.** Never `Color.White` on a primary /
  error background — contrast rules flip in light theme. Pair each
  background with its `on*` tint (`primary`/`onPrimary`, `error`/`onError`,
  `extended.success`/`extended.onSuccess`, etc.). Memory:
  `feedback_extended_colors_pattern`.
- **Extract supporting types to their own files.** Component file stays
  the `@Composable`. `enum class SyncStatus`, `data class BreadcrumbItem`,
  `data class FileTypeStyle` each get their own `.kt`. Tests and non-UI
  callers can import them without pulling in Compose.
- **`modifier: Modifier = Modifier` as the first OPTIONAL parameter.** After
  required params, before other optional ones. Matches Material3 conventions
  (`Scaffold`, `Button`, etc.).
- **`enabled = false` needs proper semantics.** A FAB that "just gates the
  callback" still looks clickable to accessibility services. Apply
  `Modifier.semantics { if (!enabled) disabled(); role = Role.Button }`.
- **Loading + destructive defaults:** `FoldioDialog.isConfirmLoading` must
  disable the destructive button too, not only the primary one.

## Error → UiText dispatch in ViewModels

When a repository call can fail with a feature-specific error
(`FileManagementError.DuplicateName`, etc.) as well as core `DataError.Remote.*`,
the ViewModel needs a local dispatch helper:

```kotlin
import com.plcoding.foldio.core.presentation.util.toUiText
import com.plcoding.foldio.filemanagement.presentation.util.toUiText as toFeatureUiText

private fun DataError.toDispatchedUiText(): UiText = when (this) {
    is FileManagementError -> toFeatureUiText()
    else -> toUiText()
}
```

Kotlin extensions resolve statically — calling `.toUiText()` on a
`DataError`-typed variable always picks the core one, even if the runtime
value is a `FileManagementError`. The explicit `when (this) is` branch
steers to the feature's mapping, which is owned by the feature's
presentation layer (not imported into core's DataErrorToUiText).
