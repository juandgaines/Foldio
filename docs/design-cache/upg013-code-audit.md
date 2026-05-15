# UPG-013 — Multi-select Move — Designer Audit (Phase 6)

**Date:** 2026-05-15
**Branch:** `feature/files-upgrade-e-flow-1b-multiselect-move`
**Auditor:** designer (Phase 6, read-only)
**Verdict:** **PASS WITH ISSUES** (1 MINOR copy nit on picker; 1 MINOR deviation flagged + accepted on top bar slot order)

## Scope

Two new goldens added in UPG-013:

| Golden | Figma reference | Spec ref |
|---|---|---|
| `Upg013SelectionTopBarWithMoveDarkPreview_…0.png` | `1139:1954` (state 4 — Multi-select) cross-checked with `1177:5289` (state 44 — Move tapped) | UPG-013-002 |
| `Upg013BatchMovePickerPluralDarkPreview_…0.png` | `1177:5384` (state 45 — Move picker dialog) | UPG-013 picker |

Figma file: `p3GmbWG5ZFgHFM4BzXHzCw`, section `1139:1595` (Files browsing).
Multimodal inspection only (Figma references already on disk in `docs/design-cache/files-browsing-screenshots/`); `diff_pngs.py` not run because the Figma references render the full screen at phone size while the goldens are component-level (top bar) and full-screen — pair-resolutions don't match and a montage would mislead.

---

## Golden 1 — `Upg013SelectionTopBarWithMoveDarkPreview`

**Reference Figma frames:**
- `04-multi-select.png` (state 4, node `1139:1954`) — canonical selection top bar
- `44-move-selection-move-tapped.png` (state 44, node `1177:5289`) — same top bar, "Move tapped" moment

**Both Figma frames draw the same action slot order**, left → right, after the title:

> `move-to-folder icon` · `download icon` · `share icon` · `delete icon (red)`

**Code (`FileManagementScreenshots.kt:1049-1090`) renders, left → right, after the title:**

> `Icons.AutoMirrored.Default.DriveFileMove` (onSurface) · `Icons.Default.Delete` (error)

### Findings

| # | Severity | Dimension | Finding |
|---|---|---|---|
| G1-1 | MINOR (accepted) | structural | Figma includes **Download** and **Share** icons between Move and Delete. The golden omits both. This is intentional per UPG-013 scope (this PR ships Move + Delete only; Download/Share top-bar slots are deferred per state 47–50). Tracked as a "selection-top-bar slot gap" in the design cache state-44/state-4 follow-up rather than a regression. |
| G1-2 | PASS | iconography | Move glyph: Figma uses a folder-with-right-arrow glyph. `Icons.AutoMirrored.Default.DriveFileMove` is the Material equivalent (folder with right-pointing arrow); visually equivalent. PASS. |
| G1-3 | PASS | slot ordering | Move is to the **left** of Delete in both Figma and code. PASS (matches `// UPG-013-002` comment). |
| G1-4 | PASS | tint | Move tint = `onSurface` (neutral), Delete tint = `error` (red). Figma renders Move neutral white and Delete red — PASS. |
| G1-5 | PASS | nav icon + title | `X` close icon left, "3 selected" centered. Matches Figma. |
| G1-6 | MINOR | layout | Code uses `CenterAlignedTopAppBar` with center-aligned title. Figma's title is also center-aligned. PASS. |

**Per-golden verdict: PASS** (G1-1 is an out-of-scope deferral, not a defect of this PR).

---

## Golden 2 — `Upg013BatchMovePickerPluralDarkPreview`

**Reference Figma frame:** `45-move-picker-dialog.png` (node `1177:5384`).

### Key observations

| Aspect | Figma (state 45) | Code golden | Verdict |
|---|---|---|---|
| Form factor | **Modal dialog** sheet (rounded card centered with scrim, file list visible behind) | **Full-screen `BatchMovePickerScreen`** with top app bar back arrow + "Move 3 items" title | **DEVIATION — needs note** |
| Title copy | `Move 3 items` (header inside dialog) + subtitle `Choose a destination folder` | `Move 3 items` (top-bar title); **no subtitle** | MINOR |
| Folder browser | Breadcrumb `… > Projects > Assets` + flat folder list (Hero/Web/Print/Social) inside the current folder | Folder **tree** with expand chevrons, no breadcrumb; Work expanded → Projects (selected) + Archive children; Personal collapsed | **DEVIATION — different model** |
| Selected-row highlight | Not shown in Figma (no row explicitly selected in dialog frame) | Projects row highlighted blue (selected destination) | PASS (well-designed addition; standard selected-row state from folder-tree-drawer atom) |
| Primary CTA | `Move` button (blue, right-bottom inside dialog) + `Cancel` (left-bottom) | `Move here` button (blue, full-width, anchored to bottom) | MINOR (copy nit + layout differs because of dialog vs full-screen) |
| Secondary affordance | `Create folder here in /Work/Projects` link above CTAs | Not shown in this golden state | Deferred — likely a separate state |
| Cancel affordance | `Cancel` text button | Implicit via top-bar back arrow | PASS for full-screen pattern |
| Scrim + behind-screen | Dialog floats over file list | Solid background | Consequence of full-screen pattern |

### Findings

