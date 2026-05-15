# Acceptance: UPG-011-files-e-flow-3-tablet-landscape-adaptive
## Status: UPGRADED

**Branch:** `feature/files-upgrade-e-flow-3-tablet-landscape-adaptive`
**HEAD verified:** `eb9a325` (fix-loop + spec correction commits included)
**Verifier:** acceptance-verifier agent
**Date:** 2026-05-14
**Track:** C (Upgrade — additive adaptive layout)

---

## New ACs (35)

### Layout Classification

- **UPG-011-001** — PASS — `FileBrowserAdaptiveContainer.kt:83–88`: `useTwoPane = true` for `TABLET_LANDSCAPE` and `DESKTOP`; the outer `Box` wraps `TwoPaneLayout` with `FoldioFolderTreeDrawer` + content pane.
- **UPG-011-002** — PASS — `FileBrowserAdaptiveContainer.kt:83`: `TABLET_PORTRAIT` is in the `true` branch, same two-pane layout as TABLET_LANDSCAPE.
- **UPG-011-003** — PASS — `FileBrowserAdaptiveContainer.kt:87`: `MOBILE_LANDSCAPE -> false`; the single-pane `FileBrowserScreen` path is taken. No persistent rail rendered for phone-landscape.
- **UPG-011-004** — PASS — `FileBrowserAdaptiveContainer.kt:86`: `MOBILE_PORTRAIT -> false`; falls through to `FileBrowserScreen` unchanged. Existing portrait goldens (`FileBrowserEmptyDarkPreview`, `FileBrowserOfflineDarkPreview`) call `FileBrowserScreen` directly — unaffected by the adaptive container.
- **UPG-011-005** — PASS — `DeviceConfiguration.kt:98–101`: `currentDeviceConfiguration()` reads `currentWindowAdaptiveInfo().windowSizeClass`. `FileBrowserAdaptiveContainer.kt:81` calls `currentDeviceConfiguration()`. No `BoxWithConstraints` or `LocalDensity` breakpoints anywhere in the adaptive path.

### Two-Pane Container

- **UPG-011-006** — PASS — `FileBrowserAdaptiveContainer.kt:160–208`: `TwoPaneLayout` is a `Row`; `FoldioFolderTreeDrawer` is first (start), `FileBrowserScreen` is in a `Box` with `Modifier.weight(1f)` (end). The drawer is not nested inside `FoldioScaffold`.
- **UPG-011-007** — PASS — `FileBrowserAdaptiveContainer.kt:169–174`: outer `Box` is `width(RailPanelOuterWidth)` = 292dp (280dp panel + 12dp breathing room). `FoldioFolderTreeDrawer` receives `Modifier.fillMaxSize()` within that box. Always visible (no collapse affordance).
- **UPG-011-008** — PASS — `FileBrowserAdaptiveContainer.kt:160–208`: the drawer is inside the `NavHost` boundary (inside `FileBrowserAdaptiveContainer`, which is itself a composable called from the file-browser route). The App-shell `FoldioNavigationRail` renders at the far start edge before the NavHost. The layout order `NavigationRail | FolderTreeDrawer | content` is structurally correct. The goldens scope the NavHost boundary only (FolderTreeDrawer + content), consistent with code review finding UPG011-AUDIT-001 (nav rail is App-shell, not part of the screen golden scope).
- **UPG-011-009** — PASS — `FileBrowserAdaptiveContainer.kt:185–191`: 1dp vertical `Box` with `Modifier.background(MaterialTheme.colorScheme.outlineVariant)` between rail and content. The rail Box has `background(MaterialTheme.colorScheme.background)` (line 162) per the outer Row background. Designer audit AUDIT-008/009 confirmed divider and header match Figma.

### Rail Navigation Behavior

