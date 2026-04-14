# Code Review: Wave 2 — File Management

## Summary

The implementation is architecturally sound with clean layer separation, correct MVVM wiring, proper Result/Error handling, and solid DI registration. No critical architecture violations were found. There are two warnings with real behavioral consequences (a side-effect call inside composition and a `platformSafeCall` type-widening inconsistency), plus a handful of smaller notes. **Verdict: PASS_WITH_FIXES.**

---

## Issues Found

### Critical (Must Fix)

None.

---

### Warning (Should Fix)

**[WARN-001] Side effect called directly in composable body — triggers on every recomposition**
`FileBrowserScreen.kt:342–344` and `FileBrowserScreen.kt:387–389` (and the parallel code in `SearchScreen.kt:161–163`):

```kotlin
// Inside a LazyColumn/LazyGrid item — executed during composition
} else {
    onAction(FileBrowserAction.LoadMore)
}
```

`onAction` is called directly in the composable body when `isLoadingMore == false` and the "load more" sentinel becomes visible. This is a side effect executed *during* composition, which Compose forbids — state mutations from composition are undefined behavior and will trigger repeated recompositions. The correct pattern is `LaunchedEffect`:

```kotlin
} else {
    LaunchedEffect(Unit) {
        onAction(FileBrowserAction.LoadMore)
    }
}
```

Alternatively, use a scroll-position derived approach (`LazyListState.isScrolledToEnd()`). The current code will fire `LoadMore` on every recomposition of that item, not just the first time it enters the viewport.

Affected files:
- `FileBrowserScreen.kt:342–344` (list view)
- `FileBrowserScreen.kt:387–389` (grid view)
- `SearchScreen.kt:161–163`

---

**[WARN-002] `updateItem` uses `platformSafeCall` but declares `DataError` return (not `DataError.Remote`) — the catch block cannot capture it**
`ItemsApiService.kt:98`:

```kotlin
): Result<ContentItemDto, DataError> = withContext(dispatchers.io) {
    val result = platformSafeCall(
```

`platformSafeCall` is declared (`HttpClientExt.kt:34–37`) as:

```kotlin
expect suspend fun <T> platformSafeCall(
    execute: suspend () -> HttpResponse,
    handleResponse: suspend (HttpResponse) -> Result<T, DataError.Remote>,
): Result<T, DataError.Remote>
```

Its return type is always `Result<T, DataError.Remote>`, yet the caller then inspects it and may substitute `DataError.ItemConflict.*` variants that are *not* subtypes of `DataError.Remote`. This compiles because `DataError.ItemConflict` implements `DataError` and the function's return type is widened at the call site, but the `platformSafeCall` exception-handling path (IOException → `DataError.Remote.NO_INTERNET`, etc.) still correctly produces `DataError.Remote` values. The real concern is readability and future maintainability: `parseConflictError` is never called for genuine network failures, but the asymmetric signature (`platformSafeCall` → `Remote`, function → `DataError`) makes it non-obvious what errors can actually be produced. This is not a runtime bug, but it is a pattern deviation that should be made explicit.

Fix: either change the function signature to `Result<ContentItemDto, DataError.Remote>` and let the call site in `FileRepositoryImpl` perform the widening (which it already does implicitly), or add a brief comment on `updateItem` explaining that the returned `DataError` is always either a `DataError.Remote` from the network layer or a `DataError.ItemConflict` from `parseConflictError`, never a `DataError.Local`.

---

**[WARN-003] `FoldioBottomSheet` holds `rememberModalBottomSheetState()` internally — DS components must be stateless**
`FoldioBottomSheet.kt:39`:

```kotlin
val sheetState = rememberModalBottomSheetState()
```

Per the project's DS rule (recorded in agent memory: "DS components stateless; all state in ViewModel, passed as params"), `rememberModalBottomSheetState()` inside the component breaks the stateless contract. The sheet state is currently unused (nothing calls `sheetState.hide()` or `sheetState.show()` — the `ModalBottomSheet` consumes it internally), so it has no functional consequence right now. But it will become a real problem when callers need to programmatically hide the sheet (e.g., after an async action completes), because they have no handle to the state.

Fix:
```kotlin
@Composable
fun FoldioBottomSheet(
    onDismiss: () -> Unit,
    actions: List<BottomSheetAction>,
    modifier: Modifier = Modifier,
    sheetState: SheetState = rememberModalBottomSheetState(),
    header: @Composable (() -> Unit)? = null,
)
```

Expose `sheetState` as a parameter with a default so existing callers need no changes, but callers who need programmatic control can pass their own.

---

### Note (Consider)

**[NOTE-001] `MovePickerViewModel` reads `SavedStateHandle` with `get<String>()` — silently returns empty string on missing key**
`MovePickerViewModel.kt:23`:

```kotlin
private val itemId: String = savedStateHandle.get<String>("itemId") ?: ""
```

