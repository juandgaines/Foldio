# UPG-011 — Phase 6 Designer Audit

**Branch:** `feature/files-upgrade-e-flow-3-tablet-landscape-adaptive`
**HEAD:** `88706e1`
**Audit date:** 2026-05-14
**Auditor:** designer (multimodal-fallback path — no bash, no live ADB)
**Drift report:** `/tmp/visual-comparison/upg011/drift-report.json` (schemaVersion 2)

## Method

- Compared 4 new goldens at `androidApp/src/screenshotTestDebug/reference/.../FileManagementScreenshotsKt/Upg011*.png` against cached Figma PNGs at `docs/design-cache/files-browsing-screenshots/`.
- Phase 4b multimodal fallback used in lieu of `diff_pngs.py` (shell unavailable in this designer session). Findings are structural and visual judgments from side-by-side reads, not pixel deltas.
- `liveAdb: deferred` for all tablet states (require WindowSizeClass=EXPANDED, no tablet emulator available). Phone-landscape ADB capture also deferred (no emulator attached).

## Verdict — PASS WITH ISSUES

**Merge UPG-011 as shipped.** The two CRITICAL findings are SPEC↔FIGMA disagreements where the implementation correctly follows Figma and the spec text needs to be revised. No code change is required to land this PR. Open follow-up issues for:

1. Correct UPG-011-023 (selection-mode top bar scope) and UPG-011-028 (snackbar width) spec language against Figma.
2. Verify App-shell NavigationRail rendering on a tablet emulator at runtime (golden scope intentionally excludes App-level chrome).
3. Add landscape L1–L4 goldens + tablet sort-filter-sheet golden in a Phase E polish PR.
4. Add a populated/breadcrumb-on tablet two-pane golden in a polish PR (current empty-state golden does not exercise breadcrumb).

## Per-state severity table

| State | Figma | Golden | Severity | Verdict |
|---|---|---|---|---|
| 10 — Tablet Two-Pane · List | `1141:2367` | `Upg011TwoPaneEmptyDarkPreview` | MAJOR (App-rail coverage) + MINOR (breadcrumb sample) | PASS with coverage gap |
| 10/12 — Rail Selected · Documents drilled | `1141:2367` (gap convention) | `Upg011TwoPaneRailSelectedDarkPreview` | MINOR (passes) | PASS |
| T1 — Tablet · Multi-select | `1196:5908` | `Upg011TwoPaneSelectionModeDarkPreview` | CRITICAL (spec text wrong, code correct) + MINOR (interim Delete-only chrome per DEV-E1-001) | PASS — spec to revise |
| T4 — Tablet · Move outcome snackbar | `1188:8016` | (no golden — Figma reference only) | CRITICAL (spec text wrong about full-width, code correct) | PASS — spec to revise |
| 9 — Phone Landscape · List | `1141:2283` | `Upg011PhoneLandscapeSinglePaneDarkPreview` | MAJOR (App-rail coverage) | PASS with coverage gap |
| L1–L4 — Phone-landscape variants | various | none | MINOR (coverage gap) | Future PR |
| Sort-filter sheet on EXPANDED | n/a (Figma gap) | none | MINOR (coverage gap) | Future PR |
| UPG-011-029 cross-pane drag | static rail in Figma | n/a | n/a | PASS — deferral aligns with Figma |

## CRITICAL findings — spec must be revised

### UPG011-AUDIT-002 — UPG-011-023 selection-mode top bar scope

**Spec text:** "the top-bar selection chrome (item count + Close + Delete) spans the FULL screen width including the rail region."

**Figma T1 (`1196:5908`):** selection-mode chrome is scoped to the CONTENT PANE only. The FolderTreeDrawer "Folders" header and NavRail items remain visible above it.

**Golden:** matches Figma (content-pane scoped). Code is correct.

**Action:** Update UPG-011-023 to: *"In selection mode, the content pane's top bar swaps to selection chrome (Close + count + actions). The FoldioFolderTreeDrawer rail header (Folders + Create-folder icon) remains visible and unchanged. The rail is NOT obscured by the selection top bar."* Owner: spec-analyzer on next replan. Not blocking for UPG-011 merge.

### UPG011-AUDIT-003 — UPG-011-028 snackbar width

**Spec text:** "the Move outcome FoldioSnackbar renders at the bottom of the screen. The snackbar spans the full screen width (not just the content pane)."

**Figma T4 (`1188:8016`):** snackbar is centered horizontally **within the content pane only**. It does not extend across the FolderTreeDrawer or the NavigationRail.

**Implementation:** presentation-dev kept the snackbar content-pane-scoped (status quo). Matches Figma.

**Action:** Update UPG-011-028 to: *"the Move outcome FoldioSnackbar renders at the bottom of the CONTENT pane only. The snackbar does NOT extend across the rail; it stays scoped to the content pane width."* Owner: spec-analyzer on next replan. Resolves the UPG-011-028 ambiguity from the dispatch. Not blocking for UPG-011 merge.