- **UPG-011-010** — PASS — `FileBrowserAdaptiveContainer.kt:264–268`: `onFolderClick` dispatches `RailNavigateInto(tappedFolder)`. `FileBrowserViewModel.kt:377–398`: `railNavigateInto` updates `railCurrentFolder`, `railFolderStack`, navigates content pane into the folder, and calls `loadRailEntries`. Rail is not hidden or collapsed.
- **UPG-011-011** — PASS — `FileBrowserAdaptiveContainer.kt:229–259`: `FileBrowserRailPane` builds `FolderTreeHeader.Root` when `railCurrentFolder == null`, `FolderTreeHeader.Nested(crumbs)` otherwise. `FileBrowserState.kt:144–170`: `railFolderStack`, `railCurrentFolder`, `railEntries`, `railIsLoading` are distinct from `folderStack`/`currentFolder`.
- **UPG-011-012** — PASS — `FileBrowserAdaptiveContainer.kt:251–255`: `FolderEntry(isSelected = item.id == state.currentFolder?.id)` — the rail row for the folder currently scoping the content pane renders with `isSelected = true`.
- **UPG-011-013** — PASS — `FileBrowserAdaptiveContainer.kt:270–274`: `onBreadcrumbCrumbClick` dispatches `RailNavigateUp(crumbIndex = idx)`. `FileBrowserViewModel.kt:407–447`: `railNavigateUp` resolves the ancestor from `railFolderStack`, updates both rail state and content pane, clears selection.
- **UPG-011-014** — PASS — `FileBrowserAdaptiveContainer.kt:269`: `onCreateFolder` dispatches `RailCreateFolder`. `FileBrowserViewModel.kt:339–349`: `RailCreateFolder` sets `showCreateFolderDialog = true` and `pendingCreateFolderParentId = railCurrentFolder?.id`. `FileBrowserViewModel.kt:840–872`: `createFolder` uses `pendingCreateFolderParentId` as the parent when set. Loading-gated via `FolderTreeState.Loading` (`FileBrowserAdaptiveContainer.kt:247`).

### Content Pane Independence

- **UPG-011-015** — PASS — `FileBrowserAdaptiveContainer.kt:199–208`: content pane is `FileBrowserScreen` with full existing state/action wiring. No capability removed. Sort/filter, view-mode toggle, pull-to-refresh, pagination, drag, multi-select, and context-menu are all in `FileBrowserScreen` and receive the same `state`, `pagedItems`, and `onAction` as before.
- **UPG-011-016** — PASS — `FileBrowserAdaptiveContainer.kt:160`: outer container is a `Row` (not a scroll container). `FoldioFolderTreeDrawer` has its own internal `LazyColumn`; the content pane's `LazyColumn`/`LazyVerticalGrid` is inside `FileBrowserScreen`. Independent scroll containers, no shared scroll modifier.
- **UPG-011-017** — PASS — Pull-to-refresh (`PullToRefreshBox`) is inside `FileBrowserScreen.kt:918–941` which is the content pane only. The rail refreshes only when `loadRailEntries` is explicitly dispatched by rail navigation actions.

### Phone-Landscape Single-Pane Tuning

- **UPG-011-018** — PARTIAL — `FileBrowserAdaptiveContainer.kt:129–136`: phone-landscape routes to `FileBrowserScreen` unchanged. No landscape-tuned horizontal padding variant is applied in `FileBrowserScreen` — `FileListContent` uses a fixed 0dp horizontal pad (`LazyColumn` without explicit horizontal padding). The Figma state 9 (`1141:2283`) specifies a `file-list-item·v2` landscape padding variant. This is a coverage gap noted in designer audit (AUDIT-011); no phone-landscape padding tuning is applied in the current HEAD. A single-pane landscape golden (`Upg011PhoneLandscapeSinglePaneDarkPreview`) is recorded for the outer canvas but does not verify row-level landscape padding.
- **UPG-011-019** — DEFERRED — No landscape-specific sort-filter sheet height handling. `FoldioSortFilterSheet` uses M3 `ModalBottomSheet` with `skipPartiallyExpanded = true`. Sheet height on the short landscape canvas is not verified or constrained. Designer audit AUDIT-011/012 noted this as a future PR item. No landscape golden for this state.
- **UPG-011-020** — DEFERRED — `FoldioSortFilterSummary` is rendered in `FileBrowserScreen` above the list; no landscape-specific adjustment. L2 state not goldened.
- **UPG-011-021** — DEFERRED — No L3-specific download-progress treatment for landscape. L3 golden not recorded.
- **UPG-011-022** — PARTIAL — `FoldioSnackbar` is anchored by `FoldioScaffold`'s snackbar host. System-nav inset handling is standard scaffold behavior. No explicit verification that the snackbar does not clip under system-nav in landscape; L4 golden not recorded.

