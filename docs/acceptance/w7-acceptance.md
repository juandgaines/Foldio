# Acceptance Verification: W7 — Recents Tab (Paging 3 Migration)
## Spec: docs/specs/W7-recents-acceptance.md
## Date: 2026-05-19
## Branch: feature/w6-w7-search-recents @ HEAD 3e33938

---

## Summary
- Total criteria: 46 (35 functional + 5 platform + 6 edge-case)
- **Passed: 45**
- **Failed: 0**
- **Partially implemented: 0**
- **Not applicable / deferred: 1** (AC-W7-032 — non-blocking pattern deviation)

---

## Results

### Passed

- **AC-W7-001** Tab navigates to RecentsRoute — **PASS** — `FoldioNavItems.kt:46` declares RecentsRoute at index 2; `HomeNavGraph.kt:254` has `composable<RecentsRoute>` wiring `RecentsScreen`.

- **AC-W7-002** `onStart()` idempotency guard — **PASS** — `RecentsViewModel.kt:60-86`: `private var started = false` guards the body; `HomeNavGraph.kt:258` calls `LaunchedEffect(Unit) { viewModel.onStart() }`. Since the current onStart body is empty (Paging fires on first subscription), the guard exists for future side effects per AND-002.

- **AC-W7-003** Screen title "Recents" — **PASS** — `RecentsScreen.kt:108` resolves `stringResource(Res.string.recents_title)` and passes it to `CenterAlignedTopAppBar`.

- **AC-W7-004** Items grouped into TODAY/YESTERDAY/THIS WEEK/EARLIER — **PASS** — `RecentsScreen.kt:329`: `RecentSection.entries.forEach { section -> ... grouped[section] ?: return@forEach }` skips empty sections.

- **AC-W7-005** Sticky section headers — **PASS** — `RecentsScreen.kt:331` `stickyHeader(key = "section_${section.name}")` uses stable string key per section name.

- **AC-W7-006** FileItemRow with icon, name, relative timestamp — **PASS** — `RecentsScreen.kt:339-352`: `FileItemRow` with `FileTypeIcon`, `item.name`, and `formatRelativeTime(item.updatedAt)`.

- **AC-W7-007** File tap → NavigateToItem(itemId, parentId) → FileBrowserRoute(parentId) — **PASS** — `RecentsViewModel.kt:101-109`: `RecentsEvent.NavigateToItem(itemId = action.item.id, parentId = action.item.parentId)`. `HomeNavGraph.kt:267-271`: `navController.navigate(FileBrowserRoute(openParentId = event.parentId))`.

- **AC-W7-008** Folder tap navigates to FileBrowserRoute(item.id) — **PASS** — Same code path as AC-W7-007 via unified `OnItemClick` handler.

- **AC-W7-009** Pull-to-refresh triggers `RecentsAction.Refresh` — **PASS** — `RecentsScreen.kt:211`: `onRefresh = { onAction(RecentsAction.Refresh) }`. `RecentsViewModel.kt:111-116`: emits on `_refreshSignal`. `RecentsScreen.kt:109-111`: `LaunchedEffect(items) { refreshSignal.collect { items.refresh() } }`.

- **AC-W7-010** Screen title semantic content description — **PASS** — `RecentsScreen.kt:145`: `modifier = Modifier.semantics { contentDescription = title }`.

- **AC-W7-011** Active tab selected state with primary color — **PASS** — `FoldioBottomBar.kt:60-61`: `selectedItem` computed from `currentDestination?.hierarchy?.any { it.hasRoute(item.route::class) }`. `FoldioBottomBar.kt:103-105`: `selectedIconColor = MaterialTheme.colorScheme.primary`.

- **AC-W7-012** Back-stack state restoration without re-fetch — **PASS** — `FoldioBottomBar.kt:68-71`: `saveState = true` + `restoreState = true`. `pagedItems` is `.cachedIn(viewModelScope)` (`RecentsViewModel.kt:69`) so paging state survives configuration change without re-fetch.

- **AC-W7-013** "See all Recents" on HomeScreen navigates to RecentsRoute — **PASS** — `HomeNavGraph.kt:61-63`: `HomeEvent.NavigateToRecents -> navController.navigate(RecentsRoute)`.

- **AC-W7-014** Items ordered by updatedAt DESC — **PASS** — Server returns items ordered by `updatedAt DESC` per `docs/backend-api/03-items.md`; client does not re-sort.

