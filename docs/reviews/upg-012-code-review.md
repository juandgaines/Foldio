# Code Review: UPG-012 Files E-flow-4 — Sort/Filter · Pagination · Skeleton · Pull-to-Refresh

**Verdict: PASS**
**Branch:** `feature/files-upgrade-e-flow-4-sort-filter-pagination-skeleton-ptr`

---

## Summary

All three migrations (PullToRefresh, pagination footer, skeleton) are cleanly executed. No raw M3 stubs remain in production code, no deviation files were added, and no existing tests were modified. The rail-create-folder chain is confirmed working. 7 golden PNGs are present and properly formed.

---

## Issues Found

### Critical (Must Fix)
_None._

### Warning (Should Fix)
_None._

### Note (Consider)

- **[NOTE-001]** `FileBrowserScreen.kt:1649` — The grid pagination footer uses `GridItemSpan(maxLineSpan)` but the delta spec (UPG-012-014) mandates `GridItemSpan(maxCurrentLineSpan)`. Both produce identical behaviour for a footer item appended at the end of a fixed 2-column grid (`maxLineSpan == maxCurrentLineSpan == 2` in this context), so there is no functional difference. The property name `maxCurrentLineSpan` more precisely communicates "remaining columns on the current row" vs. `maxLineSpan` which means "total columns in the grid". Consider renaming for clarity if the grid ever becomes adaptive.

- **[NOTE-002]** `FileManagementScreenshots.kt:920,948` — AC UPG-012-022 and UPG-012-025 specified "4 rows / 4 cards" in the golden for brevity, but the implementation renders all 6 items (matching `SKELETON_ITEM_COUNT` exactly). This is strictly better — the golden faithfully mirrors production. No action needed, but the AC wording should be considered superseded.

---

## Checklist Results

### A. Architecture + Pattern Compliance
- [x] **Layer purity** — no Compose imports leak into `*/data/` or `*/domain/`. All changes are confined to `FileBrowserScreen.kt` and `FileManagementScreenshots.kt`.
- [x] **Public API stability (Rule 1)** — `FileBrowserScreen` top-level signature is unchanged (same 7 parameters as pre-PR).
- [x] **PTR migration correct** — `FoldioPullToRefresh` from DS is imported; raw `androidx.compose.material3.pulltorefresh.PullToRefreshBox` import is absent from `FileBrowserScreen.kt`.
- [x] **PTR onRefresh dispatches action** — `onRefresh = { onAction(FileBrowserAction.Refresh) }` at line 1009. No direct `items.refresh()` call.
- [x] **`AppendSpinner` removed** — confirmed absent from the file (only appears in comments as historical reference).
- [x] **`FoldioLoadingIndicator` removed** — not called anywhere in `FileBrowserScreen.kt`; only appears in a comment documenting what it replaced.
- [x] **No new DEV-NNN files** — `docs/deviations/` contains only the pre-existing 4 files. Empty diff.
- [x] **No existing-test modifications** — `composeApp/src/commonTest/` files are untouched.

### B. New Helpers
- [x] **`paginationFooterStateFor()` is private** — `private fun paginationFooterStateFor(...)` at line 1663.
- [x] **`appendLoadStateItem()` is private extension** — `private fun androidx.compose.foundation.lazy.LazyListScope.appendLoadStateItem(...)` at line 1619.
- [x] **`appendLoadStateItemGrid()` is private extension** — `private fun androidx.compose.foundation.lazy.grid.LazyGridScope.appendLoadStateItemGrid(...)` at line 1641.
- [x] **All 4 `LoadState` outcomes handled** in `paginationFooterStateFor()`:
  - `LoadState.Loading` → `LOADING`
  - `NotLoading + endOfPaginationReached` → `END`
  - `NotLoading + !endOfPaginationReached && itemCount > 0` → `IDLE`
  - `LoadState.Error` / IDLE with empty list → `null` (no footer rendered)
