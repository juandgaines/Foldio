# UPG-011 — Files E-flow-3: Tablet + Landscape Adaptive Layout

**Track:** Upgrade — additive adaptive layout for the already-shipped Files feature.
**Phase:** E-flow-3 (Phase 3 of the Phase E flow-integration track)
**Date:** 2026-05-14
**Author:** spec-analyzer agent (Phase 1 DELTA)
**Rule 11 applies:** No test modification — existing ACs must continue to pass.
**Rule 9 applies:** No new DEV-NNN opened in this PR.

> **Spec corrections applied 2026-05-14** per designer audit
> `docs/design-cache/upg011-code-audit.md`. UPG-011-023 and UPG-011-028
> were rewritten to match Figma (code already matched Figma; the prior
> spec text disagreed with both).

---

## Context

`FileBrowserScreen` currently renders a single-pane portrait layout on all
device sizes. `DeviceConfiguration` and `currentDeviceConfiguration()` already
exist at `core/designsystem/util/DeviceConfiguration.kt` and correctly classify
devices via `currentWindowAdaptiveInfo().windowSizeClass` (ADR-008). The helper
is the approved adaptive classifier; no alternative classification method is
acceptable.

`FoldioFolderTreeDrawer` (the DS atom) shipped in Phase B PRs #75/#76 with the
by-level drill-down model. Its API is stable and requires no additive surface
changes for this PR (see Section 4 — API check).

Figma states covered: **9** (phone-landscape), **10** (tablet two-pane list),
**11** (tablet two-pane grid), **T1–T4** (tablet variants), **L1–L4**
(phone-landscape variants). Node IDs from `docs/design-cache/files-browsing.md`.

---

## 1. Additive Acceptance Criteria

### Layout Classification

- [ ] [UPG-011-001] When `currentDeviceConfiguration()` returns `TABLET_LANDSCAPE`
  or `DESKTOP`, `FileBrowserScreen` renders a two-pane layout: `FoldioFolderTreeDrawer`
  (280dp fixed width, full content-area height) anchored to the start edge, content
  list/grid pane fills the remainder. — `files-browsing.md:State 10-11`

- [ ] [UPG-011-002] When `currentDeviceConfiguration()` returns `TABLET_PORTRAIT`,
  `FileBrowserScreen` renders the same two-pane layout as TABLET_LANDSCAPE.
  `DeviceConfiguration.isWideScreen` already returns `true` for TABLET_PORTRAIT, so
  the FolderTreeDrawer rail is shown. — `files-browsing.md:State 10-11`

- [ ] [UPG-011-003] When `currentDeviceConfiguration()` returns `MOBILE_LANDSCAPE`,
  `FileBrowserScreen` renders a single-pane layout (no persistent rail). The
  FolderTreeDrawer is NOT shown as a persistent rail; the breadcrumb + app-bar pattern
  is unchanged. Phone-landscape is a navigation-rail consumer (DeviceConfiguration
  `isWideScreen` = true for App-level chrome) but the folder-tree rail is NOT shown. —
  `files-browsing.md:State 9, L1–L4`

- [ ] [UPG-011-004] When `currentDeviceConfiguration()` returns `MOBILE_PORTRAIT`,
  the layout is pixel-identical to the pre-UPG-011 single-pane baseline (no
  regression). — AC-002-* portrait baseline

- [ ] [UPG-011-005] The layout classification is driven exclusively by
  `currentDeviceConfiguration()` / `DeviceConfiguration.fromWindowSizeClass()`. No
  `BoxWithConstraints` wrappers or hardcoded `LocalDensity` breakpoints are used. —
  ADR-008

### Two-Pane Container

- [ ] [UPG-011-006] The two-pane container is a `Row` wrapping `FoldioFolderTreeDrawer`
  (start) and the existing `FoldioScaffold`-rooted content (end, `Modifier.weight(1f)`).
  The `FoldioFolderTreeDrawer` is NOT nested inside `FoldioScaffold` — it sits alongside
  it as a sibling in the Row. — `ds-folder-tree.md:Consumer 2`