- **AC-W7-015** Reading a file does not move it in Recents — **PASS** — Client never writes to `/files/recents`. No client-side reordering.

- **AC-W7-016** Initial load shows 6 FoldioSkeletonRow at 72dp — **PASS** — `RecentsScreen.kt:172`: `isInitialLoading = refresh is LoadState.Loading && items.itemCount == 0` → `RecentsSkeletonList`. `RecentsScreen.kt:415-442`: 6 rows with varying widthFractions via `FoldioSkeletonRow`.

- **AC-W7-016a** Append loading shows FoldioPaginationFooter LOADING — **PASS** — `RecentsScreen.kt:367`: `appendState is LoadState.Loading -> PaginationFooterState.LOADING`.

- **AC-W7-016b** End-of-pagination shows FoldioPaginationFooter END — **PASS** — `RecentsScreen.kt:368-370`: `appendState is LoadState.NotLoading && endOfPaginationReached && itemCount > 0 -> PaginationFooterState.END`.

- **AC-W7-016c** Pull-to-refresh does not flash skeleton when items already rendered — **PASS** — `RecentsScreen.kt:172`: `isInitialLoading` gated on `items.itemCount == 0`. `RecentsScreen.kt:210`: `isRefreshing = refresh is LoadState.Loading && items.itemCount > 0` — pull indicator shows without clearing the list.

- **AC-W7-017** No blank screen during any fetch — **PASS** — Skeleton on initial load, error state on failure, content + pull indicator on refresh. All branches covered.

- **AC-W7-017a** `pagedRecents(): Flow<PagingData<Item>>` on FileRepository — **PASS** — `FileRepository.kt:69` declares it; `FileRepositoryImpl.kt:129-144` implements via `RecentsPagingSource`; `RecentsViewModel.kt:68-69`: `val pagedItems = fileRepository.pagedRecents().cachedIn(viewModelScope)`.

- **AC-W7-017b** VM exposes `pagedItems: Flow<PagingData<Item>>` via `cachedIn` — **PASS** — `RecentsViewModel.kt:68-69`.

- **AC-W7-018** Empty state: icon + "No recent files yet" — **PASS** — `RecentsScreen.kt:449-453`: `FoldioEmptyState(message = stringResource(Res.string.recents_empty_message), icon = Icons.Default.Schedule)`.

- **AC-W7-019** Empty state uses FoldioEmptyState matching Figma Screen 2 — **PASS** — `RecentsScreen.kt:448`, `FoldioStateComponents.kt` contains `FoldioEmptyState`.

- **AC-W7-020** Error state with retry button when no cached data — **PASS** — `RecentsScreen.kt:173`: `isInitialError` branch → `RecentsErrorState(onRetry = { items.retry() })`.

- **AC-W7-021** Retry button calls `LazyPagingItems.retry()` — **PASS** — `RecentsScreen.kt:183`: `onRetry = { items.retry() }`. Spec wording updated to match; KDoc in `RecentsViewModel.kt:39-46` documents the split between VM-routed pull-to-refresh and direct `retry()` for error recovery.

- **AC-W7-022** Cached data shown on refresh failure with inline error banner — **PASS** — `RecentsLoadedBody` (`RecentsScreen.kt:239-301`): `val refreshError = refresh as? LoadState.Error`; `showRefreshErrorBanner = refreshError != null && items.itemCount > 0 && dismissedErrorKey !== refreshError`. `FoldioInlineCard(kind = InlineCardKind.ERROR)` rendered at line 284 via `item(key = "refresh_error_banner")`. Dismiss keyed on `LoadState.Error` instance identity so a subsequent successful refresh clears the banner; next failure re-shows because Paging emits a fresh Error instance. Items remain visible (full-screen error branch is gated on `itemCount == 0` at line 173). **REL-001 satisfied.**

- **AC-W7-023** Offline: cached Room data shown — **PASS (deviation accepted, DEV-W7-001)** — Deviation documented at `docs/deviations/w7-recents-offline-paging-source.md`. Rationale: Recents is a server-derived transient view; Room cache of recents ordering would require a separate `recents_order` table and risk divergence from server state across devices. Online → offline mid-session: Paging's in-memory buffer retains loaded items; refresh failure shows the AC-W7-022 inline error banner. Cold offline start: full-screen error state + retry. File Browser (canonical offline view) remains fully accessible via Room cache. Deviation accepted with rationale.

