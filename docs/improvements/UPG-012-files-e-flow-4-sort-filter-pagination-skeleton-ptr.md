# UPG-012 — Files E-flow-4: Sort/Filter · Pagination · Skeleton · Pull-to-Refresh
## Track: Upgrade (DS-atom wiring into FileBrowserScreen)
## Date: 2026-05-15

---

## Pre-work findings (current wiring state)

Read `FileBrowserScreen.kt` in full before writing this delta. The results
are summarised below so Phase 3 dev does not need to rediscover them.

| Feature | DS atom | Current wiring | Delta needed? |
|---|---|---|---|
| Sort/filter sheet | `FoldioSortFilterSheet` (PR #79) | **WIRED** — `SortFilterSheet()` private composable at line 588 uses `FoldioSortFilterSheet`, `FoldioSortChipsRow`, `FoldioSortDirectionToggle`, `FoldioRadioRow` | None — already canonical |
| Sort applied summary chips | `FoldioSortFilterSummary` (PR #79) | **WIRED** — line 322–329, below breadcrumb, passes `sortLabel` + `kindLabel`, gated `enabled = !state.isOffline` | None — already canonical |
| Pull-to-refresh | `FoldioPullToRefresh` (PR #80) | **NOT WIRED** — `FileBrowserContent` at line 918 calls raw `PullToRefreshBox` (M3 import, not the DS wrapper). No branded indicator, no "Refreshing…" caption pill. | YES — migrate to `FoldioPullToRefresh` |
| Pagination footer (list) | `FoldioPaginationFooter` (PR #80) | **NOT WIRED** — `appendLoadStateItem()` at line 1507 only emits `AppendSpinner()` (a bare `CircularProgressIndicator` in a Box) for `LoadState.Loading`. IDLE and END states have no footer. | YES — replace `appendLoadStateItem` + `AppendSpinner` with `FoldioPaginationFooter` |
| Pagination footer (grid) | `FoldioPaginationFooter` (PR #80) | **NOT WIRED** — `FileGridContent` at line 1501 appends `item { AppendSpinner() }` for Loading only. IDLE + END have no footer. | YES — same migration as list |
| Skeleton · List | `FoldioSkeletonRow` (PR #80) | **NOT WIRED** — `isInitialLoading` branch at line 888 renders `FoldioLoadingIndicator()` (full-screen spinner). No skeleton rows. | YES — replace with N × `FoldioSkeletonRow` |
| Skeleton · Grid | `FoldioSkeletonGridCard` (PR #80) | **NOT WIRED** — same branch; viewMode not branched for skeleton. | YES — branch on `state.viewMode` to show `FoldioSkeletonGridCard` in grid |

**ViewModel action surface** — sufficient. `SetSortFilterSheetOpen`, `SetSort`, `SetKindFilter`,
`Refresh` are all present in `FileBrowserViewModel`. `_refreshSignal` drives `items.refresh()`
via `LaunchedEffect`. No new domain, data, or action additions required.

---

## 1. Additive Acceptance Criteria

### Pull-to-Refresh (States 17, 20)

- [ ] **UPG-012-001** `FileBrowserContent` passes `isRefreshing` and `onRefresh` to `FoldioPullToRefresh`, not to raw `PullToRefreshBox`. The raw M3 import (`androidx.compose.material3.pulltorefresh.PullToRefreshBox`) is removed from `FileBrowserScreen.kt`. — design-cache `files-browsing.md` states 17, 20

- [ ] **UPG-012-002** `isRefreshing` is `true` when `items.loadState.refresh is LoadState.Loading && items.itemCount > 0` (non-empty list, mid-refresh). Spinner remains visible until `refresh is LoadState.NotLoading`. — design-cache state 17

- [ ] **UPG-012-003** While `isRefreshing == true`, `FoldioPullToRefresh` displays the branded "Refreshing…" caption pill (per `FoldioPullToRefresh` implementation — pill appears at `padding(top = 56.dp)` offset). — design-cache state 17 / `FoldioPullToRefresh.kt`

- [ ] **UPG-012-004** While the user is pulling but has not yet released, the Material indicator is visible with `colorScheme.primary` tint (the DS wrapper locks the indicator color to primary). — design-cache state 20

- [ ] **UPG-012-005** `onRefresh` dispatches `FileBrowserAction.Refresh` — the ViewModel owns the refresh signal so `items.refresh()` fires exactly once (no double-refresh regression from PR #13). — `FileBrowserViewModel.kt` refresh()

- [ ] **UPG-012-006** `FoldioPullToRefresh` wraps both `FileListContent` AND `FileGridContent` (same `FoldioPullToRefresh` parent wraps the `when (state.viewMode)` branch). Pull-to-refresh works in both view modes. — design-cache states 17, 20

- [ ] **UPG-012-007** Component-level golden: `FoldioPullToRefreshCaption` (exported as `FoldioPullToRefreshRefreshingPreviewSurface`) captures the caption pill in a `@PreviewTest` golden. Full-wrapper golden deferred (`liveAdb: deferred`) per `feedback_paging3_screenshot_limitation` — `PullToRefreshBox` does not paint in layoutlib. — `FoldioPullToRefresh.kt` lines 156–169

### Pagination Footer — List view (States 16, 18, 19)

- [ ] **UPG-012-008** `appendLoadStateItem()` (or its replacement) uses `FoldioPaginationFooter` for all three footer states. The private `AppendSpinner()` composable is removed. — design-cache states 16, 18, 19

- [ ] **UPG-012-009** When `loadState.append is LoadState.Loading`, the footer renders `PaginationFooterState.LOADING` — leading spinner + "Loading more…" copy, with `liveRegion = Polite` accessibility. — design-cache state 16 / `FoldioPaginationFooter.kt`

- [ ] **UPG-012-010** When `loadState.append is LoadState.NotLoading && !endOfPaginationReached`, the footer renders `PaginationFooterState.IDLE` — a "Load more" ghost button. The IDLE state is hidden (zero-height) when the list has zero items (empty-folder branch handles that case before this footer code is reached). — design-cache state 18

- [ ] **UPG-012-011** When `loadState.append is LoadState.NotLoading && endOfPaginationReached` (all pages loaded), the footer renders `PaginationFooterState.END` — "End of list · N items" copy, where N = `items.itemCount`. — design-cache state 19

- [ ] **UPG-012-012** The IDLE footer's "Load more" button, when tapped, triggers `items.retry()` or equivalent to request the next page. — `FoldioPaginationFooter` `onLoadMore` parameter

- [ ] **UPG-012-013** Pagination footer END state passes `totalItemCount = items.itemCount` so the "End of list · N items" string renders with the live count. — `FoldioPaginationFooter.kt` lines 93–116

### Pagination Footer — Grid view (States 16, 18, 19)

- [ ] **UPG-012-014** `FileGridContent` replaces its inline `if (items.loadState.append is LoadState.Loading) { item { AppendSpinner() } }` block with an equivalent `FoldioPaginationFooter` item spanning the full grid width (via `span = { GridItemSpan(maxCurrentLineSpan) }`). — design-cache states 16, 18, 19

- [ ] **UPG-012-015** The grid pagination footer renders all three states (LOADING, IDLE, END) at the bottom of the `LazyVerticalGrid`, spanning both columns. — design-cache state 16 / `FoldioPaginationFooter` `fullspan` requirement

- [ ] **UPG-012-016** Component golden for each pagination footer state: `FoldioPaginationFooter` has three `@PreviewTest` goldens (LOADING, IDLE, END) captured as isolated component previews. Full-screen paging golden deferred per `feedback_paging3_screenshot_limitation`. — `FoldioPaginationFooter.kt`

### Skeleton Placeholders — List (State 25)

- [ ] **UPG-012-017** When `isInitialLoading == true` AND `state.viewMode == ViewMode.LIST`, the screen renders a `LazyColumn` of 6 `FoldioSkeletonRow` items (default skeleton count) instead of `FoldioLoadingIndicator()`. — design-cache state 25

- [ ] **UPG-012-018** Skeleton count is configurable via a named constant `SKELETON_ITEM_COUNT = 6` (default chosen to fill a typical phone viewport per Figma state 25). — design-cache state 25 / implementation default

- [ ] **UPG-012-019** Each `FoldioSkeletonRow` in the block uses a varied `titleWidthFraction` to produce a natural-looking placeholder list (e.g. cycle through `[0.60, 0.85, 0.45, 0.65, 0.75, 0.50]`). All 6 rows share the same `subtitleWidthFraction = 0.35f` default. — design-cache state 25 / `FoldioSkeletonRow` width params

- [ ] **UPG-012-020** `FoldioLoadingIndicator()` is no longer rendered for the `isInitialLoading` branch in either list or grid mode. The full-screen spinner is replaced by the skeletons. — `FileBrowserScreen.kt` line 888

- [ ] **UPG-012-021** Skeleton items carry the correct accessibility annotation (`contentDescription = "Loading"`, `liveRegion = Polite`) inherited from `FoldioSkeletonRow`. TalkBack announces the loading state once, not per-row. — `FoldioSkeleton.kt` semantics block

- [ ] **UPG-012-022** Component golden: a `@PreviewTest` preview showing 4 `FoldioSkeletonRow` items in a `Column` (avoids full-screen paging; component-level per `feedback_paging3_screenshot_limitation`) is recorded as a golden. — `FoldioSkeleton.kt`

### Skeleton Placeholders — Grid (State 26)

- [ ] **UPG-012-023** When `isInitialLoading == true` AND `state.viewMode == ViewMode.GRID`, the screen renders a `LazyVerticalGrid` (2 columns) of 6 `FoldioSkeletonGridCard` items instead of `FoldioLoadingIndicator()`. — design-cache state 26

- [ ] **UPG-012-024** Grid skeleton columns and spacing match `FileGridContent` (2 columns, `horizontalArrangement = spacedBy(12.dp)`, `padding(horizontal = 16.dp)`) so the skeleton-to-real-data transition has zero layout shift. — design-cache state 26 / `FileGridContent` layout

- [ ] **UPG-012-025** Component golden: a `@PreviewTest` preview showing a 2-column grid of 4 `FoldioSkeletonGridCard` items is recorded as a golden. — `FoldioSkeleton.kt`

### Sort Applied Summary Chips — Verification Only (State 24, L2)

- [ ] **UPG-012-026** `FoldioSortFilterSummary` is rendered below breadcrumb for BOTH list and grid views. The `sortLabel` chip reflects the current `state.sortBy` + `state.sortOrder` (formatted as "Name ↑" or "Date ↓"). The `kindLabel` chip reflects the current `state.kindFilter` (formatted as "All types", "Images", etc.). — `FileBrowserScreen.kt` lines 322–329 (already wired — verify only)

- [ ] **UPG-012-027** Tapping either chip dispatches `FileBrowserAction.SetSortFilterSheetOpen(true)`, opening the canonical `FoldioSortFilterSheet`. Both chips route to the same sheet open action. — `FileBrowserScreen.kt` line 325–326 (already wired — verify only)

- [ ] **UPG-012-028** While offline (`state.isOffline == true`), both summary chips are disabled (`enabled = false`) — no alpha tap feedback, no sheet open. — `FileBrowserScreen.kt` line 328 (already wired — verify only)

- [ ] **UPG-012-029** Component golden: `FoldioSortFilterSummary` with `State=Applied` (non-default sort + non-null kind label) recorded as a `@PreviewTest` golden. — `FoldioSortFilterSummary.kt`

### Sort & Filter Sheet Wiring — Verification Only (State 15, L1)

- [ ] **UPG-012-030** The draft sort/filter state is initialised from live VM state each time the sheet opens (new composition each open — `SortFilterSheet` is placed inside `if (state.showSortFilterSheet) { ... }`). — `FileBrowserScreen.kt` line 427 (already wired — verify only)

- [ ] **UPG-012-031** Tapping "Apply" dispatches `SetSort(draftSortBy, draftSortOrder)` and/or `SetKindFilter(draftKindFilter)` only when the draft differs from the committed state, then dispatches `SetSortFilterSheetOpen(false)`. — `FileBrowserScreen.kt` lines 618–629 (already wired — verify only)

- [ ] **UPG-012-032** Tapping "Reset" resets draft to `SortBy.NAME`, `SortOrder.ASC`, `null` kind without dispatching VM actions. Dismissing the sheet (swipe down / back) discards the draft without applying. — `FileBrowserScreen.kt` lines 631–635 (already wired — verify only)

- [ ] **UPG-012-033** Changing sort/filter triggers `flatMapLatest` in `pagedItems` — the Paging stream is rebuilt, the RemoteMediator re-fetches from the server with the new `sort` / `order` / `kind` query params, and the list reloads. — `FileBrowserViewModel.kt` lines 101–118 (already wired — verify only)

- [ ] **UPG-012-034** Sorting while in selection mode: applying a new sort does NOT clear selection mode (`isSelectionMode` and `selectedIds` are untouched by `SetSort` / `SetKindFilter`). — `FileBrowserViewModel.kt` `SetSort` + `SetKindFilter` handlers (no selection side effect — verify)

- [ ] **UPG-012-035** Component golden: `FoldioSortFilterSheet` with sort section + direction toggle + chip row — `@PreviewTest` golden. — `FoldioSortFilterSheet.kt` (already on main via PR #79 — verify golden exists)

### Landscape (L1, L2) — Coverage assertions

- [ ] **UPG-012-036** On phone landscape (portrait width < 600dp), `FoldioSortFilterSummary` renders on the same layout row below the breadcrumb, without being clipped. Sort chips scroll horizontally if they exceed the narrowed landscape width. — design-cache L2

- [ ] **UPG-012-037** On phone landscape, the sort/filter bottom sheet opens over the full landscape width (Material `ModalBottomSheet` handles this automatically; assert sheet is not clipped at landscape edges). — design-cache L1

---

## 2. Regression Risk List

| Risk ID | Existing AC(s) | Regression scenario | Mitigation |
|---|---|---|---|
| RR-012-001 | AC-002-098 (jank-free scroll on 100+ items, `002-file-folder-management-spec.md`) | `FoldioPullToRefresh` wrapping `LazyColumn`/`LazyVerticalGrid` could introduce a second nested scroll context. Material's `PullToRefreshBox` already wraps the lazy lists correctly; verify the DS wrapper does not add an intermediate `verticalScroll()` Modifier. | Inspect `FoldioPullToRefresh.kt` — it delegates to `PullToRefreshBox` directly with no extra scroll wrapper. Confirmed safe. |
| RR-012-002 | AC-002-088..090 (sort/filter dispatched + paging rebuilt on param change) | Sort/filter sheet wiring is already done. Risk: `rememberSaveable`-based draft state could persist stale values across app-process-death restores if `SortBySaver` / `SortOrderSaver` / `KindFilterSaver` are not correctly defined. | Verify all three `Saver` implementations exist in `FileBrowserScreen.kt` and correctly round-trip their types. |
| RR-012-003 | UPG-010-005 (selection cleared on navigate up) / UPG-010-010 (selection preserved across sort/filter) | Skeleton swap: replacing `FoldioLoadingIndicator()` with skeleton rows means first-page `LoadState.Loading` no longer shows the raw spinner. Confirm that `isInitialLoading` is false when items are already cached in Room (RemoteMediator REFRESH does not erase the Room cache before new data arrives — Paging 3 guarantees). | No regression: Paging 3 with Room keeps the Room cache live during REFRESH. `isInitialLoading` uses `itemCount == 0` guard so a non-empty cache never shows skeletons. |
| RR-012-004 | UPG-010-005/010 — selection preserved across refresh | PTR via `FoldioPullToRefresh` dispatches `FileBrowserAction.Refresh` which emits `_refreshSignal` → `items.refresh()`. `Refresh` action in the VM does NOT touch `isSelectionMode` or `selectedIds`. Selection must survive PTR. | Verified: `FileBrowserViewModel.refresh()` only calls `_refreshSignal.emit(Unit)` + `loadStorageUsage()`. No selection state touched. Safe. |
| RR-012-005 | UPG-011-015/016/017 — content pane independence in two-pane (sort/filter scopes to content only; rail unaffected) | `FoldioPullToRefresh` wraps `FileBrowserContent` which is the content pane only. The rail (`observeRailFolders`) is a Room Flow, never pulled by PTR. Sort/filter chip row is placed above `FileBrowserContent`, outside the rail. | No regression: rail is a Room observer, not a paging source. PTR triggers `RemoteMediator.load(REFRESH)` for the content pane only; rail updates independently via Room. |
| RR-012-006 | AC-002-090 (refresh fail on non-empty list → snackbar, not blank screen) | Migrating to `FoldioPullToRefresh` must preserve the `LaunchedEffect(refreshState, items.itemCount)` block that surfaces a snackbar on `LoadState.Error && itemCount > 0`. This `LaunchedEffect` is in `FileBrowserScreen` above `FileBrowserContent`, independent of the PTR wrapper, and is not affected by the migration. | Verify the `LaunchedEffect` at line 194 remains unchanged. |
| RR-012-007 | Existing sort/filter stub migration risk — none found | Inspection confirmed the sort/filter sheet was already migrated to the canonical DS atoms in the R3 retrofit. No pre-canonical stub exists. | No migration needed. The only open work is in PTR, pagination footer, and skeleton. |
| RR-012-008 | PR #13 no-double-refresh invariant | `FoldioPullToRefresh.onRefresh` lambda must dispatch `FileBrowserAction.Refresh` (not call `items.refresh()` directly) to prevent double-refresh. The DS wrapper passes `onRefresh` straight through to `PullToRefreshBox`; the caller owns the lambda content. | AC UPG-012-005 mandates dispatch-only. Reviewer must confirm the lambda body is `{ onAction(FileBrowserAction.Refresh) }` and not `{ items.refresh() }`. |

---

## 3. Agent Scope Declaration (Phase 3)

| Agent | Work | Files |
|---|---|---|
| `presentation-dev` | ALL implementation work for this PR | `FileBrowserScreen.kt` — migrate PTR, pagination footers (list + grid), skeleton blocks; add `SKELETON_ITEM_COUNT` constant; remove `AppendSpinner` + raw `PullToRefreshBox` import. Add `@PreviewTest` goldens for PTR caption, pagination footer (3 states), skeleton row block, skeleton grid block, sort-filter summary applied state. |
| `shared-dev` | IDLE — no domain or data work. Sort/filter/paging contracts shipped in Wave 2 + R3. | — |
| `android-dev` | IDLE — no `expect`/`actual` work. All DS atoms are commonMain. | — |
| `ios-dev` | IDLE — same. | — |

---

## 4. API Check

No new backend endpoints are required for this PR.

- **Sort/filter** is client-side query params (`sort`, `order`, `kind`) over the existing Paging 3 `RemoteMediator`. The `pagedItems` flow in `FileBrowserViewModel` already passes these to `fileRepository.pagedItems(...)`.
- **Pagination** is driven by the existing `RemoteMediator` cursor mechanism. `FoldioPaginationFooter` surfaces the load state of the paging stream; it does not trigger new API calls directly.
- **Pull-to-refresh** calls `LazyPagingItems.refresh()` (via the VM's `_refreshSignal`) which reruns `RemoteMediator.load(REFRESH)` against the existing `GET /api/v1/files` endpoint. No new endpoint.
- **Skeleton** is pure UI — no API touch.

---

## 5. Deviation Cross-Reference

`docs/deviations/DEV-E1-001-batch-action-bar-vs-item-actions-sheet.md` — unchanged.
This deviation records the `BatchActionBar` substitution for the `FoldioItemActionsSheet`
multi-select variant. UPG-012 touches neither `BatchActionBar` nor multi-select sheet surface.
DEV-E1-001 remains open, resolving in E-flow-2.

No new deviations are expected from UPG-012. The three migrations (PTR, pagination footer, skeleton)
are full canonical wiring — no spec deviation.

---

## 6. GAP-NNN List

| GAP ID | Description | Impact | Proposed resolution |
|---|---|---|---|
| GAP-012-001 | **Does the sort sheet open on every chip tap, or only when applicable?** Figma has no "sheet disabled" state — the chip is always present. The current code gates `SetSortFilterSheetOpen(action.open)` on `!state.isOffline` at the VM level (line 256–257 in ViewModel). The chip also disables (`enabled = !state.isOffline`) at the UI level. But there is no gate preventing the sheet from opening when the list is empty (empty folder). Opening the sheet and applying a sort on an empty folder causes a re-fetch that returns empty — functionally correct but potentially confusing UX. | Low — no crash, no data loss. | No block. Accept current behaviour: chips are enabled whenever online, regardless of empty/non-empty state. Flag as UX-only if designer has a preference. |
| GAP-012-002 | **Does pagination footer render in grid view too?** Figma states 16/18/19 show list-view context; the footer itself is a horizontal full-width row that would naturally span both columns of the grid. The design-cache does not explicitly call out a "grid + pagination footer" combined state. | Low — the DS component is layout-agnostic; spanning it via `GridItemSpan(maxCurrentLineSpan)` is the standard Paging 3 footer pattern in `LazyVerticalGrid`. | No block. UPG-012-014/015 mandate the grid footer using `maxCurrentLineSpan`. Designer can flag if a different grid-specific footer treatment is intended. |
| GAP-012-003 | **PTR while in selection mode — should refresh be allowed?** AC-002-088 (sort/filter persists after navigation) and UPG-010-010 (selection preserved across sort/filter/refresh) both say yes — refresh is allowed in selection mode and selection is preserved after refresh. The `Refresh` VM action does not touch `isSelectionMode` or `selectedIds` (verified). `FoldioPullToRefresh` does not block PTR on selection mode. | None — behavior is already correct per AC. | No block. RR-012-004 confirms safety. Selection survives PTR. |
| GAP-012-004 | **Skeleton count — exact number per Figma or arbitrary?** Figma state 25 (node `1166:3747`) shows a specific skeleton list. The exact row count is not enumerated in the design-cache text. Default of 6 was chosen to fill a standard 844px phone screen at 72dp row height (≈11 rows visible; 6 gives a natural partial fill per loading UX conventions). | Low — cosmetic only. | No block. UPG-012-018 documents `SKELETON_ITEM_COUNT = 6` as the default. If the designer specifies a different count from the Figma frame, update the constant — no logic change required. |
| GAP-012-005 | **Where does the sort summary chip-row live in the layout?** The design-cache cross-spec linkage (§ `files-browsing.md`) places it as `sort-filter-summary` in states 1, 2, 24, L2 — visible in the "base" list/grid view above the file items, below the breadcrumb. The current code places `FoldioSortFilterSummary` at line 322–329, between `FoldioBreadcrumb` and `StorageIndicator`, i.e., below breadcrumb and above the file list. This matches the expected layout. | None. | No block. Already correctly placed. Verify only (UPG-012-026). |
| GAP-012-006 | **IDLE pagination footer — visible height on empty page?** The `PaginationFooterState.IDLE` branch renders a "Load more" ghost button at 64dp height. When all items fit in the first page (e.g. a folder with 5 files), `endOfPaginationReached = true` will flip this to END. But between the RemoteMediator returning `endOfPaginationReached = false` and loading completing, the IDLE footer appears briefly even if no more pages exist. This is a Paging 3 timing artefact, not a UPG-012 bug. | Low — cosmetic flash at most. | No block. Document in implementation comment: the IDLE footer is shown when Paging 3 has not yet determined `endOfPaginationReached`. It transitions to END within one paging cycle. |

**No GAP blocks Phase 3.** All six gaps are low-severity or already resolved by the existing wiring.

---

## 7. Golden Plan

Component-level goldens only (no full-screen Paging goldens per `feedback_paging3_screenshot_limitation`):

| Golden target | Preview composable | State |
|---|---|---|
| `FoldioPullToRefreshCaption` | `FoldioPullToRefreshRefreshingPreviewSurface` | Refreshing (static pill, no M3 box) |
| `FoldioPaginationFooter` × 3 | New `@PreviewTest` in `FoldioPaginationFooter.kt` | LOADING / IDLE / END |
| `FoldioSkeletonRow` block | New `@PreviewTest` in `FoldioSkeleton.kt` | 4 rows, varied widths |
| `FoldioSkeletonGridCard` block | New `@PreviewTest` in `FoldioSkeleton.kt` | 4 tiles in 2-col grid |
| `FoldioSortFilterSummary Applied` | New `@PreviewTest` in `FoldioSortFilterSummary.kt` | Non-default sort + active kind filter |

**Goldens already required from PR #79 / #80** should be verified to exist; if missing, add them in this PR.
Full-screen screen goldens (states 15–20, 24–26) remain `composeGolden: null` per the design cache — they will be completed in the full Phase E `liveAdb` pass when all flow-integration PRs land.

---

## 8. Figma State Coverage After UPG-012

| State | Node | Status after UPG-012 |
|---|---|---|
| 15 — Sort & Filter | `1157:2867` | WIRED (already, PR #79 + R3) |
| 16 — Pagination · Loading | `1157:2977` | WIRED (this PR) |
| 17 — Pull-to-refresh · Refreshing | `1164:4859` | WIRED (this PR) |
| 18 — Pagination · Idle | `1160:3112` | WIRED (this PR) |
| 19 — Pagination · End | `1160:3233` | WIRED (this PR) |
| 20 — Pull-to-refresh · Pulling | `1160:3353` | WIRED (this PR — Material gesture handles pulling state) |
| 24 — Sort Applied | `1164:4027` | WIRED (already, PR #79 + R3) |
| 25 — Skeleton · List | `1166:3747` | WIRED (this PR) |
| 26 — Skeleton · Grid | `1166:3841` | WIRED (this PR) |
| L1 — Landscape · Sort/filter | `1196:6461` | WIRED (already — sheet is responsive) |
| L2 — Landscape · Sort applied | `1196:6581` | WIRED (already — summary row is responsive) |