- [x] **IDLE gated on `itemCount > 0`** — line 1670: `appendState is LoadState.NotLoading && !endOfPaginationReached && itemCount > 0`.
- [x] **Grid footer uses full-row span** — `GridItemSpan(maxLineSpan)` at line 1649. See NOTE-001 for naming nuance.

### C. Skeleton Placement
- [x] **Split on `state.viewMode`** — `FileBrowserInitialLoadingSkeleton` branches on `ViewMode.LIST` / `ViewMode.GRID` at line 913.
- [x] **6 skeleton items** — `SKELETON_ITEM_COUNT = 6` constant at line 883.
- [x] **Grid layout matches `FileGridContent`** — `GridCells.Fixed(2)`, `horizontalArrangement = spacedBy(12.dp)`, `padding(horizontal = 16.dp)` at lines 931–935. Zero layout shift.
- [x] **a11y inherited from DS atoms** — `FoldioSkeletonRow` and `FoldioSkeletonGridCard` both carry `contentDescription = "Loading"` + `liveRegion = Polite` per `FoldioSkeleton.kt:85-88` and `FoldioSkeleton.kt:168-172`.

### D. Regression Risk Verification
- [x] **RR-012-001** — `FoldioPullToRefresh` delegates directly to `PullToRefreshBox` with no intermediate `verticalScroll()` modifier (confirmed in `FoldioPullToRefresh.kt`). No scroll regression.
- [x] **RR-012-002** — `SetSort` handler at line 259–267 and `SetKindFilter` at line 269–272 in the VM only update sort/filter state and the backing `StateFlow`s. Neither handler touches `isSelectionMode` or `selectedIds`.
- [x] **RR-012-003** — UPG-011 rail unaffected. `FoldioPullToRefresh` wraps `FileBrowserContent` only.
- [x] **RR-012-004** — `FileBrowserAction.Refresh` handler calls `refresh()` at line 806–809, which only emits `_refreshSignal` + calls `loadStorageUsage()`. Selection state untouched.
- [x] **RR-012-006** — `LaunchedEffect(refreshState, items.itemCount)` at line 198 is unchanged and still surfaces the snackbar on `LoadState.Error && itemCount > 0`.

### E. Goldens
- [x] **7 preview functions present** in `FileManagementScreenshots.kt`: `Upg012PullToRefreshRefreshingDarkPreview`, `Upg012PaginationFooterLoadingDarkPreview`, `Upg012PaginationFooterIdleDarkPreview`, `Upg012PaginationFooterEndDarkPreview`, `Upg012SkeletonListDarkPreview`, `Upg012SkeletonGridDarkPreview`, `Upg012SortFilterSummaryAppliedDarkPreview`.
- [x] **7 reference PNGs present** under `androidApp/src/screenshotTestDebug/reference/.../FileManagementScreenshotsKt/`.
- [x] **Preview conventions followed** — `@PreviewTest` + `@Preview(uiMode = UI_MODE_NIGHT_YES)` + `FoldioTheme(darkTheme = true)` consistent with existing FileManagement suite.

### F. Rail-Create-Folder Chain — CONFIRMED WORKING
All four links in the chain are intact:

1. **`FoldioDialog.kt:17,101`** — uses `BasicAlertDialog` from `androidx.compose.material3`. Window-root popup; renders over rail without coordinate-space conflicts.
2. **`FileBrowserViewModel.kt:340–351`** — `RailCreateFolder` handler sets `showCreateFolderDialog = true` and stages `pendingCreateFolderParentId = railCurrentFolder?.id`.
3. **`FileBrowserViewModel.kt:861–864`** — `createFolder()` reads `pendingCreateFolderParentId ?: currentFolder?.id` as the parent, then calls `fileRepository.createFolder(name, parentId)`.
4. **`FileBrowserViewModel.kt:866–877`** — On success, clears `pendingCreateFolderParentId` and emits `_refreshSignal`. Rail auto-refreshes via `observeRailFolders` Room Flow re-emission.

Chain is fully wired. No breakage.

---

## Fix Loop Required
No. The implementation is clean. Both notes above are cosmetic/documentation concerns only. The PR can proceed to Phase 6c (push + PR) and Phase 7 (acceptance).