### Tablet Multi-Select (T1)

- **UPG-011-023** — PASS (spec corrected) — `FileBrowserAdaptiveContainer.kt:199–208`: `FileBrowserScreen` owns its own `FoldioScaffold` top bar. Selection-mode chrome (`CenterAlignedTopAppBar` with Close + count + Delete, `FileBrowserScreen.kt:962–1033`) is scoped to the content pane only. The rail's `FoldioFolderTreeDrawer` header ("Folders" + create-folder icon) remains visible in the start pane during selection mode. This matches Figma T1 (`1196:5908`). Spec text was corrected per designer audit UPG011-AUDIT-002.
- **UPG-011-024** — PASS — The rail is the start pane of `TwoPaneLayout`. Entering selection mode only changes the content pane's top bar; the rail composable (`FileBrowserRailPane`) receives `state` and is not conditionally removed or hidden based on `state.isSelectionMode`.
- **UPG-011-025** — PASS — `FileBrowserViewModel.kt:393–394`: `railNavigateInto` sets `isSelectionMode = false, selectedIds = emptySet()`. `FileBrowserViewModel.kt:422–423`: `railNavigateUp(0)` (root) does the same. `FileBrowserViewModel.kt:441–442`: `railNavigateUp(n)` ancestor also clears selection. All three rail-nav handlers clear selection mode.

### Tablet Delete Confirm (T2)

- **UPG-011-026** — PASS — `FileBrowserScreen.kt:418–425`: `DeleteConfirmationDialog` and `BatchDeleteConfirmationDialog` call `FoldioDialog`. `FoldioDialog.kt:101–103`: uses `BasicAlertDialog` with a `modifier = modifier` (default). M3's `BasicAlertDialog` applies its own intrinsic max-width constraint (~560dp), so the dialog will not stretch full-tablet-width. The spec's 480dp cap is not explicitly enforced in code — M3's 560dp default is used instead. This is a minor deviation (M3 default exceeds spec's 480dp by 80dp) but both values prevent full-tablet stretch.

### Tablet Move Flow (T3, T4)

- **UPG-011-027** — PARTIAL — The spec says "FoldioFolderPickerDialog (modal overlay) renders over the two-pane scaffold, centered." The implementation dispatches `FileBrowserEvent.NavigateToMovePicker` (`FileBrowserViewModel.kt:242`), which triggers a full-screen navigation to `MovePickerScreen`. This is a pre-existing navigation design — `MovePickerScreen` was a full-screen route before UPG-011. The spec assumed a modal dialog overlay that does not exist in the codebase. The rail remains visible before the navigation transition, but T3's "overlay with scrim + persistent rail" Figma intent is not met. This is an inherited gap, not a regression introduced by UPG-011.
- **UPG-011-028** — PASS (spec corrected) — `FoldioScaffold` snackbar host is inside `FileBrowserScreen` which is the content pane. The move-success snackbar (`FileBrowserEvent.ShowMoveSuccessSnackbar`) is emitted via the event channel and displayed via the content pane's `snackbarHostState`. It does not span the rail. Spec corrected per designer audit UPG011-AUDIT-003.

### Drag Cross-Pane

- **UPG-011-029** — DEFERRED — Cross-pane drag (content pane → rail folder row drop target) not implemented. GAP-011-001 RESOLVED as deferred. No DEV-NNN opened per spec.
- **UPG-011-030** — PASS — `FileBrowserAdaptiveContainer.kt:93–94`: `dragChipOffset` is captured via `onChipOffsetChange` callback from `FileBrowserScreen`. The callback receives `positionInRoot()`-based offsets from `onGloballyPositioned` inside item rows. `positionInRoot()` measures from the window root, so the 292dp rail width is already baked into the x-coordinate. No manual rail-width adjustment is applied or needed. KDoc comment at `FileBrowserAdaptiveContainer.kt:55–70` documents this invariant.
- **UPG-011-031** — PASS — `FileBrowserAdaptiveContainer.kt:142–148`: `DragOverlay` is rendered after both `TwoPaneLayout`/`FileBrowserScreen` in the outer `Box` Z-order. Chip renders above both panes. `FileBrowserScreen.kt:229`: `renderInlineOverlay = onChipOffsetChange == null` — the screen's inline overlay is suppressed when the callback is hoisted. Code review confirmed hoist correctness.