- [ ] [UPG-011-007] On tablet, the `FoldioFolderTreeDrawer` has a fixed width of 280dp,
  full content-area height (excluding status bar and navigation-bar insets), and is
  always visible (not a drawer; not collapsible). — `ds-folder-tree.md:Consumer 2`

- [ ] [UPG-011-008] The `FoldioNavigationRail` (App-level chrome, ~80–112dp) renders at
  the far start edge in `App.kt`. The `FoldioFolderTreeDrawer` (280dp) is the NEXT
  element inward. The content pane fills the remainder. The layout order from start to
  end is: `NavigationRail | FolderTreeDrawer | content`. The drawer is not part of the
  nav-rail; it is inside the NavHost boundary. — `ds-folder-tree.md:Consumer 2`,
  `App.kt:Row layout`

- [ ] [UPG-011-009] The `FoldioFolderTreeDrawer` background renders against
  `ColorScheme.surface` (`#1A1A1F`) and is separated from the content pane by a 1dp
  `outlineVariant` (`#2A2A32`) vertical divider. — `ds-folder-tree.md:Token vocabulary`

### Rail Navigation Behavior

- [ ] [UPG-011-010] Tapping a folder row in the rail (`FolderTreeDrawer`
  `onFolderClick`) navigates the content pane to that folder's children without
  collapsing or hiding the rail. The rail remains persistent and visible throughout
  the navigation. — `ds-folder-tree.md:Consumer 2`

- [ ] [UPG-011-011] The rail correctly reflects the current drill-down level:
  root-level folders show `FolderTreeHeader.Root`; after a drill, the header transitions
  to `FolderTreeHeader.Nested` with a breadcrumb. The rail's `FolderTreeState` is driven
  by a new VM-observable rail-level state, NOT coupled to the content pane's folder
  stack. — `ds-folder-tree.md:Consumer 2`

- [ ] [UPG-011-012] The row in the rail corresponding to the folder currently scoping
  the content pane renders with `FolderEntry.isSelected = true` (primary background
  `alpha=0.12f` + primary-tinted folder icon), per the Figma gap convention documented
  in `ds-folder-tree.md` "Pending Figma gaps §1". — `ds-folder-tree.md:Consumer 2`

- [ ] [UPG-011-013] Tapping a breadcrumb crumb in the rail header
  (`onBreadcrumbCrumbClick(index)`) navigates the rail up to that ancestor level. The
  content pane updates to reflect the newly-scoped folder. — `ds-folder-tree.md:Phase B2
  contract`

- [ ] [UPG-011-014] The rail's `onCreateFolder` callback opens the same create-folder
  inline flow as the existing FAB/breadcrumb pattern, scoped to the folder currently
  displayed in the rail (not the root). The action is disabled (alpha 0.4f) while the
  rail's `FolderTreeState` is `Loading`. — `ds-folder-tree.md:Consumer 2`

### Content Pane Independence

- [ ] [UPG-011-015] The content pane retains full sort/filter, view-mode toggle,
  pull-to-refresh, pagination, drag, multi-select, and context-menu functionality. No
  existing capability is removed from the content pane by the introduction of the rail.
  — AC-002-*, UPG-010-*

- [ ] [UPG-011-016] The content pane and rail scroll containers are independent. Scrolling
  the content list does NOT scroll the rail, and vice versa. — `files-browsing.md:State 10`

- [ ] [UPG-011-017] Pull-to-refresh in two-pane mode refreshes the CONTENT pane only (the
  `pagedItems` for the current content folder). The rail does NOT reload unless the user
  explicitly navigates. — [AMBIGUOUS — see GAP-011-003]

### Phone-Landscape Single-Pane Tuning

- [ ] [UPG-011-018] In `MOBILE_LANDSCAPE` (`COMPACT` height, `MEDIUM+` width), the
  `FileBrowserScreen` uses landscape-tuned horizontal padding that matches the Figma
  `1141:2283` (State 9) layout. The `file-list-item·v2` landscape padding variant is
  applied. — `files-browsing.md:State 9`

- [ ] [UPG-011-019] In `MOBILE_LANDSCAPE`, the sort-filter sheet (`FoldioSortFilterSheet`)
  renders correctly over the single-pane landscape body per state L1 (`1196:6461`).
  The sheet height does not overflow the short landscape canvas; the sheet is
  scrollable internally if content exceeds available height. — `files-browsing.md:L1`

