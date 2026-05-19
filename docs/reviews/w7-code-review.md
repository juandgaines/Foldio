# Code Review: W7 — Recents Paging 3 Migration

**Branch:** `feature/w6-w7-search-recents`
**HEAD:** `c7c4389`
**Commits audited:** `78be3e4`, `6ac5857`, `01e36f3`, `c7c4389`
**Reviewer:** code-reviewer (Phase 6)

---

## Summary

**PASS WITH ISSUES.** The W7 Paging 3 migration is architecturally sound and follows established codebase patterns. One warning-level deviation (spec AC-W7-021 wording vs. actual `items.retry()` call) mirrors the FileBrowserScreen's pre-existing pattern and is therefore consistent, but the spec doc should be updated. One note on missing offline-state golden. No critical issues.

**Counts:** 0 Critical · 1 Warning · 2 Notes

---

## Issues Found

### Warning (Should Fix)

- **[WARN-001]** `RecentsScreen.kt:168` — `onRetry = { items.retry() }` bypasses `RecentsAction.Refresh` and calls `items.retry()` directly from the screen. AC-W7-021 specifies "dispatches `RecentsAction.Refresh`", and the ViewModel's own KDoc states "VM owns the refresh invariant." The `items.retry()` path is the same pattern as `FileBrowserScreen.kt:1005`, so this is not a new regression, but the Recents VM comment at lines 31–36 explicitly establishes "VM is the single owner of refresh" — the initial-error retry breaks that invariant for the error-state path.

  **Fix:** Route the retry through the action: `onRetry = { onAction(RecentsAction.Refresh) }`. Then in `RecentsViewModel.onAction(Refresh)`, call `_refreshSignal.emit(Unit)`, and in the screen's `LaunchedEffect(items)` collect, call `items.refresh()` (not `items.retry()`). `refresh()` restarts from page 1 even after an error — acceptable for the recents use case and eliminates the split ownership.

  Alternatively, if the team accepts `items.retry()` as the canonical error-recovery call (matching `FileBrowserScreen`), update AC-W7-021 in `docs/specs/W7-recents-acceptance.md` to match the actual implementation.

### Note (Consider)

- **[NOTE-001]** `androidApp/src/screenshotTestDebug/reference/` — No `RecentsPopulated*` reference golden exists. The `build/` directory has rendered previews (`RecentsPopulatedLightPreview` and `RecentsPopulatedDarkPreview`) but these are not checked in as reference images and therefore do not run as regression tests. The commit message for `c7c4389` scopes goldens to "Empty / Skeleton / Error" so this is intentional, matching the known Paging 3 first-frame limitation documented in `FileManagementScreenshots.kt:432–438`. However, the `@PreviewTest` annotation on those two previews (if present) would create failing tests on the next run. **Verify** that `RecentsPopulatedLightPreview` and `RecentsPopulatedDarkPreview` do NOT carry the `@PreviewTest` annotation in `FileManagementScreenshots.kt`. If they do, the screenshot test will fail without a committed reference. (From the file inspection, they appear absent from the screenshot source — only Empty/Skeleton/Error are in the source — so the `build/` outputs may be stale artifacts from a prior render run. Confirm by grepping the file.)

- **[NOTE-002]** `RecentsScreen.kt:275` — `items.peek(idx)` materializes the full paged snapshot into a `List<Item>` on every recomposition to build the sectioned layout. `peek()` does not trigger a page load, which is correct; and the cost is O(itemCount) — acceptable for the bounded 20-item recents list. This is consistent with the established `FileBrowserScreen.kt:606` pattern. No change required; note for future reference if the page size grows significantly.

---

## Checklist Results

### 1. Clean Architecture Boundaries
- [x] Domain layer has no platform imports — `RecentsState`, `RecentsAction`, `RecentsEvent` are pure Kotlin
- [x] `RecentsPagingSource` is `internal` in data layer; domain `FileRepository` interface exposes `Flow<PagingData<Item>>` only
- [x] No DTO leaks to domain — `RecentsPagingSource` calls `it.toDomain()` before passing to `LoadResult.Page`
- [x] `RecentsViewModel` imports only `FileRepository` interface, not `FileRepositoryImpl`
- [x] DI: `singleOf(::FileRepositoryImpl) bind FileRepository::class` — correct interface binding in `FileManagementModule.kt`
- [x] `viewModelOf(::RecentsViewModel)` — constructor injection, no manual wiring needed
- [x] No cross-feature imports

### 2. MVVM Pattern Compliance
- [x] All 5 files present: `RecentsState.kt`, `RecentsAction.kt`, `RecentsEvent.kt`, `RecentsViewModel.kt`, `RecentsScreen.kt`
- [x] ViewModel exposes `StateFlow<RecentsState>` via `_state.asStateFlow()`
- [x] One-time navigation events use `Channel` + `receiveAsFlow()` (`eventChannel` / `events`)
- [x] `RecentsAction` is a sealed interface with `data class OnItemClick` and `data object Refresh`
- [x] `RecentsScreen` is stateless — receives `RecentsState`, `Flow<PagingData<Item>>`, `Flow<Unit>`, `(RecentsAction) -> Unit`
- [x] `pagedItems` exposed as `Flow<PagingData<Item>>` with `.cachedIn(viewModelScope)` (AC-W7-017b, AND-002)

### 3. Error Handling
- [x] Uses project's `Result<D, E>` (not `kotlin.Result`) — `FilesApiService.getRecentsPaged` returns `Result<PaginatedItemsDto, DataError.Remote>`
- [x] `RecentsPagingSource` maps `Result.Failure` → `LoadResult.Error(DataErrorException(error))` — correct Paging 3 boundary
- [x] All `Result` branches handled in `RecentsPagingSource.load()`
- [x] No raw exception messages surfaced to UI — error state uses string resources (`recents_error_message`, `recents_error_subtitle`)
- [WARN] `onRetry = { items.retry() }` bypasses `RecentsAction.Refresh` — see WARN-001