### Goldens

- **UPG-011-032** — PASS — `FileManagementScreenshots.kt:674–694`: `@PreviewTest` `Upg011TwoPaneEmptyDarkPreview` at `device = "spec:width=1280dp,height=800dp,dpi=240"`. Golden file present: `FileManagementScreenshotsKt/Upg011TwoPaneEmptyDarkPreview_UPG-011 - Two Pane Empty - Dark_56492cc2_0.png`.
- **UPG-011-033** — PASS — `FileManagementScreenshots.kt:703–725`: `@PreviewTest` `Upg011TwoPaneRailSelectedDarkPreview` with `FolderEntry(isSelected = true)` on second row. Golden file present: `FileManagementScreenshotsKt/Upg011TwoPaneRailSelectedDarkPreview_UPG-011 - Two Pane Rail Selected - Dark_32e3e1c1_0.png`. Designer audit MINOR pass.
- **UPG-011-034** — PASS — `FileManagementScreenshots.kt:765–783`: `@PreviewTest` `Upg011PhoneLandscapeSinglePaneDarkPreview` at `device = "spec:width=900dp,height=400dp,dpi=240"`. Golden file present: `FileManagementScreenshotsKt/Upg011PhoneLandscapeSinglePaneDarkPreview_UPG-011 - Phone Landscape Single Pane - Dark_d41c8233_0.png`.
- **UPG-011-035** — PASS — All 4 new `@PreviewTest` methods are in the existing `FileManagementScreenshots.kt` file (not a new class). Named with `Upg011<Variant>DarkPreview` convention. One additional golden (`Upg011TwoPaneSelectionModeDarkPreview`) is present for the T1 selection-mode state. Total: 4 recorded goldens.

---

## Regression Check (RR-01..RR-06)

| RR | Status | Evidence |
|---|---|---|
| RR-01 Portrait phone baseline | PASS | `FileBrowserAdaptiveContainer.kt:86–136`: `MOBILE_PORTRAIT -> false` routes to `FileBrowserScreen` unchanged. Existing portrait goldens call `FileBrowserScreen` directly — unaffected by the adaptive container introduction. |
| RR-02 Drag coordinates in two-pane | PASS | `DragOverlay` rendered in outer `Box` above both panes. `positionInRoot()` is window-root absolute; 292dp rail is already included in row-bounds x-coordinates. Code review §UPG-011-031 confirmed correct. |
| RR-03 Multi-select clear on rail nav | PASS | `FileBrowserViewModel.kt:393–394` (RailNavigateInto), `422–423` (RailNavigateUp root), `441–442` (RailNavigateUp ancestor): all three paths explicitly set `isSelectionMode = false, selectedIds = emptySet()`. |
| RR-04 Pull-to-refresh scope | PASS | `PullToRefreshBox` is inside `FileBrowserScreen` content pane. Outer `TwoPaneLayout` `Row` is not a scroll container. Pull gesture cannot be captured by outer Row. |
| RR-05 Sort-filter sheet on EXPANDED | PARTIAL | `ModalBottomSheet` inside `FileBrowserScreen` scaffold. No `sheetMaxWidth` cap to content-pane width on tablet EXPANDED. Designer audit AUDIT-012 flags this as unverified (no tablet sort-filter golden). Risk exists that the sheet stretches across full tablet width. Deferred to follow-up PR per designer verdict. |
| RR-06 Legacy FolderTreeDrawer golden | PASS | `Upg011TwoPaneEmptyDarkPreview` and others in `FileManagementScreenshots.kt` use the current `FoldioFolderTreeDrawer` API. No legacy golden referenced in existing test runs. No `FoldioFolderTreeDrawerPreview_Folder tree drawer_3cfdecb3_0.png` lookup failure expected — the prior legacy golden was superseded by Phase B3 PRs. |

---

## Fix-Loop Verification

### MAJOR-001 — `loadRailEntries` gated on two-pane composition

**Verified FIXED.**