- [ ] [UPG-011-020] In `MOBILE_LANDSCAPE`, when a sort filter is applied, the
  `FoldioSortFilterSummary` (state L2, `1196:6581`) renders above the list without
  layout shift or clipping. — `files-browsing.md:L2`

- [ ] [UPG-011-021] In `MOBILE_LANDSCAPE`, download-in-flight state (L3, `1188:8559`)
  renders the `progress-bar` inside the landscape-padded `file-list-item·v2` without
  overflow. — `files-browsing.md:L3`

- [ ] [UPG-011-022] In `MOBILE_LANDSCAPE`, the `FoldioSnackbar` (L4, `1188:8571`)
  renders at the bottom of the screen without overlapping the navigation rail or
  clipping under system-nav insets. — `files-browsing.md:L4`

### Tablet Multi-Select (T1)

- [ ] [UPG-011-023] When selection mode is active on tablet (T1, `1196:5908`), the
  selection-mode top bar is scoped to the content pane only. The rail's "Folders"
  header remains visible during selection mode per Figma T1 (`1196:5908`). —
  `files-browsing.md:T1`

- [ ] [UPG-011-024] Entering selection mode on tablet does NOT collapse or hide the
  folder-tree rail. The rail remains persistent; only the top-bar content changes. —
  `files-browsing.md:T1`

- [ ] [UPG-011-025] Tapping a rail folder row while selection mode is active in the
  content pane clears the selection set (exits selection mode) and navigates the
  content pane to the tapped folder. This matches the existing `NavigateUp` semantic
  that clears selection — rail navigation is treated as an equivalent navigation event.
  — `files-browsing.md:T1`, UPG-010-005 precedent

### Tablet Delete Confirm (T2)

- [ ] [UPG-011-026] The `FoldioDialog` delete-confirm (T2, `1196:6046`) is presented
  over the two-pane scaffold as a centered overlay. It is not constrained to the
  content-pane width — it draws over both panes. Maximum dialog width caps at 480dp
  per existing `FoldioDialog` behavior; verify it does not stretch full-tablet-width
  on large displays. — `files-browsing.md:T2`

### Tablet Move Flow (T3, T4)

- [ ] [UPG-011-027] When Move is triggered on tablet (T3, `1188:8004`), the
  `FoldioFolderPickerDialog` (modal overlay) renders over the two-pane scaffold,
  centered. The persistent rail remains visible underneath the scrim. —
  `files-browsing.md:T3`

- [ ] [UPG-011-028] After a successful Move on tablet (T4, `1188:8016`), the Move
  outcome `FoldioSnackbar` renders at the bottom of the CONTENT pane only. The
  snackbar does NOT extend across the rail. Matches Figma T4 (`1188:8016`). —
  `files-browsing.md:T4`

### Drag Cross-Pane

- [ ] [UPG-011-029] **DEFERRED — cross-pane drag scoped out of UPG-011.** Drag-to-move
  from the content pane onto the rail's folder rows is NOT implemented in this PR.
  A pointer that crosses into the rail region is treated as hovering over no valid
  target; `hoveredTargetId` remains null; the drag session completes as a no-op drop
  (cancelled) when released in the rail region. The parallel hit-test map and
  resolver branching required for cross-pane drop is deferred to a future UX-polish
  PR, which is a candidate for after E-flow-2 ships the multi-select MovePicker entry
  point (at which point "rail-tap-to-navigate then move-via-picker" is the
  discoverable move flow for tablet). Flag this in the E-flow-3 PR description as
  a known future-work item; no DEV-NNN is opened. — GAP-011-001 resolved

- [ ] [UPG-011-030] The `FoldioDragOverlay` chip position uses root-coordinate offsets
  via `onGloballyPositioned(positionInRoot)`. Because the rail is part of the same
  root `Box`, the chip correctly tracks the pointer across the full screen including
  the rail region (280dp offset from start already accounted for). No manual rail-width
  offset adjustment is required IF the overlay is placed in the root `Box` above both
  panes. — UPG-010-020 pattern, `FileBrowserScreen.kt:DragOverlay` placement