## MAJOR findings — coverage scope clarifications

### UPG011-AUDIT-001 — NavigationRail absent from tablet two-pane goldens

Figma states 10/11/T1/T2/T3/T4 all show three persistent vertical regions on tablet:

1. **FoldioNavigationRail** (Home/Files/Recents/Sync/Settings, ≈96dp) at the far start
2. **FoldioFolderTreeDrawer** at 280dp
3. **Content pane** filling the remainder

The Upg011TwoPaneScaffold preview helper composes only #2 + #3. The NavigationRail (#1) lives at the App.kt shell level and is correctly **not** in the FileBrowserScreen scope per UPG-011-008's wording: *"The drawer is not part of the nav-rail; it is inside the NavHost boundary."* So this is a **scope-of-golden** finding, not a structural defect.

**Required runtime verification:** Run the app on a tablet emulator (or use `android screen capture` once one is available) to confirm App.kt's wide-screen branch renders all three regions in correct order: NavRail | FolderTreeDrawer | content.

### UPG011-AUDIT-005 — Empty-state golden misses breadcrumb

Figma state 10 always shows a breadcrumb chip (`... > Projects > Assets`) because the user has navigated into a folder. The Upg011TwoPaneEmptyDarkPreview golden has `state.currentFolder = null` + empty paging data, so no breadcrumb renders. The golden is correct for its scope, but it does not exercise the breadcrumb code path on tablet two-pane. Suggest adding `Upg011TwoPaneNavigatedDarkPreview` in a polish PR.

### UPG011-AUDIT-006 — Phone-landscape NavigationRail also absent from golden

Same root cause as AUDIT-001. Figma state 9 (`1141:2283`) shows a NavigationRail on the left because `DeviceConfiguration.isWideScreen = true` for MOBILE_LANDSCAPE. The golden scopes FileBrowserScreen only. Verify at runtime that App.kt renders the NavRail in phone-landscape.

## MINOR findings — visual measurements & coverage gaps

- **AUDIT-004:** Rail outer width is 292dp (280dp panel + 12dp horizontal padding) vs the spec's 280dp. The panel itself is 280dp per spec; the 12dp breathing space is a deliberate consumer choice. Recommend documenting in `ds-folder-tree.md`.
- **AUDIT-007:** Selection-mode top bar shows only Close + Delete; Figma T1 shows Close + Move + Download + Share + Delete. Acceptable per active deviation DEV-E1-001 — E-flow-2 restores the missing affordances via FoldioItemActionsSheet multi-select Kind.
- **AUDIT-008/009/010:** PASS — rail header (Folders + folder-plus icon), selected-row primary tint, and 1dp `outlineVariant` divider all match Figma.
- **AUDIT-011:** No phone-landscape goldens for L1 (sort-filter sheet) / L2 (sort applied) / L3 (download in flight) / L4 (download complete snackbar). Spec only requires one landscape golden — extras are future polish.
- **AUDIT-012:** No tablet golden for sort-filter sheet behavior on EXPANDED width (RR-05 risk unverified). Add Upg011TwoPaneSortFilterSheetDarkPreview in a follow-up PR; cap sheetMaxWidth to content-pane width if the sheet stretches across the rail.
- **AUDIT-013:** Cross-pane drag (UPG-011-029) DEFERRED is correctly aligned with Figma — no rail-row hover treatment exists in any Figma variant, so no visual acknowledgment is missing.

## Specific dispatch checks

| Check | Finding |
|---|---|
| Rail width 280dp | Panel is 280dp (matches). Outer Box is 292dp (12dp horizontal breathing room). MINOR. |
| 1dp `outlineVariant` divider | PASS — verified in both two-pane goldens. |
| Rail header / "Create folder" affordance | PASS — `Folders` text + primary-tinted folder-plus icon matches Figma. |
| Selection-mode top bar spans both panes? | **NO — content-pane scoped per Figma; spec UPG-011-023 text contradicts Figma.** Code is correct (matches Figma). |
| Sort-filter sheet full-width on EXPANDED? | **UNKNOWN — no tablet golden recorded.** Flag as coverage gap. |
| Cross-pane drag rail acknowledgment? | NONE in Figma — UPG-011-029 deferral correct. |
| Snackbar width in two-pane (UPG-011-028) | **CONTENT-PANE-SCOPED per Figma T4.** Spec text wrong about "full screen width". Implementation correct as status-quo. |

## Artifacts

- `/tmp/visual-comparison/upg011/drift-report.json` — structured findings (schemaVersion 2)
- This file — narrative summary

## Fix-loop required?

**No.** Both CRITICALs are spec-text corrections, not code defects. The UPG-011 PR can merge as-is. Open follow-up issues per the verdict.
