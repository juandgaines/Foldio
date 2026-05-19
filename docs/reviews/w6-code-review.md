# Code Review: W6 — Search

**Branch:** `feature/w6-w7-search-recents` · **HEAD:** `f4488fe`
**Reviewer:** code-reviewer agent · **Date:** 2026-05-19

---

## Summary

**PASS WITH ISSUES.** The architecture is sound and the core data-flow — debounce → flatMapLatest → Pager → SearchPagingSource with parentId plumbing — is implemented correctly. Two warnings and four notes; no critical blockers to merge.

**0 CRITICAL · 2 WARNING · 4 NOTES**

---

## Issues Found

### Warning (Should Fix)

**[WARN-001]** `ItemPathResolverImpl.kt:41` — Double-mutex-lock pattern has a TOCTOU gap.

```kotlin
// lock #1 — cache check
mutex.withLock { cache[itemId] }?.let { return it }

// ... expensive Room walk (unlocked) ...

// lock #2 — write
mutex.withLock { put(itemId, path) }
```

Two concurrent callers for the same `itemId` can both miss the cache (both see `null` on lock #1), then both walk Room, then both write the same value on lock #2. Outcome is an innocuous duplicate write, not a correctness bug — but the double-lock pattern is misleading: it implies the lock guards the whole operation when it only guards each micro-step. Consolidate into a single `mutex.withLock` block and use a `getOrPut`-style check inside:

```kotlin
mutex.withLock { cache[itemId] }?.let { return it }
val path = computePath(itemId)     // private suspend, no lock held
mutex.withLock {
    cache.getOrPut(itemId) { path.also { put(itemId, it) } }
}
```

Or simpler: use a single `Mutex`-guarded coroutine scope where the cache lookup and Room walk are serialized together. The performance cost is negligible (Room is already main-safe; this is a short I/O per row).

**[WARN-002]** `SearchScreen.kt:87` — `resolveParentPath` parameter is nullable (`(suspend (String) -> String)?`) with a `ROOT_LABEL` fallback.

The nullable-lambda pattern was chosen for preview/golden contexts. However it means the production composable silently degrades to "Root" for every row if the caller forgets to pass the resolver — there is no compile-time or runtime warning. The production call site (`HomeNavGraph.kt:344`) passes the resolver correctly, so this is not broken today. But the API surface is risky: a future screen that reuses `SearchScreen` without reading the callsite closely will silently show "Root" everywhere.

Recommended: make `resolveParentPath` non-null and provide a distinct `@Preview`-only default via a separate preview wrapper, matching the pattern used for `FoldioBrandTopBar` previews elsewhere in the codebase.

---

### Notes (Consider)

**[NOTE-001]** `SearchScreen.kt:303-306` — `onOverflowClick = onClick` routes both the row click and the "overflow" slot to the same lambda. The `onOverflowClick` parameter is suppressed with `@Suppress("UNUSED_EXPRESSION")` inside `FoldioSearchListItem`. This is not a bug, but the API noise suggests `onOverflowClick` should be removed from `FoldioSearchListItem` in a future DS cleanup PR; it was retained for "source compatibility" per the KDoc, but no caller wires it to a distinct action today.

**[NOTE-002]** `SearchState` has no `@Stable` or `@Immutable` annotation. `SearchState` is a `data class` backed by primitive/nullable-String fields, so the Compose compiler infers stability correctly. This is fine — just note it for consistency if the project ever adopts explicit stability annotations across all state classes.

**[NOTE-003]** `SearchViewModelTest.kt:101-113` — `paged flow forwards parentId` test collects `pagedResults` with a raw `launch { vm.pagedResults.toList(...) }`. This works with `UnconfinedTestDispatcher` but the `pagingJob.cancel()` at teardown is the only thing stopping an infinite-running `toList`. Consider wrapping the paging collection in `turbine` or using `awaitItem` to make the intent of each paged-flow assertion clearer and avoid the cancel-to-stop anti-pattern.

**[NOTE-004]** `HomeNavGraph.kt:329-332` — `NavigateToItem` navigates to `FileBrowserRoute(openParentId = event.parentId)` with `popUpTo<FileBrowserRoute>(inclusive = true)`. When Search was opened from `HomeScreen` (no FileBrowserRoute on the back stack), `popUpTo<FileBrowserRoute>` is a no-op — navigation still works but the intent-comment ("replaces the existing FileBrowser entry") is only accurate for the Files entry point, not the Home entry point. No behavioral bug; add a clarifying comment that the `popUpTo` is a no-op from Home and the nav still lands correctly.

---

## Checklist Results

### 1. Clean Architecture Boundaries
- [x] Domain layer has no platform imports
- [x] `ItemPathResolver` placed in `filemanagement/domain/` — correct; it is feature-scoped, not core
- [x] `ItemPathResolverImpl` in `filemanagement/data/` — correct layer
- [x] Data layer does not leak DTOs to domain — `SearchPagingSource.kt:52` calls `.toDomain()`
- [x] Presentation depends on domain interfaces (`FileRepository`, `ItemPathResolver`, `NetworkObserver`)
- [x] No cross-feature imports in search files
- [x] DI wiring correct: `singleOf(::ItemPathResolverImpl) bind ItemPathResolver::class` (`FileManagementModule.kt:25`)

### 2. MVVM Pattern Compliance
- [x] All 5 files present: `SearchState`, `SearchAction`, `SearchEvent`, `SearchViewModel`, `SearchScreen`
- [x] `SearchScope` enum extracted to own file
- [x] ViewModel exposes `StateFlow<SearchState>` via `.asStateFlow()`
- [x] One-time events use `Channel` + `receiveAsFlow()` — `SearchViewModel.kt:57-58`
- [x] `SearchAction` is sealed interface with data objects/classes
- [x] Screen composable is stateless — receives `state`, dispatches `SearchAction`
- [x] `pagedResults: Flow<PagingData<Item>>` exposed from ViewModel (not in state — correct for Paging 3)

### 3. Error Handling
- [x] Uses project `Result<D, E>` (not `kotlin.Result`) — `SearchPagingSource.kt:6`
- [x] API calls go through `httpClient.get` helper which uses `platformSafeCall` internally
- [x] Errors mapped via `DataErrorException` wrapper at Paging boundary
- [x] Error state surfaced via `FoldioErrorState` with Retry CTA
- [x] All Result branches handled in `SearchPagingSource.load()`

### 4. Concurrency & Coroutines
- [x] No hardcoded `Dispatchers.*` in production search code
- [x] No `runBlocking` in production code
- [x] `viewModelScope` used for ViewModel coroutines
- [x] `flatMapLatest` correctly cancels in-flight paging scopes on input change
- [x] `cachedIn(viewModelScope)` prevents re-fetch on recomposition — `SearchViewModel.kt:108`
- [x] `distinctUntilChanged()` on `SearchInputs` prevents spurious re-keys
- [x] Room is main-safe; `ItemPathResolverImpl` calls `itemDao.getById` without unnecessary `withContext`
- [ ] WARN: double-mutex-lock in `ItemPathResolverImpl` — see WARN-001

### 5. Security
- [x] No credentials or API keys in source
- [x] Search results not persisted to Room (`SearchPagingSource.kt:9` KDoc confirms transient)
- [x] Bearer token applied via Ktor auth plugin (not manually)
- [x] No logging of sensitive data in search files

### 6. Reliability
- [x] Already-loaded pages remain visible on append error (Paging 3 behavior; `SearchResultsList` does not blank on append `LoadState.Error`)
- [x] Error on refresh shows `SearchErrorState` with Retry, not blank screen
- [x] `flatMapLatest` ensures only one in-flight request per query
- [x] Cache-first: search is intentionally transient — no offline caching required per spec (SEC-004 / DUR-001)

### 7. Performance
- [x] `LazyColumn` with `items.itemKey { it.id }` for stable keys — `SearchScreen.kt:249`
- [x] No blocking main thread
- [x] `FoldioSkeletonRow` with `foldioShimmer` used as placeholder (no layout shift)
- [x] `cachedIn` prevents redundant fetches on rotation

### 8. Platform Code (expect/actual)
- N/A — no new `expect`/`actual` declarations in W6

### 9. Compose Best Practices
- [x] `FoldioScopeChips` is stateless — no internal `mutableStateOf` or `remember`
- [x] `FoldioSearchListItem` is stateless
- [x] `FoldioInlineCard` has one `remember { MutableInteractionSource() }` — this is purely visual state, consistent with the `foldioShimmer` convention; acceptable
- [x] UDF: state flows down, actions flow up throughout
- [x] No side effects in composable body — all suspend calls via `produceState`
- [x] `produceState` keys on `item.id` and `resolveParentPath` — restarts correctly when either changes
- [ ] NOTE: `resolveParentPath` nullable API risks silent degradation (WARN-002)

### 10. Scaffold / Inset Architecture (ADR-003)
- [x] `SearchScreen` uses `FoldioScaffold` — `SearchScreen.kt:91`
- [x] No nested Scaffolds
- [x] No `windowInsets = WindowInsets(0)` anti-pattern on TopAppBar
- [x] `SearchScreen` does not accept a `bottomBar` parameter

### 11. Navigation Typed Routes
- [x] `SearchRoute` is `@Serializable` — `Routes.kt:107`
- [x] Route extracted at `composable<SearchRoute>` layer via `backStackEntry.toRoute<SearchRoute>()` — `HomeNavGraph.kt:311`
- [x] ViewModel receives `currentFolderId` as primitive via `parametersOf` — `HomeNavGraph.kt:317`
- [x] `SearchViewModel` has no `import` of `SearchRoute` or any navigation class
- [x] No `savedStateHandle.get<String>("key") ?: ""` fallback pattern
- [x] `popUpTo<FileBrowserRoute>(inclusive = true)` wired on result navigation — `HomeNavGraph.kt:331`