- [ ] [UPG-011-031] When the drag chip is positioned over the rail region (x < 280dp
  from left of content area), it remains fully visible and does not clip against the
  rail/content boundary. — UPG-010-020

### Goldens

- [ ] [UPG-011-032] A `@PreviewTest` golden is recorded for the two-pane container
  showing `FoldioFolderTreeDrawer` (State=Root, 3 sample entries, none selected) +
  a content-area placeholder at a 1280dp × 800dp frame size (approximate EXPANDED
  width tablet). — `feedback_paging3_screenshot_limitation` (full-screen paging lists
  not goldened; capture container-level)

- [ ] [UPG-011-033] A `@PreviewTest` golden is recorded for the two-pane container
  with `FolderEntry.isSelected = true` on the second row (selected-rail state, State T1
  chrome). — `ds-folder-tree.md:goldens row "Tablet rail · embedded Root"`

- [ ] [UPG-011-034] A `@PreviewTest` golden is recorded for the phone-landscape
  single-pane wrapper at 900dp × 400dp (approximate MOBILE_LANDSCAPE dimensions).
  State 9 reference: node `1141:2283`. — `files-browsing.md:State 9`

- [ ] [UPG-011-035] All new goldens are added to the existing
  `FileManagementScreenshots` test file (NOT a new test class) and named using the
  established `<Feature><Variant>DarkPreview_<description>_Dark` convention. —
  `feedback_ds_component_previews_mandatory`

---

## 2. Regression Risk List

### Group RR-01 — Portrait Phone Baseline (AC-002-*)

**Risk level: HIGH.** Any change to the `FileBrowserScreen` root layout (wrapping in a
`when(deviceConfig)` branch) can silently alter the Compose layout tree and break
portrait-phone recomposition, scroll, or FAB positioning even when that branch is
`MOBILE_PORTRAIT -> <unchanged original>`.

**Criteria at risk:**
- AC-002-080 (cache-first browsing, no blank screen on cached data)
- AC-002-090 (pull-to-refresh shows snackbar on partial refresh failure)
- AC-002-070/071 (storage indicator renders below breadcrumb)
- All golden tests in `FileBrowserEmptyDarkPreview` and `FileBrowserOfflineDarkPreview`

**Verification:** Run `./gradlew :composeApp:screenshotTestDebug` on portrait emulator
before merge. Confirm golden SHA matches pre-UPG-011 baseline.

---

### Group RR-02 — UPG-010 Drag-and-Drop Single-Pane (UPG-010-020 through UPG-010-035)

**Risk level: HIGH.** The drag system relies on `rowBoundsByItemId` (root-coordinate
`Rect` map) and screen-local `dragChipOffset`. If the two-pane `Row` wrapper shifts
the root origin of the content-pane rows by the rail's 280dp, the existing
`positionInRoot` values will be offset by 280dp and the hover-detection math will
misfire.

**Required action:** Verify that `positionInRoot()` in the row's `onGloballyPositioned`
returns coordinates relative to the screen root (not the content-pane root). Because
`positionInRoot` always measures from the window root, the rail's 280dp is already
factored in — no code change should be required. Add a comment in `FileBrowserScreen.kt`
confirming this invariant.

**Criteria at risk:** UPG-010-020, UPG-010-023, UPG-010-024, UPG-010-025, UPG-010-034,
UPG-010-035

---

### Group RR-03 — Multi-Select State Preservation on Rail Navigation (UPG-010-005 precedent)

**Risk level: MEDIUM.** UPG-010-005 specifies that `NavigateUp` clears the selection
set. Rail-folder taps must apply the same semantic (see UPG-011-025). If rail taps
dispatch a different action that does not clear selection, the user can be in selection
mode with stale IDs from a different folder in the content pane.

**Required action:** The VM action dispatched by a rail-folder tap must explicitly call
`ExitSelectionMode` (or include its logic) before loading the new folder. Add a test
case to `FileBrowserViewModelUpg010Test` (additive — per Rule 11 constraint, only add
new test methods, do not modify existing ones).

**Criteria at risk:** UPG-010-005, UPG-010-006

---

### Group RR-04 — Pull-to-Refresh in Two-Pane Mode