### 4. Concurrency & Coroutines
- [x] No hardcoded `Dispatchers.*` — Ktor and Room KMP are main-safe; no `withContext(io)` needed (established in project pattern)
- [x] No `runBlocking` in production code
- [x] `viewModelScope` used for ViewModel coroutines
- [x] `MutableSharedFlow(extraBufferCapacity = 1)` for `refreshSignal` — matches `FileBrowserViewModel` pattern; `extraBufferCapacity = 1` prevents signal loss if screen hasn't subscribed yet
- [x] `networkObserver.isConnected.onEach { }.launchIn(viewModelScope)` — correctly structured
- [x] No `GlobalScope` or unstructured concurrency

### 5. Security
- [x] No credentials or API keys in source
- [x] Room cache warmed via `itemDao.upsertAll()` — Room is backed by SQLCipher per existing `DatabaseFactory` setup (not changed in W7)
- [x] No sensitive data logged
- [x] No file content cached — only `ItemEntity` metadata fields per AC-W7-034

### 6. Reliability
- [x] `RecentsPagingSource`: network failure → `LoadResult.Error` — Paging surfaces the error via `LoadState.Error`; screen renders `RecentsErrorState` with retry
- [x] `RecentsBody` correctly gates skeleton on `itemCount == 0` so populated items stay visible during pull-to-refresh (AC-W7-016c / AC-W7-022)
- [x] `isInitialError` correctly checks `itemCount == 0` — if items exist, full-screen error does not overwrite them
- [x] No blank screen during any load state — skeleton covers initial load, pull-to-refresh indicator covers subsequent refreshes
- [x] `FoldioPullToRefresh.isRefreshing` is gated on `itemCount > 0` — cannot flash skeleton when items are rendered

### 7. Performance
- [x] `LazyColumn` with stable `key` for all items: `"${section.name}_${item.id}"` for rows, `"section_${section.name}"` for headers
- [x] `stickyHeader(key = "section_${section.name}")` — stable keys per AC-W7-029
- [x] `FoldioSkeletonRow` uses fixed 72dp height — no layout shift during load
- [x] No blocking main-thread operations
- [x] `items.peek()` is O(itemCount) — bounded by the 20-item recents page size

### 8. Platform Code (expect/actual)
- [x] No new `expect/actual` declarations in W7 — existing infrastructure reused

### 9. Compose Best Practices
- [x] State hoisting: `RecentsScreen` receives all state as parameters
- [x] No `remember { mutableStateOf(...) }` in DS components touched by W7
- [x] UDF maintained: state flows down via `RecentsState`, actions flow up via `onAction`
- [x] `LaunchedEffect(items)` key matches `FileBrowserScreen.kt:195` — established pattern; `items` reference is stable across recompositions (Paging returns the same `LazyPagingItems` object)
- [x] No side effects in composition body — all `items.refresh()` calls inside `LaunchedEffect`
- [x] `offline_banner` item key is stable (`"offline_banner"`) — no recomposition side effects from conditional `if (state.isOffline)`
- [x] `RecentsLoadedBody` is a public composable for golden testing — correct exposure pattern

### 10. Scaffold / Inset Architecture (ADR-003)
- [x] `RecentsScreen` uses `FoldioScaffold` — no raw `Scaffold`
- [x] No `windowInsets = WindowInsets(0)` anti-pattern
- [x] Screen does not accept `bottomBar` parameter

### 11. Navigation Typed Routes
- [x] `RecentsRoute` is `@Serializable data object` in `Routes.kt:79`
- [x] `composable<RecentsRoute>` in `HomeNavGraph.kt:254`
- [x] `RecentsViewModel` has no navigation route imports — clean layer boundary
- [x] No `savedStateHandle.get<String>("key") ?: ""` fallback (route has no parameters)
- [x] `ObserveAsEvents(viewModel.events)` used for navigation events in `HomeNavGraph.kt:260`

### Test Coverage
- [x] `RecentsPagingSourceTest` covers: initial page (no cursor), append page (cursor forwarded), terminal page (`nextKey=null`), empty response (no error), network failure (`LoadResult.Error(DataErrorException)`), Room upsert side effect, `getRefreshKey=null`
- [x] `RecentsViewModelTest` covers: `onStart()` idempotence, `pagedItems` delegation, `OnItemClick` navigation event, root-level item (null parentId), `Refresh` action → `refreshSignal`, `isOffline` transitions (online → offline → online)
- [x] Test fakes (`RecordingItemDao`, `RecordingFileRepository`, `FakeNetworkObserver`) are correctly scoped and do not break other test suites
- [x] `SearchViewModelTest` fake override touch — one-line compile-dep addition, correctly scoped per known-not-bug

### Branch Isolation
- [x] W7 commits (`78be3e4`, `6ac5857`, `01e36f3`, `c7c4389`) touch only Recents, `FileRepositoryImpl`, `FileRepository`, `FilesApiService`, `FileManagementModule`, and screenshot tests — no W6-owned files modified

---

## Verdict: PASS WITH ISSUES

One warning (WARN-001: `items.retry()` bypass of `RecentsAction.Refresh` in the error-state retry path) and two notes. The warning is consistent with `FileBrowserScreen`'s existing pattern and does not introduce a new regression, but it contradicts the ViewModel's own documented invariant and the AC-W7-021 spec text. Resolution options: (a) route through `onAction(Refresh)` to restore invariant, or (b) update the spec and ViewModel KDoc to acknowledge the split. Either path is acceptable before merge; the team lead should decide which is preferred.