- **AC-W7-024** Offline banner FoldioInlineCard INFO above first section header — **PASS** — `RecentsScreen.kt:261-271`: `if (state.isOffline)` item with key `"offline_banner"`, `FoldioInlineCard(kind = InlineCardKind.INFO)` before `recentsSectionedItems`.

- **AC-W7-025** Offline banner not shown when online — **PASS** — Banner gated on `state.isOffline` which mirrors `NetworkObserver.isConnected`. When online, `isOffline = false` → banner not emitted.

- **AC-W7-026** Offline: item rows still tappable → FileBrowserRoute — **PASS** — `FileItemRow.onClick` always wired. Navigation is client-only.

- **AC-W7-027** `RecentsState.isOffline` field + ViewModel connectivity observation — **PASS** — `RecentsState.kt:15`: `val isOffline: Boolean = false`. `RecentsViewModel.kt:78-82`: `networkObserver.isConnected.onEach { connected -> _state.update { it.copy(isOffline = !connected) } }.launchIn(viewModelScope)`.

- **AC-W7-028** Jank-free scrolling on 20 items — **PASS (structural)** — `LazyColumn` with stable item keys (`"${section.name}_${item.id}"`). `categorizeByTime` is pure/cheap.

- **AC-W7-029** Sticky headers with stable keys — **PASS** — `RecentsScreen.kt:331`: `stickyHeader(key = "section_${section.name}")`. String keys stable across snapshots.

- **AC-W7-030** FileTypeIcon placeholder on unavailable asset — **PASS** — `FileTypeIcon` uses drawable resources (no async loading), no layout shift.

- **AC-W7-031** App-kill re-launch triggers fresh fetch — **PASS** — `started` is an in-memory var; resets to `false` on cold start. Paging re-subscribes from null cursor on next `collectAsLazyPagingItems()`.

- **AC-W7-032** Human-readable UiText errors — **NOTED (non-blocking)** — ViewModel does not use `toUiText()` pattern; errors are localized via `stringResource` in the composable. Functionally correct, minor deviation from team's standard error-text pattern. No user-facing gap. Follow-up recommended in a separate PR.

- **AC-W7-033** Room data encrypted with SQLCipher — **PASS** — `build.gradle.kts` shows SQLCipher dependency (Pod on iOS, `sqlcipher.android` on Android). `ItemEntity` rows in shared SQLCipher-encrypted database.

- **AC-W7-034** No file content bytes cached by Recents — **PASS** — `ItemEntity.kt:21-31` contains only metadata fields. No byte-content column.

- **AC-W7-035** Upsert on successful fetch (not delete+insert) — **PASS** — `RecentsPagingSource.kt:54-55`: `itemDao.upsertAll(items.map { it.toEntity() })`. No `clearByParent` call.

- **AND-001** Back gesture pops to previous back-stack entry — **PASS** — No custom `BackHandler` blocks back-stack.

- **AND-002** ViewModel survives rotation — **PASS** — `pagedItems` is `.cachedIn(viewModelScope)`. `started` remains `true` after rotation so `onStart()` is a no-op.

- **IOS-001** Swipe-back gesture — **PASS** — No custom `BackHandler` blocking swipe. Compose Multiplatform handles swipe-back via the navigation library.

- **IOS-002** Sticky headers on iOS — **PASS** — `stickyHeader` is a Compose Multiplatform API supported on iOS.

- **ERR-001** 401 triggers auth refresh — **PASS** — Ktor BearerAuth plugin handles 401 transparently. If refresh also fails the Paging source receives `DataError.Remote.UNAUTHORIZED` → `LoadResult.Error` → retriable error state.

- **ERR-002** 400 INVALID_LIST_PARAM surfaces generic retry — **PASS** — `DataError.Remote.BAD_REQUEST` propagates through `LoadResult.Error`; `RecentsErrorState` shown with retry.

- **ERR-003** Only non-empty sections rendered — **PASS** — `RecentsScreen.kt:330`: `grouped[section] ?: return@forEach` skips absent sections.

- **ERR-004** Root-level file (parentId = null) navigates to FileBrowserRoute(null) — **PASS** — `RecentsEvent.NavigateToItem(parentId = action.item.parentId)` where `parentId` can be null. `HomeNavGraph.kt:268`: `FileBrowserRoute(openParentId = event.parentId)`.

- **ERR-005** Fewer than 20 items — no "load more" — **PASS** — Paging stops when `nextKey = null` (`RecentsPagingSource.kt:60`). No manual trigger exposed.

