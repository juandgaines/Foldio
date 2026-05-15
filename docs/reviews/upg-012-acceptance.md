# Acceptance: UPG-012 — Files E-flow-4 (sort/filter · pagination · skeleton · pull-to-refresh)

**Branch:** `feature/files-upgrade-e-flow-4-sort-filter-pagination-skeleton-ptr` (PR #88)
**Verified date:** 2026-05-15
**Spec:** `docs/improvements/UPG-012-files-e-flow-4-sort-filter-pagination-skeleton-ptr.md`

## Status: **UPGRADED**

Merge unblocked from the acceptance side.

## Counts

| Result | Count |
|---|---|
| PASS | 37 / 37 |
| PARTIAL | 0 |
| FAIL | 0 |
| DEFERRED (non-blocking follow-ups) | 3 |

## New ACs

All 37 ACs PASS. Highlights:

- **UPG-012-001..007 (Pull-to-Refresh)** — Raw `PullToRefreshBox` import removed; `FoldioPullToRefresh` wraps both list + grid; `isRefreshing = refresh is LoadState.Loading && items.itemCount > 0`; `onRefresh = { onAction(FileBrowserAction.Refresh) }` (single-signal path preserved); caption pill golden recorded.
- **UPG-012-008..016 (Pagination footer)** — `appendLoadStateItem()` + `appendLoadStateItemGrid()` use `FoldioPaginationFooter`; `AppendSpinner` removed; state derivation via `paginationFooterStateFor()` covers LOADING / IDLE (gated on itemCount > 0) / END / Error→no-footer; grid uses `GridItemSpan(maxLineSpan)`; 3 component goldens.
- **UPG-012-017..025 (Skeleton)** — `FileBrowserInitialLoadingSkeleton(viewMode)` renders 6 `FoldioSkeletonRow` (list) or `FoldioSkeletonGridCard` (grid) with width-fraction cycling; `FoldioLoadingIndicator` removed; same padding/spacing as production grid (zero layout shift on data arrival); a11y `liveRegion = Polite` + contentDescription.
- **UPG-012-026..029 (Sort summary chips)** — `FoldioSortFilterSummary` wired below breadcrumb; both chips dispatch `SetSortFilterSheetOpen(true)`; `enabled = !state.isOffline`; Applied-state golden.
- **UPG-012-030..035 (Sort/filter sheet)** — `SortFilterSheet` uses `rememberSaveable` drafts; Apply commits deltas only via `SetSort` / `SetKindFilter`; Reset clears locally; Dismiss discards; `flatMapLatest` paging rebuild on sort/kind change; VM handlers leave `isSelectionMode` / `selectedIds` untouched.
- **UPG-012-036..037 (Landscape)** — `Upg011PhoneLandscapeSinglePaneDarkPreview` at `spec:width=900dp,height=400dp,dpi=240` exercises landscape layout; Material `ModalBottomSheet` handles edge clipping.

## Regression Check (RR-012-001..008)

All PASS. Key evidence:

- **RR-012-001** No intermediate `verticalScroll()` in `FoldioPullToRefresh` → AC-002-098 jank-free scroll preserved.
- **RR-012-002** `SortBy/SortOrder/KindFilterSaver` round-trip correctly via `rememberSaveable`.
- **RR-012-003** UPG-011 rail (`observeRailFolders` Room Flow) untouched by PTR wrapping.
- **RR-012-004** `refresh()` VM handler does not touch selection state.
- **RR-012-005** Rail / PTR independent (separate composables, separate state paths).
- **RR-012-006** Snackbar-on-refresh-error path at `FileBrowserScreen.kt:197–207` unchanged.
- **RR-012-007** No pre-canonical sort/filter stub migration required.
- **RR-012-008** No direct `items.refresh()` in PTR lambda.

## Cross-cutting

- **Rule 9 (no new DEV-NNN):** PASS — `docs/deviations/` contains exactly the 4 pre-existing entries; no UPG-012 additions.
- **Rule 11 (no existing-test mods):** PASS — only the `observeFolderChildren` stub on FakeFileRepository implementations (carried from UPG-011's merged state).
- **Build gate:** `:androidApp:assembleDebug` + `:androidApp:validateDebugScreenshotTest` both green on current HEAD.

## Visual verification

Per `docs/design-cache/upg012-code-audit.md` (schemaVersion 2, designer agent):

- 0 CRITICAL, 2 MAJOR (non-blocking — both filed as follow-ups), 1 MINOR.
- 7 component goldens PASS structurally; 9 re-recorded shared goldens validated.
- `liveAdb: deferred` per the established convention for DS-component previews requiring scripted data states.

## Open follow-ups (non-blocking)

| ID | Owner | Title |
|---|---|---|
| FU-012-001 | designer | Reconcile Figma `1164:4027` chip-label intent vs `Upg012SortFilterSummaryAppliedDarkPreview` |
| FU-012-002 | presentation-dev | Bring `FoldioSkeletonRow` to `FileItemRow v2` parity: 12dp surface card + trailing sync-badge placeholder |
| FU-012-003 | presentation-dev | Verify pagination IDLE ghost-button outline at device density after flow-integration |

## Verdict

**UPGRADED.** All 37 ACs PASS, 8 regression-risk groups verified, no FAILs, no PARTIALs, no blocking findings from Phase 6 review. The three migrations (PullToRefresh, pagination footer, skeleton) are cleanly executed. Designer's two MAJOR findings are content/atom-anatomy refinements tracked as non-blocking follow-ups. Merge is unblocked.