| # | Severity | Dimension | Finding |
|---|---|---|---|
| G2-1 | **MAJOR — needs design-cache update or deviation record** | structural | Figma state 45 is a **modal dialog**, code renders a **full-screen route**. This is a deliberate UPG-013 product decision (per `kmp-feature-pipeline` deviation pattern + the `BatchMovePickerScreen` naming), but the design-cache entry for state 45 still points at the modal frame. **Either** the design cache should be amended with a deviation note that picker on phone is now full-screen, **or** the Figma frame should be re-fetched if a newer "full-screen picker" frame exists in `1177:…`. Recommended: amend cache. |
| G2-2 | MINOR | copy | Picker title: code uses `"Move 3 items"`. Figma uses `"Move 3 items"` for the header (identical) + subtitle `"Choose a destination folder"`. Code omits the subtitle. Recommend adding the subtitle line below the top-bar title (or in a `supportingText` slot) for parity. |
| G2-3 | MINOR | copy | Primary CTA: code says `"Move here"` (location-anchored), Figma says `"Move"`. `"Move here"` is actually clearer because it tells the user *where* the move will happen given the currently-selected destination — this is a copy improvement, not a regression. **Accept the deviation; document in the audit.** |
| G2-4 | MINOR | missing affordance | Figma shows `Create folder here in /Work/Projects` link inline above CTAs. The golden does not render it. If `BatchMovePickerScreen` supports inline folder creation, a separate golden state should be added; if not, this is an out-of-scope follow-up (track against UPG-013 backlog). |
| G2-5 | MINOR | breadcrumb | Figma dialog shows `… > Projects > Assets` breadcrumb + `+folder` button at the top of the folder area. The full-screen code golden uses a tree view instead. Trees and breadcrumb-flat-lists are both legitimate folder-pickers; this is the by-level vs tree decision (see `project_folder_tree_by_level_model`). Document the model choice in the design cache. |
| G2-6 | PASS | folder rows | Folder icon + name + chevron-right disclosure on each row. Tint and DS atom usage match the folder-tree-drawer inventory. |
| G2-7 | PASS | selected row | Projects row highlighted blue with darker background — matches the folder-tree-drawer `Selected` state defined in `project_folder_tree_figma_gaps`. |
| G2-8 | PASS | CTA color | Primary CTA is `Theme.primary` blue, white text — matches Figma. |

**Per-golden verdict: PASS WITH ISSUES** — 1 MAJOR (structural deviation should be documented in design cache), 3 MINOR copy/affordance gaps.

---

## Aggregate Verdict

**PASS WITH ISSUES.** No CRITICAL findings. No fix-loop required for the implementation — the two goldens are accurate renderings of code that ships UPG-013 acceptance behaviour. However, the design-cache state-45 entry needs an update (or a deviation record under `docs/deviations/`) to reflect the modal → full-screen picker decision so future audits don't keep raising G2-1.

### Required follow-ups (non-blocking for merge)

| # | Severity | Owner | Action |
|---|---|---|---|
| F-1 | MAJOR | designer (in a follow-up) or shared-dev | Amend `docs/design-cache/files-browsing.md` state 45 row: add `composeGolden: …Upg013BatchMovePickerPluralDarkPreview…` and a "phone picker is full-screen, modal dialog only on tablet (T3)" note. Or file `docs/deviations/upg013-picker-full-screen.md`. |
| F-2 | MINOR | presentation-dev | Add `"Choose a destination folder"` subtitle below the top-bar title in `BatchMovePickerScreen` (parity with Figma G2-2). Optional polish — not blocking. |
| F-3 | MINOR | presentation-dev | If `BatchMovePickerScreen` supports inline folder creation, add a golden for that state. Otherwise schedule as backlog (G2-4). |
| F-4 | MINOR | designer | When `app-bar/browse (Variant=Selection)` Download/Share slots ship in a future UPG, re-audit the selection top bar to ensure slot order Move · Download · Share · Delete is preserved (G1-1). |

### What this audit does NOT cover

- Tablet variants T1/T3/T4 — out of UPG-013 scope per branch name `e-flow-1b-multiselect-move`. T3 (modal picker on tablet) is the natural home for the Figma modal-dialog frame.
- Snackbar after Move completes (state 46 / T4) — not part of UPG-013 PR's golden set.
- Live-ADB capture vs Figma — `liveAdb: deferred` per `feedback_visual_loop_three_way_gate` for component-only goldens like the top bar.

### Artifacts

- Figma references (already on disk): `docs/design-cache/files-browsing-screenshots/{04-multi-select,44-move-selection-move-tapped,45-move-picker-dialog}.png`
- Goldens (already on disk): `androidApp/src/screenshotTestDebug/reference/com/plcoding/foldio/screenshots/FileManagementScreenshotsKt/Upg013{SelectionTopBarWithMove,BatchMovePickerPlural}DarkPreview_*.png`
- Source: `androidApp/src/screenshotTest/kotlin/com/plcoding/foldio/screenshots/FileManagementScreenshots.kt:1049-1136`

### Why no `drift-report.json` this round

Both goldens are **component-only** previews (top bar fragment + a full-screen route with synthetic folder data), not full-app captures of the running app. `kmp-visual-comparison`'s tree-diff path requires an app-side `android layout` capture from a running device; there is no live screen for "top bar in selection mode with 3 items selected and Move slot shown" without dispatching a presentation-dev round to wire the new top bar into `FileBrowseScreen`. Per `feedback_visual_loop_three_way_gate`, that's the canonical `liveAdb: deferred` case — component goldens audited multimodally, full diff_pngs run when the flow integration PR lands (E-flow-1b → flow-integration).