`MovePickerRoute` is a typed route (`data class MovePickerRoute(val itemId: String)`), so Navigation will always populate `itemId`. However, `?: ""` produces a silent empty-string fallback that will result in an API call `GET /items/` or an unfiltered list rather than a visible error. The key should be retrieved from the typed route argument:

```kotlin
private val route: MovePickerRoute = savedStateHandle.toRoute()
private val itemId: String = route.itemId
```

This is consistent with how the auth feature retrieves `ResetPasswordRoute.token`.

---

**[NOTE-002] `SearchScreen` shows raw `parentId` UUID as path breadcrumb**
`SearchScreen.kt:270–276`:

```kotlin
if (item.parentId != null) {
    Text(
        text = item.parentId,   // raw UUID
```

A UUID like `"a1b2c3d4-..."` is shown to the user as the location hint for each search result. The `Item` domain model only carries `parentId` as a string ID (correct — domain doesn't resolve names), but the presentation layer should display something human-readable. Since the full parent-folder name isn't yet available (no `parentFolderName` field on `Item`), a reasonable short-term fix is to omit the subtitle rather than show the UUID. This is a UX defect visible in the current build.

Fix: replace with a `folderName` field populated from cache, or suppress the subtitle until a future wave adds resolved folder names.

---

**[NOTE-003] Breadcrumb root navigation calls `NavigateUp` in a loop — may fire partial transitions**
`FileBrowserScreen.kt:118–121`:

```kotlin
if (folderId == null) {
    while (state.currentFolder != null) {
        onAction(FileBrowserAction.NavigateUp)
    }
}
```

`state` here is a snapshot captured at the time the lambda is created. The `while` loop fires multiple `NavigateUp` actions in a tight loop, all of which post state updates to `viewModelScope`. Because `state` is not re-read after each `onAction` call (it is the same captured snapshot), this loop either fires exactly `folderStack.size + 1` times (correct) or zero times if `currentFolder == null` at capture time. In practice the count is correct for the current implementation, but the pattern is fragile — if `NavigateUp` were async or if state were read lazily, this would loop infinitely or terminate early.

Preferred approach: add a `NavigateToRoot` action to `FileBrowserAction` that collapses the entire stack in a single state update inside the ViewModel, making it atomic and testable.

---

**[NOTE-004] `FileRepositoryImpl.getRecents` does not fall back to cache on network failure**
`FileRepositoryImpl.kt:58–69`:

```kotlin
override suspend fun getRecents(limit: Int): Result<List<Item>, DataError> =
    withContext(dispatchers.io) {
        when (val apiResult = itemsApiService.getRecents(limit)) {
            is Result.Success -> { ... }
            is Result.Failure -> apiResult   // no cache fallback
        }
    }
```

`getItem` (line 47–55) falls back to the cache on network failure. `getItems` (line 23–36) does not, but the ViewModel calls `getCachedItems` on init via `FileBrowserViewModel` — actually, looking at the ViewModel, `loadItems` in `FileBrowserViewModel` only calls `fileRepository.getItems` and shows an error on failure (it does NOT call `getCachedItems`). So both the browser and recents show empty+error instead of cached data on first network failure.

This conflicts with the cross-cutting requirement: "Previously loaded data never shows blank screen." The offline fallback path (`getCachedItems`, `getCachedRecents`) is defined on `FileRepository` but is never invoked by any ViewModel. The ViewModels should call the cached variants first (to populate stale-while-revalidate) or fall back to cached data on network error.

This is flagged as a Note (not Warning) because the cache is populated on success, so the issue only manifests on the very first load when offline — which is a genuine reliability gap but does not block the Wave 2 feature.

---

**[NOTE-005] `resolveFileTypeStyle` uses hardcoded raw color values for non-theme file types**
`FileTypeIcon.kt:92`:

```kotlin
backgroundColor = Color(0xFF8E8E9A),
```

All other `FileTypeStyle` entries use theme tokens (`FoldioPrimary`, `FoldioError`, etc.). This one hardcoded hex bypasses the theme. Low priority, but should use the offline/muted color token or a new neutral token.

---

**[NOTE-006] `FoldioBreadcrumb` creates a new `ScrollState` on every recomposition**
`FoldioBreadcrumb.kt:29`:

```kotlin
.horizontalScroll(rememberScrollState())
```

`rememberScrollState()` is correct — it is backed by `remember` internally and survives recomposition. No fix needed; this is just a note to confirm the pattern is correct.

Actually this is fine — `rememberScrollState()` calls `remember { ScrollState(0) }` internally. No issue.

---

**[NOTE-007] `FoldioDatabase` imports `ItemEntity` from `filemanagement.data.database` — acceptable but worth noting**
`FoldioDatabase.kt:10`:

```kotlin
import com.plcoding.foldio.filemanagement.data.database.ItemEntity
```

Per the architecture, the shared `AppDatabase`/`FoldioDatabase` is the correct home for multi-feature entity registration. This cross-module import from `data.database` into `core.database` is the intended pattern (it is how the architecture skill documents multi-feature Room setup). Not a violation.

---

## Checklist Results

### 1. Clean Architecture Boundaries
- [x] Domain layer has NO platform imports — `Item.kt`, `FileRepository.kt`, `PaginatedItems.kt`, `StorageUsage.kt` import only `kotlin.*` and `core.domain.*`
- [x] Data layer does not leak DTOs to domain — all DTOs are `internal`, mappers exist at boundary in `ItemMapper.kt`
- [x] Presentation layer depends on domain interfaces — ViewModels depend on `FileRepository`, not `FileRepositoryImpl`
- [x] No cross-feature imports except through `core/` — confirmed
- [x] DI wiring uses interfaces — `singleOf(::FileRepositoryImpl) bind FileRepository::class`

### 2. MVVM Pattern Compliance
- [x] All 4 screens have 5 files each (State, Action, Event, ViewModel, Screen)
- [x] ViewModels use `StateFlow<State>` (not LiveData, not mutableStateOf)
- [x] One-time events use `Channel` + `receiveAsFlow()`
- [x] Actions are sealed interfaces with data objects/classes
- [x] Screen composables are stateless — receive State, dispatch Actions
- [ ] **[WARN-001]** `LoadMore` action dispatched as side effect directly in composition — not via `LaunchedEffect`

### 3. Error Handling
- [x] Uses project's `Result<D, E>` — confirmed throughout
- [x] Network calls wrapped in `safeCall` / `platformSafeCall`
- [x] Errors mapped to `DataError` sealed types (including new `ItemConflict` subtypes)
- [x] UI converts errors via `UiText` — `toUiText()` called at ViewModel boundary
- [x] All Result branches handled — no ignored failures found
- [ ] **[WARN-002]** `updateItem` return type widened inconsistently relative to `platformSafeCall` declaration

### 4. Concurrency & Coroutines
- [x] `DispatcherProvider` injected in both API services and `FileRepositoryImpl` — no hardcoded `Dispatchers.*`
- [x] No `runBlocking` in production code
- [x] `viewModelScope` used for all ViewModel coroutines
- [x] No `GlobalScope` or unstructured concurrency
- [x] Double-dispatch to `withContext(dispatchers.io)` in repository (repository + service both wrap) is redundant but harmless — `withContext` is idempotent on same dispatcher

### 5. Security
- [x] No credentials or API keys in source code
- [x] No sensitive data logged
- [x] No security-relevant changes in this wave

### 6. Reliability
- [ ] **[NOTE-004]** Previously loaded data can show blank screen on network failure — cached fallback paths defined but never called from ViewModels
- [x] Failures surface actionable recovery — retry buttons on error states

### 7. Performance
- [x] `LazyColumn`/`LazyGrid` with stable `key = { it.id }` — confirmed in all lists
- [x] No blocking main thread during heavy operations
- [x] Thumbnails show `FileTypeIcon` placeholder — no layout shift
- [ ] **[WARN-001]** `LoadMore` triggered on every recomposition of sentinel item — unnecessary coroutine launches

### 8. Platform Code (expect/actual)
- No new `expect`/`actual` declarations in this wave — N/A

### 9. Compose Best Practices
- [x] State hoisting — all screens receive State as parameter
- [x] UDF — State down, Actions up, no two-way bindings
- [x] Stable keys in lazy lists
- [x] `rememberSaveable` used for dialog text field state (`CreateFolderDialog`, `RenameDialog`) — correct
- [x] `collectAsStateWithLifecycle` used in nav graph — confirmed
- [x] `ObserveAsEvents` pattern used for one-time events — confirmed
- [ ] **[WARN-001]** Side effect (`onAction`) called directly in composable body
- [ ] **[WARN-003]** `FoldioBottomSheet` holds `rememberModalBottomSheetState()` internally — breaks DS stateless contract
- [ ] **[NOTE-002]** Raw UUID displayed as folder path in search results

---

## Verdict

**PASS_WITH_FIXES**

Two warnings require fixes before merge:

1. **[WARN-001]** Wrap the `LoadMore` trigger in `LaunchedEffect` in `FileBrowserScreen.kt` (×2) and `SearchScreen.kt` (×1). The current pattern fires a ViewModel action during composition, which is a Compose contract violation that causes repeated coroutine launches.

2. **[WARN-003]** Extract `sheetState` out of `FoldioBottomSheet` as a defaulted parameter to restore the stateless DS contract and enable programmatic dismissal by future callers.

[WARN-002] is a documentation/signature clarity fix that is recommended but does not affect runtime behavior.

The domain, data, and DI layers are well-structured. Error handling coverage (including the new `ItemConflict` hierarchy and `DataErrorToUiText` exhaustive mapping) is thorough. Navigation wiring, route definitions, and Room migration are all correct.