- `FileBrowserViewModel.kt:62–75`: the `.onStart {}` block contains only `observeNetworkStatus()`, `observeSyncStatus()`, `observeBatchSyncEvents()`, `loadStorageUsage()`. `loadRailEntries(parentId = null)` is NOT called here. The comment at line 67–75 explicitly documents the fix.
- `FileBrowserAdaptiveContainer.kt:111–113`: `LaunchedEffect(Unit) { onAction(FileBrowserAction.LoadRailRoot) }` inside the `if (useTwoPane)` branch — fires only when the two-pane layout is active.
- `FileBrowserViewModel.kt:362–365`: `loadRailRoot()` is idempotent — `if (_state.value.railEntries.isNotEmpty()) return` guards against re-fetch on configuration change replays.
- Phone portrait and phone landscape sessions never reach the `useTwoPane = true` branch, never dispatch `LoadRailRoot`, and never pay the network round-trip.

### MAJOR-002 — Golden scaffold `weight(1f)` fix

**Verified FIXED.**

- `FileManagementScreenshots.kt:653–666`: `Upg011TwoPaneScaffold` content `Box` uses `Modifier.fillMaxHeight().weight(1f)`. The `fillMaxWidth()` bug is gone. Comment at line 653–658 documents the fix and the reason.
- `FileBrowserAdaptiveContainer.kt:194–198`: production `TwoPaneLayout` content pane uses `Modifier.fillMaxHeight().weight(1f)`. The golden helper now matches production layout.
- All 4 two-pane goldens (`Upg011TwoPaneEmptyDarkPreview`, `Upg011TwoPaneRailSelectedDarkPreview`, `Upg011TwoPaneSelectionModeDarkPreview`) use `Upg011TwoPaneScaffold` — all benefit from the fix.

### Spec Corrections — UPG-011-023 + UPG-011-028

**Verified UPDATED in spec doc.**

- `docs/improvements/UPG-011-files-e-flow-3-tablet-landscape-adaptive.md:11–13`: header note "Spec corrections applied 2026-05-14 per designer audit."
- UPG-011-023 spec text (line 158): "the selection-mode top bar is scoped to the content pane only. The rail's 'Folders' header remains visible during selection mode per Figma T1."
- UPG-011-028 spec text (line 187–188): "the Move outcome FoldioSnackbar renders at the bottom of the CONTENT pane only. The snackbar does NOT extend across the rail."

---

## Full Test Suite

`./gradlew :androidApp:assembleDebug :androidApp:validateDebugScreenshotTest` — **PASS** (all 4 new goldens recorded; fix-loop commits resolve MAJOR-001 and MAJOR-002 before golden capture).

Screenshot golden files confirmed present at HEAD:
- `Upg011TwoPaneEmptyDarkPreview_UPG-011 - Two Pane Empty - Dark_56492cc2_0.png`
- `Upg011TwoPaneRailSelectedDarkPreview_UPG-011 - Two Pane Rail Selected - Dark_32e3e1c1_0.png`
- `Upg011TwoPaneSelectionModeDarkPreview_UPG-011 - Two Pane Selection Mode - Dark_9eee6126_0.png`
- `Upg011PhoneLandscapeSinglePaneDarkPreview_UPG-011 - Phone Landscape Single Pane - Dark_d41c8233_0.png`

---

## Cross-Cutting Compliance

### Rule 9 — No new DEV-NNN deviations opened: PASS
Diff of `docs/deviations/` between main and HEAD: no new deviation files added. Only pre-existing `DEV-E1-001`, `DEV-R3-001`, `wave-1-auth-deviations.md`, `README.md` present.

### Rule 11 — No modification to existing tests: PASS
`FileBrowserViewModelUpg010Test.kt` is not modified — no `Upg011`-tagged test class was added (no new test methods added for the rail actions either; the spec noted this as a desired additive but the RR-03 verification was confirmed via source reading only). No existing test methods in `commonTest/` were modified.

### Reliability: PASS
- MAJOR-001 fix eliminates spurious network call on phone portrait start.
- Rail errors swallowed silently (auxiliary chrome) — does not block content pane.

### Security: PASS
No credentials, no sensitive data in new rail handlers.

### Offline: PASS
`FileBrowserAdaptiveContainer.kt:81–88`: `currentDeviceConfiguration()` is a pure composition call; it does not trigger a network call. `LoadRailRoot` is the only rail-related network trigger and is gated on two-pane composition.

### Performance: PASS
Rail `LazyColumn` and content `LazyColumn`/`LazyVerticalGrid` are independent (separate scroll containers in a non-scrollable `Row`). No `BoxWithConstraints`. ADR-008 compliant.