**Risk level: MEDIUM.** The existing `PullToRefreshBox` wraps the content `Column`
inside `FoldioScaffold`. In two-pane mode, the `FoldioScaffold` is now preceded by the
drawer rail in a `Row`. Verify that the pull gesture is not captured by the outer
`Row`'s scroll container (it should not be — `Row` is not scrollable — but confirm
during integration test).

**Criteria at risk:** AC-002-090 (pull-to-refresh), UPG-010 (refresh-signal wiring
unchanged)

---

### Group RR-05 — Sort-Filter Sheet Placement

**Risk level: MEDIUM.** `FoldioSortFilterSheet` renders as a `ModalBottomSheet` anchored
to the `FoldioScaffold`. On tablet, the sheet will anchor to the content-pane scaffold.
Verify that on a wide tablet the sheet does not stretch to full screen width; M3
`ModalBottomSheet` on EXPANDED width may render edge-to-edge unless a `sheetMaxWidth`
is capped. Check against state L1 / states 15 and T1.

**Criteria at risk:** UPG-002-015 (sort), UPG-002-020 (filter), AC-002-6 (sort + filter)

---

### Group RR-06 — FoldioFolderTreeDrawer Legacy Golden

**Risk level: LOW.** The legacy golden `FoldioFolderTreeDrawerPreview_Folder tree
drawer_3cfdecb3_0.png` was noted in `ds-folder-tree.md` §goldens as requiring
regeneration or deletion in Phase B3. If it is still present on main, the Phase E
golden run will fail on it if Phase B3 was not completed. Verify the legacy golden
file either (a) no longer exists or (b) its associated `@PreviewTest` has been updated
to the new by-level API. This is a pre-flight check, not a UPG-011 code change.

---

## 3. Agent Scope Declaration

### presentation-dev — ALL of this PR

Owns the complete implementation:

1. **`FileBrowserScreen.kt`** — wrap the root `FoldioScaffold` in a
   `when (currentDeviceConfiguration())` branch. For `TABLET_LANDSCAPE`, `TABLET_PORTRAIT`,
   and `DESKTOP`: emit a `Row { FoldioFolderTreeDrawer(...) ; FoldioScaffoldContent(...) }`.
   For `MOBILE_PORTRAIT` and `MOBILE_LANDSCAPE`: emit the existing single-pane layout
   unchanged (landscape-tuned padding is the only delta for MOBILE_LANDSCAPE).

2. **`FileBrowserState.kt`** — add rail-navigation state fields:
   - `railFolderStack: List<Item>` — mirrors the rail's drill-down level (separate from
     `folderStack` which drives the content pane breadcrumb)
   - `railCurrentFolder: Item?` — the folder whose children the rail currently shows;
     also the selected-highlight row in the rail

3. **`FileBrowserAction.kt`** — add:
   - `RailNavigateInto(folder: Item)` — drill into a folder via the rail
   - `RailNavigateUp(crumbIndex: Int)` — jump up to a breadcrumb ancestor in the rail
   - `RailCreateFolder` — create-folder triggered from the rail header icon-button

4. **`FileBrowserViewModel.kt`** — handle the three new actions above. `RailNavigateInto`
   pushes onto `railFolderStack`, updates `railCurrentFolder`, and (per UPG-011-025)
   exits selection mode. `RailNavigateUp` pops the rail stack to the given crumb index.
   `RailCreateFolder` opens the create-folder dialog with the current rail folder as
   parent.

5. **New container composable** — e.g. `FileBrowserAdaptiveContainer.kt` — wraps the
   device-config branching and passes the correct state slices to each pane. Keeps
   `FileBrowserScreen.kt` readable.

6. **Goldens** — `@PreviewTest` methods for UPG-011-032 through UPG-011-035 added to
   `FileManagementScreenshots.kt` (or the existing screenshot test file).

### shared-dev — IDLE

No domain or data work. The folder-tree rail's children are served by the existing
`FileRepository.pagedItems` / `getItem` pipeline. The new `railFolderStack` and
`railCurrentFolder` fields are pure presentation state (Item values already in the domain
model).

### android-dev — IDLE

No platform actuals needed. `DeviceConfiguration` and `currentWindowAdaptiveInfo()` are
already in commonMain.