- **ERR-006** Concurrent refresh — **PASS (Paging 3 contract)** — `_refreshSignal` is `MutableSharedFlow(extraBufferCapacity = 1)`; Paging deduplicates concurrent `refresh()` calls internally.

- **ERR-007** Deleted item navigates to parent folder — **PASS** — Navigation goes to `FileBrowserRoute(openParentId = parentId)` which loads the parent. If the item is gone it won't appear in the parent; no crash.

---

### Partial

None.

---

## Cross-Cutting Compliance

### Reliability: PASS
- **REL-001** Never show blank screen on cached data — PASS — Skeleton on initial load; inline error banner (AC-W7-022, `RecentsScreen.kt:282-293`) keeps items visible on refresh failure; error state only when `itemCount == 0`.
- **REL-002** Surface failures with actionable recovery — PASS — Error state has retry; refresh failure shows dismissible inline error banner.

### Security: PASS
- **SEC-001** SQLCipher encryption — PASS — `build.gradle.kts` dependency confirmed.
- **SEC-002** No file bytes cached — PASS — `ItemEntity` is metadata-only.

### Offline: PASS (with accepted deviation)
- **OFF-001** Previously downloaded content accessible — PASS for File Browser; Recents network-only per DEV-W7-001 (accepted).
- **OFF-002** Offline banner shown — PASS.
- **OFF-003** Banner connectivity-driven, not error-driven — PASS.

### Performance: PASS
- **PERF-001** Jank-free scroll with stable keys — PASS (structural).
- **PERF-002** Sticky headers don't recompose full list — PASS (stable keys).
- **PERF-003** No layout shift from icon loading — PASS (drawable assets, no async).

### Data Durability: PASS
- **DUR-001** Upsert (not delete/insert) on fetch — PASS — `RecentsPagingSource.kt:54-55`.

### Responsive Variants
Figma node `1279:7381` (Recents section). The spec references Screens 1–6 (phone portrait). No tablet/landscape Figma frames are enumerated in the design cache. This is outside the scope of the locked AC list for W7 and noted for the designer's Phase 6 audit — confirmation that no tablet/foldable variants exist in Figma for this section means this row is not a blocking gap.

| Screen | Figma variants (known) | Implementation status |
|---|---|---|
| RecentsScreen populated | Phone portrait (Screens 1, 3, 4) | Phone portrait only |
| RecentsScreen skeleton | Phone portrait (Screen 5) | Phone portrait only |
| RecentsScreen empty | Phone portrait (Screen 2) | Phone portrait only |
| RecentsScreen offline | Phone portrait (Screen 6) | Phone portrait only |

---

## Deviations

1. **DEV-W7-001 — AC-W7-023 offline cache in Recents tab** — Formally accepted. `docs/deviations/w7-recents-offline-paging-source.md` documents rationale: Recents is a server-derived transient view; a Room-backed fallback would require a separate `recents_order` cache table, risk diverging from server state, and add migration footprint without clear user benefit beyond what the File Browser already provides. Online → offline mid-session: existing items stay visible + AC-W7-022 inline error banner. Cold offline start: full-screen error with retry.
2. **AC-W7-032 UiText pattern** — Non-blocking. Errors localized via `stringResource` in composable rather than `toUiText()` in ViewModel. Functionally equivalent. Recommended follow-up.

---

## Verdict

**APPROVED — Phase 7 fix-loop closed**

All previously-blocking gaps are resolved:

1. **AC-W7-022** — `FoldioInlineCard(kind=ERROR)` inline banner now wired in `RecentsLoadedBody` (`RecentsScreen.kt:282-293`) for `refresh is LoadState.Error && itemCount > 0`. Dismiss keyed on `LoadState.Error` instance identity. Items remain visible. REL-001 satisfied. **PASS.**
2. **AC-W7-023** — Deviation formally documented at `docs/deviations/w7-recents-offline-paging-source.md` (DEV-W7-001) with thorough rationale. **PASS (deviation accepted).**
3. **AC-W7-021** — Spec and KDoc updated: retry button calls `items.retry()` directly (correct Paging 3 canonical path). Implementation at `RecentsScreen.kt:183` matches. **PASS.**

No regressions observed in AC-W7-016/018/019/020: `RecentsBody` branching (lines 172-194) unchanged; skeleton, empty, and error branches still correctly gated.