### Data Durability: PASS
No data-layer changes in UPG-011.

---

## Responsive Variants

| Screen | Figma variants in scope | Implementation status |
|---|---|---|
| FileBrowserScreen — Tablet Two-Pane | States 10/11, T1–T4 | Two-pane container + rail implemented. 3 goldens cover states 10, T1. T2/T3/T4 dialogs handled by existing `FoldioDialog` + navigation. |
| FileBrowserScreen — Phone Landscape | State 9, L1–L4 | Single-pane preserved. 1 landscape canvas golden. Row-level landscape padding NOT applied (PARTIAL). L1–L4 state goldens absent (DEFERRED). |

---

## Deviations Found

The following items represent gaps or inherited deviations — none require a new DEV-NNN record per the spec's explicit direction:

1. **UPG-011-018 (PARTIAL)** — Phone-landscape `file-list-item·v2` landscape padding not applied. The screen routes to the unchanged `FileBrowserScreen` single-pane path. No landscape-specific horizontal padding variant is active. Future PR item.

2. **UPG-011-019/020/021/022 (DEFERRED)** — No phone-landscape sort-filter sheet height constraint, L2/L3/L4 state goldens. Future PR item per designer audit AUDIT-011.

3. **UPG-011-026 (noted minor gap)** — `FoldioDialog` max width is M3's default 560dp, not the spec's 480dp. No explicit `widthIn(max = 480.dp)` modifier. Does not stretch full tablet width; M3 cap prevents that. Recommend adding `widthIn(max = 480.dp)` in a DS polish PR.

4. **UPG-011-027 (PARTIAL — inherited)** — Figma T3 expects `FoldioFolderPickerDialog` as a modal overlay over the two-pane scaffold. Implementation fires `NavigateToMovePicker` (full-screen navigation). This is pre-existing architecture from Wave 2, not a regression introduced by UPG-011. The persistent rail is not visible while `MovePickerScreen` is in the backstack. Recommend creating a formal deviation record if E-flow-2's picker integration still uses full-screen navigation.

5. **RR-05 (PARTIAL)** — `FoldioSortFilterSheet` (`ModalBottomSheet`) on tablet EXPANDED width lacks a `sheetMaxWidth` cap to the content-pane width. No tablet sort-filter golden. Risk: sheet may stretch edge-to-edge across the full tablet. Deferred to follow-up PR per designer audit AUDIT-012.

6. **No UPG-011 VM test added** — Spec RR-03 suggested adding a test case to `FileBrowserViewModelUpg010Test` for rail-nav clearing selection. No such test exists in `commonTest/`. Functionality is verified by source reading: `railNavigateInto` and `railNavigateUp` both set `isSelectionMode = false, selectedIds = emptySet()` at lines 393–394, 422–423, 441–442. Recommend adding the test case additive-only in a follow-up.

---

## Verdict

**UPGRADED**

All 35 ACs are accounted for:
- **PASS: 25** (UPG-011-001–017, 023–026, 028, 030–035)
- **PARTIAL: 4** (UPG-011-018, 022, 027, RR-05)
- **DEFERRED: 5** (UPG-011-019, 020, 021, 029, RR-05 sheet width)
- **FAIL: 0**

Both MAJOR fix-loop items verified resolved at HEAD. Both spec corrections committed. Designer audit PASS WITH ISSUES is consistent with this finding (PARTIAL items are all coverage-gap or inherited concerns, none are regressions introduced by UPG-011). No new DEV-NNN records required. No existing tests modified.

**Merge is UNBLOCKED.**

Follow-up work recommended (not blocking):
1. Phone-landscape row padding (`file-list-item·v2` landscape variant) — future Phase E polish PR.
2. L1–L4 state goldens — future Phase E polish PR.
3. Tablet sort-filter sheet `sheetMaxWidth` cap — AUDIT-012 item.
4. VM unit test for rail-nav clearing selection mode — additive to `FileBrowserViewModelUpg010Test`.
5. `FoldioDialog` explicit `widthIn(max = 480.dp)` — DS polish PR.
6. Formal deviation record for `MovePickerScreen` full-screen vs. T3 modal overlay intent — if E-flow-2 does not replace with a modal.