### ios-dev — IDLE

No platform actuals needed. The M3 adaptive API (`currentWindowAdaptiveInfo`) is
multiplatform-aware through the `material3-adaptive` artifact already on the classpath.

---

## 4. API Check

No new backend endpoints are needed.

The folder-tree rail's data source is the existing `FileRepository.pagedItems(parentId
= railCurrentFolder?.id)` call, already wired for the content pane. A second invocation
with a different `parentId` (the rail's current folder) produces the rail's entry list.
This is a simple ViewModel state split — same repository, two observable flows.

### Expand/Collapse Tree Node Actions

The `FoldioFolderTreeDrawer` is a by-level drill-down widget (not an expand/collapse
tree per the ds-folder-tree.md redesign). The Figma model has NO `ExpandTreeNode` /
`CollapseTreeNode` semantics — the entire panel replaces its entry list with the children
of the tapped folder. The three new VM actions (`RailNavigateInto`, `RailNavigateUp`,
`RailCreateFolder`) are sufficient. No `ExpandTreeNode` / `CollapseTreeNode` pair is
needed.

---

## 5. Deviation Cross-Reference

### DEV-E1-001 — BatchActionBar substitutes FoldioItemActionsSheet multi-select variant

This deviation is active. UPG-011 does NOT change the `BatchActionBar` substitution.

In two-pane mode (T1 — tablet multi-select), the `BatchActionBar` is hidden because the
top-bar Delete action is the canonical affordance per the current deviation. The
`BatchActionBar` removal (done in UPG-010 UX fix) means no overlay conflict exists on
tablet.

The deviation will close in E-flow-2. UPG-011 does not add a new deviation entry.

### New potential deviation — tablet two-pane and FoldioItemActionsSheet in E-flow-2

When `FoldioItemActionsSheet` ships in E-flow-2, the sheet will need to anchor to the
content pane on tablet (not the full screen width). Flagging here so E-flow-2 spec
picks it up. This is NOT a UPG-011 deviation — it is a forward dependency.

### Future-work flag — cross-pane drag (no DEV-NNN)

Cross-pane drag (content pane → rail folder as drop target) was evaluated for UPG-011
and deferred per GAP-011-001. The alternative move flow on tablet — "select items,
tap a rail folder to navigate, re-enter selection mode, use the MovePicker (E-flow-2)
to confirm" — is the accepted interim UX. A dedicated cross-pane drag PR is a candidate
after E-flow-2 ships the multi-select MovePicker entry point. The E-flow-3 PR
description should include this note so future contributors understand the deliberate
scope boundary. No deviation record is opened — this is additive future work, not a
spec-vs-implementation divergence.

---

## 6. GAP-NNN List

### GAP-011-001 — Cross-pane drag (content → rail) support scope — RESOLVED

**Decision (2026-05-14):** DEFERRED. Within-content-pane-only drag is the UPG-011
scope. A pointer released over the rail region is treated as a no-op drop (cancelled).

**Rationale:** Parallel hit-test map + hoveredTargetId resolver branching is non-trivial
gesture plumbing that is out of proportion for this PR. The interim tablet move flow
("select → tap rail folder to navigate → re-enter selection mode → MovePicker") becomes
discoverable once E-flow-2 ships. Cross-pane drag is a candidate for a future UX-polish
PR after E-flow-2.

**UPG-011-029:** Marked DEFERRED in Section 1. No DEV-NNN opened.

**Blocking for Phase 3:** RESOLVED — zero blockers.

---

### GAP-011-002 — Phone-landscape folder-tree rail: hidden or modal drawer? — RESOLVED

**Decision (2026-05-14):** Rail hidden on phone-landscape. MOBILE_LANDSCAPE renders
single-pane only, consistent with Figma state 9 (`1141:2283`) and L1–L4. No hamburger
affordance. UPG-011-003 is accepted as stated.

**Blocking for Phase 3:** RESOLVED.

---

### GAP-011-003 — Pull-to-refresh two-pane scope: content pane only or both? — RESOLVED

**Decision (2026-05-14):** Content pane only. Pull-to-refresh triggers a REFRESH on
`pagedItems` for the current content folder. The rail reloads its folder list only when
the user explicitly drills into a new rail level (on-demand fetch). No extra network
call on every swipe.

**Blocking for Phase 3:** RESOLVED.

---

### GAP-011-004 — Rail header `create_new_folder` behavior in context of Files screen — RESOLVED

**Decision (2026-05-14):** Reuse the existing `ShowCreateFolderDialog` dialog flow via
a new `RailCreateFolder(parentId: String?)` action. The ViewModel opens
`showCreateFolderDialog = true` and uses `railCurrentFolder?.id` as the parent. No new
dialog component; no duplication.

**Blocking for Phase 3:** RESOLVED.

---

### GAP-011-005 — Rail scroll and content scroll: independent containers — RESOLVED

`FoldioFolderTreeDrawer` uses `LazyColumn` internally; the content pane uses
`LazyColumn` / `LazyVerticalGrid`. In the two-pane `Row`, both are independent because
`Row` is not a scroll container. Nested scroll does not interfere. Confirmed
non-blocking; no user decision needed.

---

## Figma Node Summary

| State | Node ID | Screenshot |
|---|---|---|
| State 9 — List View (Landscape) | `1141:2283` | `files-browsing-screenshots/09-list-landscape.png` |
| State 10 — Tablet Two-Pane · List View | `1141:2367` | `files-browsing-screenshots/10-tablet-two-pane-list.png` |
| State 11 — Tablet Two-Pane · Grid View | `1141:2512` | `files-browsing-screenshots/11-tablet-two-pane-grid.png` |
| T1 — Tablet · Multi-select | `1196:5908` | `files-browsing-screenshots/T1-tablet-multi-select.png` |
| T2 — Tablet · Delete confirm (3 files) | `1196:6046` | `files-browsing-screenshots/T2-tablet-delete-confirm.png` |
| T3 — Tablet · Move to dialog | `1188:8004` | `files-browsing-screenshots/T3-tablet-move-dialog.png` |
| T4 — Tablet · Move outcome | `1188:8016` | `files-browsing-screenshots/T4-tablet-move-outcome.png` |
| L1 — Landscape · Sort/filter | `1196:6461` | `files-browsing-screenshots/L1-landscape-sort-filter.png` |
| L2 — Landscape · Sort applied | `1196:6581` | `files-browsing-screenshots/L2-landscape-sort-applied.png` |
| L3 — Landscape · Download in flight | `1188:8559` | `files-browsing-screenshots/L3-landscape-download-in-flight.png` |
| L4 — Landscape · Download complete | `1188:8571` | `files-browsing-screenshots/L4-landscape-download-complete.png` |
| FolderTreeDrawer Master · Root | `2305:14223` | `ds-folder-tree-screenshots/01-master-root.png` |
| Tablet two-pane showcase | `2305:14279` | (showcase — not a screen state) |

---

## DS Atom Wiring Check

All DS atoms needed for this PR are on main:

| Atom | Shipped in | Status |
|---|---|---|
| `FoldioFolderTreeDrawer` | PR #75/#76 | ON MAIN — consume as-is |
| `FoldioFileItemRow` (landscape padding variant) | PR #81 | ON MAIN — verify landscape axis |
| `FoldioGridCard` | PR #81 | ON MAIN |
| `FoldioSortFilterSheet` family | PR #79 | ON MAIN |
| `FoldioDragOverlay` | PR #84 | ON MAIN |
| `FoldioSnackbar` content templates | PR #85 | ON MAIN |
| `DeviceConfiguration` / `currentDeviceConfiguration()` | PR #63 | ON MAIN |
| `FoldioNavigationRail` | PR #63 | ON MAIN |

**No additive DS surface changes are needed.** The `FoldioFolderTreeDrawer` API
(`FolderEntry`, `FolderTreeHeader`, `FolderTreeState`, `onFolderClick`,
`onCreateFolder`, `onBreadcrumbCrumbClick`) is exactly what the tablet rail consumer
requires. Presentation-dev consumes it directly.

One minor note: the `FolderTreeSkeletonRow` inside `FoldioFolderTreeDrawer` uses
`foldioShimmer()` (from PR #73 `Modifier.foldioShimmer()`). This is already on main.
No issue.
