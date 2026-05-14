# Files Browsing — Design Cache

**Date:** 2026-05-14 (Phase C update — full 58-state enumeration resolved)
**Figma file key:** `p3GmbWG5ZFgHFM4BzXHzCw`
**Feature node:** `1139:1595` — `Browse — v2 · Screens rebuilt with new DS components`
**Deep link:** https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1139-1595
**Spec:** `docs/spec-sections/002-file-folder-management-spec.md`
**Screenshot directory:** `docs/design-cache/files-browsing-screenshots/` (see `_README.md` for download manifest)

## Cache Status: FRESH — all 58 states enumerated and screenshotted

---

## Mode + DS notices (read first)

- **Dark-only this iteration.** Light variants descoped — do not block on them. Reuse `ColorScheme.extended.*` tokens.
- **DS source-of-truth.** Component shapes/dimensions/tokens come from `docs/design-cache/ds-components-inventory.md`. Where a screen mock here disagrees with the inventory, **the inventory wins**. This file references DS atoms by name + Figma node ID; it does not redefine them.
- **Re-fetch every Phase E session.** Phase E presentation-dev re-runs `mcp__figma__get_metadata` against `1139:1595` and verifies each state's DS-atom dependency before touching code.

---

## State enumeration — RESOLVED

Enumerated 2026-05-14 via `mcp__figma__get_metadata` + `jq` + regex on the orchestrator session. See `/tmp/files-state-ids.md` for the canonical mapping (50 sequential phone-portrait states + 4 tablet variants T1–T4 + 4 landscape variants L1–L4 = **58 states total**).

The 2026-05-13 dispatch was blocked by metadata-size limits in the designer session (see `feedback_section_metadata_too_large`); the orchestrator unblocked it from a Bash-equipped session, slicing the 107k-char single-line JSON with `jq` then regex-extracting `screen · N · …` wrapper frames. State labels in the table below come directly from the canonical list — previous designer-invented labels (e.g. "Selection summary mini-bar", "File details / Info bottom sheet") were guesses and have been retired where they had no canonical counterpart.

---

## State matrix (58 states)

Columns:

- **#** — canonical index from `/tmp/files-state-ids.md`
- **State** — canonical Figma label
- **Node** — Figma node ID inside `1139:1595`
- **DS atom dependency** — atom(s) composing this state
- **Status** — `IN-CODE` / `DRIFT:<atom>` / `NEW-ATOM:<atom>`
- **Screenshot** — relative path in `files-browsing-screenshots/`

### Phone Portrait — base set (states 1–8)

| # | State | Node | DS atom dependency | Status | Screenshot |
|---|---|---|---|---|---|
| 1 | List View | `1139:1601` | `app-bar/browse`, `breadcrumb`, `sort-filter-summary`, `file-list-item·v2`, `fab`, `nav/BottomBar` | `DRIFT:file-list-item·v2`, `NEW-ATOM:sort-filter-summary` | `01-list-view.png` |
| 2 | Grid View | `1139:1727` | `app-bar/browse`, `breadcrumb`, `sort-filter-summary`, `grid-card`, `fab`, `nav/BottomBar` | `NEW-ATOM:grid-card`, `NEW-ATOM:sort-filter-summary` | `02-grid-view.png` |
| 3 | Context Menu (file) | `1139:1847` | `file-list-item·v2`, `item-actions-sheet (Kind=File)`, scrim | `NEW-ATOM:item-actions-sheet` | `03-context-menu.png` |
| 4 | Multi-select | `1139:1954` | `app-bar/browse (Variant=Selection)`, `file-list-item·v2 (Selection=On / Unchecked)` | `DRIFT:app-bar/browse`, `DRIFT:file-list-item·v2` | `04-multi-select.png` |
| 5 | Empty State | `1139:2064` | `empty-state (Scenario=EmptyFolder)`, `fab`, `nav/BottomBar` | `IN-CODE` (golden recorded) | `05-empty-state.png` |
| 6 | Error State | `1140:2051` | `empty-state (Scenario=Error)` or dedicated error illustration, retry CTA | `?` — verify `empty-state` Error scenario coverage in inventory | `06-error-state.png` |
| 7 | Rename (Dialog) | `1140:2125` | `rename-dialog (State=Default)`, scrim | `NEW-ATOM:rename-dialog` (DS promotion) | `07-rename-dialog.png` |
| 8 | Breadcrumb Dropdown | `1140:2225` | `breadcrumb (State=Expanded)` | `DRIFT:breadcrumb` (Expanded state missing in code) | `08-breadcrumb-dropdown.png` |

### Phone Landscape (state 9)

| # | State | Node | DS atom dependency | Status | Screenshot |
|---|---|---|---|---|---|
| 9 | List View (Landscape) | `1141:2283` | `app-bar/browse`, `file-list-item·v2`, `nav/BottomBar` (landscape inset) | `IN-CODE` for BottomBar layer; `DRIFT:file-list-item·v2` (landscape padding variant) | `09-list-landscape.png` |

### Tablet two-pane (states 10–11)

| # | State | Node | DS atom dependency | Status | Screenshot |
|---|---|---|---|---|---|
| 10 | Tablet Two-Pane · List View | `1141:2367` | `nav/Rail`, `folder-tree-drawer (Master, persistent)`, `app-bar/browse`, `file-list-item·v2` | `NEW-ATOM:nav/Rail`, `NEW-ATOM:folder-tree-drawer` (Phase B) | `10-tablet-two-pane-list.png` |
| 11 | Tablet Two-Pane · Grid View | `1141:2512` | `nav/Rail`, `folder-tree-drawer`, `app-bar/browse`, `grid-card` | `NEW-ATOM:nav/Rail`, `NEW-ATOM:folder-tree-drawer`, `NEW-ATOM:grid-card` | `11-tablet-two-pane-grid.png` |

### Folder context + rename error/saving (states 12–14)

| # | State | Node | DS atom dependency | Status | Screenshot |
|---|---|---|---|---|---|
| 12 | Folder Context Menu | `1157:2590` | `item-actions-sheet (Kind=Folder)`, scrim | `NEW-ATOM:item-actions-sheet` (Folder variant) | `12-folder-context-menu.png` |
| 13 | Rename · Error | `1157:2680` | `rename-dialog (State=Error)`, scrim | `NEW-ATOM:rename-dialog` (Error state) | `13-rename-error.png` |
| 14 | Rename · Saving | `1157:2773` | `rename-dialog (State=Saving)`, scrim, inline spinner | `NEW-ATOM:rename-dialog` (Saving state) | `14-rename-saving.png` |

### Sort, filter, pagination, refresh (states 15–20)

| # | State | Node | DS atom dependency | Status | Screenshot |
|---|---|---|---|---|---|
| 15 | Sort & Filter | `1157:2867` | `sort-filter-sheet`, `sort-chips`, `sort-direction-toggle`, `filter-checkboxes`, `radio-options` | `NEW-ATOM:sort-filter-sheet` (+ 4 child atoms) | `15-sort-filter.png` |
| 16 | Pagination · Loading | `1157:2977` | `pagination-footer (State=Loading)`, `file-list-item·v2` | `NEW-ATOM:pagination-footer` | `16-pagination-loading.png` |
| 17 | Pull-to-refresh · Refreshing | `1164:4859` | `pull-to-refresh (State=Refreshing)`, spinner pinned | `NEW-ATOM:pull-to-refresh` | `17-pull-refresh-refreshing.png` |
| 18 | Pagination · Idle | `1160:3112` | `pagination-footer (State=Idle)` | `NEW-ATOM:pagination-footer` | `18-pagination-idle.png` |
| 19 | Pagination · End | `1160:3233` | `pagination-footer (State=End)` | `NEW-ATOM:pagination-footer` | `19-pagination-end.png` |
| 20 | Pull-to-refresh · Pulling | `1160:3353` | `pull-to-refresh (State=Pulling)` | `NEW-ATOM:pull-to-refresh` | `20-pull-refresh-pulling.png` |

### Selection mode + collisions + partial errors + sort applied (states 21–24)

| # | State | Node | DS atom dependency | Status | Screenshot |
|---|---|---|---|---|---|
| 21 | Grid · Selection mode | `1160:3452` | `grid-card (Selection=On)`, `app-bar/browse (Variant=Selection)` | `NEW-ATOM:grid-card`, `DRIFT:app-bar/browse` | `21-grid-selection-mode.png` |
| 22 | Name Collision Dialog | `1160:3546` | `name-collision-dialog` | `NEW-ATOM:name-collision-dialog` (DS promotion) | `22-name-collision-dialog.png` |
| 23 | Partial Error Row | `1164:4012` | `file-list-item·v2 (Sync=Error)` + `?` chip | `DRIFT:file-list-item·v2` (Error state + `?` chip affordance) | `23-partial-error-row.png` |
| 24 | Sort Applied | `1164:4027` | `app-bar/browse`, `sort-filter-summary (State=Applied)`, `file-list-item·v2` | `NEW-ATOM:sort-filter-summary` (Applied state) | `24-sort-applied.png` |

### Skeletons + download states + folder sync badges (states 25–28)

| # | State | Node | DS atom dependency | Status | Screenshot |
|---|---|---|---|---|---|
| 25 | Skeleton · List | `1166:3747` | `skeleton (Kind=ListRow)` × N | `NEW-ATOM:skeleton` | `25-skeleton-list.png` |
| 26 | Skeleton · Grid | `1166:3841` | `skeleton (Kind=GridTile)` × N | `NEW-ATOM:skeleton` | `26-skeleton-grid.png` |
| 27 | Download States | `1166:3917` | `file-list-item·v2 (Sync=Available/Downloading/etc.)` + `sync-badge` | `DRIFT:file-list-item·v2`, `DRIFT:sync-badge` (12 declared, code covers ≤7) | `27-download-states.png` |
| 28 | Folder Sync Badges | `1166:4028` | `file-list-item·v2 (Kind=Folder)` + `sync-badge (Sync=Syncing/Synced/Offline/Error)` | `DRIFT:sync-badge` | `28-folder-sync-badges.png` |

### Flow · select / delete / undo (states 29–31)

| # | State | Node | DS atom dependency | Status | Screenshot |
|---|---|---|---|---|---|
| 29 | Flow · Select | `1166:4096` | `file-list-item·v2 (Selection=On)`, `app-bar/browse (Variant=Selection)` | `DRIFT:app-bar/browse`, `DRIFT:file-list-item·v2` (Selection axis) | `29-flow-select.png` |
| 30 | Flow · Delete confirm | `1166:4189` | `dialog (Kind=Destructive, Layout=Horizontal)` | `IN-CODE` (FoldioDialog) — verify multi-item template | `30-flow-delete-confirm.png` |
| 31 | Flow · Undo snackbar | `1166:4289` | `snackbar (Kind=Move)` with Undo action | `DRIFT:snackbar` (verify action-slot) | `31-flow-undo-snackbar.png` |

### Flow · upload + collision + kept both (states 32–34)

| # | State | Node | DS atom dependency | Status | Screenshot |
|---|---|---|---|---|---|
| 32 | Flow · Upload starting | `1167:4273` | `file-list-item·v2 (Sync=Uploading)`, `progress-bar` | `DRIFT:file-list-item·v2` (Uploading), `NEW-ATOM:progress-bar` (DS wrapper) | `32-flow-upload-starting.png` |
| 33 | Flow · Collision dialog | `1167:4361` | `name-collision-dialog` (within upload flow) | `NEW-ATOM:name-collision-dialog` | `33-flow-collision-dialog.png` |
| 34 | Flow · Kept both · snackbar | `1167:4451` | `snackbar (Kind=Success)` with "Kept both" copy | `DRIFT:snackbar` (Kept-both variant copy) | `34-flow-kept-both-snackbar.png` |

### Drag-to-move (states 35–38)

| # | State | Node | DS atom dependency | Status | Screenshot |
|---|---|---|---|---|---|
| 35 | Drag · Pickup | `1167:4549` | `file-list-item·v2 (Drag=Pickup)` | `DRIFT:file-list-item·v2` (Drag axis) | `35-drag-pickup.png` |
| 36 | Drag · Valid target hover | `1167:4648` | `file-list-item·v2 (Drag=DropValid)` | `DRIFT:file-list-item·v2` (Drag axis) | `36-drag-valid-target.png` |
| 37 | Drag · Invalid target | `1167:4740` | `file-list-item·v2 (Drag=DropInvalid)` | `DRIFT:file-list-item·v2` (Drag axis) | `37-drag-invalid-target.png` |
| 38 | Drag · Dropped · snackbar | `1167:4832` | `snackbar (Kind=Move)` post-drop + `FoldioDragOverlay` (during drag) | `DRIFT:snackbar`, `NEW-ATOM:FoldioDragOverlay` (likely undrawn at DS-atom level; flag) | `38-drag-dropped-snackbar.png` |

### Multi-file delete + bulk partial (states 39–40)

| # | State | Node | DS atom dependency | Status | Screenshot |
|---|---|---|---|---|---|
| 39 | Multi-file Delete confirm | `1173:4818` | `dialog (Kind=Destructive)` with multi-item count | `IN-CODE` (FoldioDialog) — verify body-count template | `39-multi-file-delete-confirm.png` |
| 40 | Bulk partial · outcome | `1173:4930` | `snackbar (Kind=BulkPartial)` with Retry action | `DRIFT:snackbar` (BulkPartial — verify code) | `40-bulk-partial-outcome.png` |

### Copy / paste (states 41–43)

| # | State | Node | DS atom dependency | Status | Screenshot |
|---|---|---|---|---|---|
| 41 | Copy · Context menu | `1173:5028` | `item-actions-sheet (Kind=File/Folder)` with Copy row | `NEW-ATOM:item-actions-sheet` | `41-copy-context-menu.png` |
| 42 | Copy · Clipboard at destination | `1173:5131` | `folder-tree-drawer (Mode=Paste)` + paste-target hint chip | `NEW-ATOM:folder-tree-drawer` (Paste mode) | `42-copy-clipboard-destination.png` |
| 43 | Copy · Pasted · snackbar | `1173:5218` | `snackbar (Kind=Success)` | `DRIFT:snackbar` (Success variant) | `43-copy-pasted-snackbar.png` |

### Move flow (states 44–46)

| # | State | Node | DS atom dependency | Status | Screenshot |
|---|---|---|---|---|---|
| 44 | Move · Selection · Move tapped | `1177:5289` | `item-actions-sheet`, then open `folder-tree-drawer (Mode=Move)` | `NEW-ATOM:folder-tree-drawer` (Phase B) | `44-move-selection-move-tapped.png` |
| 45 | Move · Picker dialog | `1177:5384` | `folder-tree-drawer (Mode=Move, State=Default)` | `NEW-ATOM:folder-tree-drawer` (Phase B) | `45-move-picker-dialog.png` |
| 46 | Move · Outcome snackbar | `1177:5517` | `snackbar (Kind=Move)` | `DRIFT:snackbar` (Move variant) | `46-move-outcome-snackbar.png` |

### Download flow (states 47–50)

| # | State | Node | DS atom dependency | Status | Screenshot |
|---|---|---|---|---|---|
| 47 | Download · Available · Context menu | `1180:5554` | `item-actions-sheet (Kind=File)` with Download row | `NEW-ATOM:item-actions-sheet` | `47-download-context-menu.png` |
| 48 | Download · In flight | `1180:5663` | `file-list-item·v2 (Sync=Downloading/DownloadQueued)`, `progress-bar` | `DRIFT:file-list-item·v2` (Downloading + DownloadQueued), `NEW-ATOM:progress-bar` | `48-download-in-flight.png` |
| 49 | Download · Complete · snackbar | `1180:5761` | `snackbar (Kind=Success)` with "Open" action | `DRIFT:snackbar` (Success + action-slot) | `49-download-complete-snackbar.png` |
| 50 | Download · Failed · Retry snackbar | `1180:5864` | `snackbar (Kind=Error)` with Retry, `file-list-item·v2 (Sync=DownloadFailed)` | `DRIFT:snackbar`, `DRIFT:file-list-item·v2` (DownloadFailed) | `50-download-failed-retry.png` |

### Tablet variants (T1–T4)

| # | State | Node | DS atom dependency | Status | Screenshot |
|---|---|---|---|---|---|
| T1 | Tablet · Multi-select | `1196:5908` | `nav/Rail`, `folder-tree-drawer (Master)`, `app-bar/browse (Variant=Selection)`, `file-list-item·v2 (Selection=On)` | `NEW-ATOM:nav/Rail`, `NEW-ATOM:folder-tree-drawer`, `DRIFT:app-bar/browse` | `T1-tablet-multi-select.png` |
| T2 | Tablet · Delete confirm (3 files) | `1196:6046` | `dialog (Kind=Destructive)` over two-pane scaffold | `IN-CODE` (FoldioDialog) — verify tablet width | `T2-tablet-delete-confirm.png` |
| T3 | Tablet · Move to dialog | `1188:8004` | `folder-tree-drawer (in dialog over two-pane)` | `NEW-ATOM:folder-tree-drawer` | `T3-tablet-move-dialog.png` |
| T4 | Tablet · Move outcome | `1188:8016` | `snackbar (Kind=Move)` over two-pane | `DRIFT:snackbar` (Move variant) | `T4-tablet-move-outcome.png` |

### Landscape variants (L1–L4)

| # | State | Node | DS atom dependency | Status | Screenshot |
|---|---|---|---|---|---|
| L1 | Landscape · Sort/filter | `1196:6461` | `sort-filter-sheet` over landscape body | `NEW-ATOM:sort-filter-sheet` | `L1-landscape-sort-filter.png` |
| L2 | Landscape · Sort applied | `1196:6581` | `sort-filter-summary (State=Applied)` over landscape body | `NEW-ATOM:sort-filter-summary` | `L2-landscape-sort-applied.png` |
| L3 | Landscape · Download in flight | `1188:8559` | `file-list-item·v2 (Sync=Downloading)` + `progress-bar` in landscape | `DRIFT:file-list-item·v2`, `NEW-ATOM:progress-bar` | `L3-landscape-download-in-flight.png` |
| L4 | Landscape · Download complete | `1188:8571` | `snackbar (Kind=Success)` over landscape body | `DRIFT:snackbar` (Success variant) | `L4-landscape-download-complete.png` |

---

## Total: 58 states tracked. 58 with resolved node IDs (100%). 58 screenshot URLs captured 2026-05-14 (see Provenance).

---

## goldens

Naming bridge per `kmp-visual-comparison` SKILL.md Phase 1. All `composeGolden: null` unless explicitly listed — Phase E records goldens per DS-atom PR as each ships.

```yaml
goldens:
  - state: "List View"
    figmaNode: "1139:1601"
    figmaScreenshot: "docs/design-cache/files-browsing-screenshots/01-list-view.png"
    composeGolden: null
  - state: "Grid View"
    figmaNode: "1139:1727"
    figmaScreenshot: "docs/design-cache/files-browsing-screenshots/02-grid-view.png"
    composeGolden: null
  - state: "Context Menu (file)"
    figmaNode: "1139:1847"
    figmaScreenshot: "docs/design-cache/files-browsing-screenshots/03-context-menu.png"
    composeGolden: null
  - state: "Multi-select"
    figmaNode: "1139:1954"
    figmaScreenshot: "docs/design-cache/files-browsing-screenshots/04-multi-select.png"
    composeGolden: null
  - state: "Empty State"
    figmaNode: "1139:2064"
    figmaScreenshot: "docs/design-cache/files-browsing-screenshots/05-empty-state.png"
    composeGolden: "androidApp/src/screenshotTestDebug/reference/com/plcoding/foldio/screenshots/FileManagementScreenshotsKt/FileBrowserEmptyDarkPreview_FileBrowser - Empty - Dark_52f27971_0.png"
  - state: "Error State"
    figmaNode: "1140:2051"
    figmaScreenshot: "docs/design-cache/files-browsing-screenshots/06-error-state.png"
    composeGolden: null
  - state: "Rename (Dialog)"
    figmaNode: "1140:2125"
    figmaScreenshot: "docs/design-cache/files-browsing-screenshots/07-rename-dialog.png"
    composeGolden: null
  - state: "Breadcrumb Dropdown"
    figmaNode: "1140:2225"
    figmaScreenshot: "docs/design-cache/files-browsing-screenshots/08-breadcrumb-dropdown.png"
    composeGolden: null
  - state: "List View (Landscape)"
    figmaNode: "1141:2283"
    figmaScreenshot: "docs/design-cache/files-browsing-screenshots/09-list-landscape.png"
    composeGolden: null
  - state: "Tablet Two-Pane · List View"
    figmaNode: "1141:2367"
    figmaScreenshot: "docs/design-cache/files-browsing-screenshots/10-tablet-two-pane-list.png"
    composeGolden: null
  - state: "Tablet Two-Pane · Grid View"
    figmaNode: "1141:2512"
    figmaScreenshot: "docs/design-cache/files-browsing-screenshots/11-tablet-two-pane-grid.png"
    composeGolden: null
  - state: "Folder Context Menu"
    figmaNode: "1157:2590"
    figmaScreenshot: "docs/design-cache/files-browsing-screenshots/12-folder-context-menu.png"
    composeGolden: null
  - state: "Rename · Error"
    figmaNode: "1157:2680"
    figmaScreenshot: "docs/design-cache/files-browsing-screenshots/13-rename-error.png"
    composeGolden: null
  - state: "Rename · Saving"
    figmaNode: "1157:2773"
    figmaScreenshot: "docs/design-cache/files-browsing-screenshots/14-rename-saving.png"
    composeGolden: null
  - state: "Sort & Filter"
    figmaNode: "1157:2867"
    figmaScreenshot: "docs/design-cache/files-browsing-screenshots/15-sort-filter.png"
    composeGolden: null
  - state: "Pagination · Loading"
    figmaNode: "1157:2977"
    figmaScreenshot: "docs/design-cache/files-browsing-screenshots/16-pagination-loading.png"
    composeGolden: null
  - state: "Pull-to-refresh · Refreshing"
    figmaNode: "1164:4859"
    figmaScreenshot: "docs/design-cache/files-browsing-screenshots/17-pull-refresh-refreshing.png"
    composeGolden: null
  - state: "Pagination · Idle"
    figmaNode: "1160:3112"
    figmaScreenshot: "docs/design-cache/files-browsing-screenshots/18-pagination-idle.png"
    composeGolden: null
  - state: "Pagination · End"
    figmaNode: "1160:3233"
    figmaScreenshot: "docs/design-cache/files-browsing-screenshots/19-pagination-end.png"
    composeGolden: null
  - state: "Pull-to-refresh · Pulling"
    figmaNode: "1160:3353"
    figmaScreenshot: "docs/design-cache/files-browsing-screenshots/20-pull-refresh-pulling.png"
    composeGolden: null
  - state: "Grid · Selection mode"
    figmaNode: "1160:3452"
    figmaScreenshot: "docs/design-cache/files-browsing-screenshots/21-grid-selection-mode.png"
    composeGolden: null
  - state: "Name Collision Dialog"
    figmaNode: "1160:3546"
    figmaScreenshot: "docs/design-cache/files-browsing-screenshots/22-name-collision-dialog.png"
    composeGolden: null
  - state: "Partial Error Row"
    figmaNode: "1164:4012"
    figmaScreenshot: "docs/design-cache/files-browsing-screenshots/23-partial-error-row.png"
    composeGolden: null
  - state: "Sort Applied"
    figmaNode: "1164:4027"
    figmaScreenshot: "docs/design-cache/files-browsing-screenshots/24-sort-applied.png"
    composeGolden: null
  - state: "Skeleton · List"
    figmaNode: "1166:3747"
    figmaScreenshot: "docs/design-cache/files-browsing-screenshots/25-skeleton-list.png"
    composeGolden: null
  - state: "Skeleton · Grid"
    figmaNode: "1166:3841"
    figmaScreenshot: "docs/design-cache/files-browsing-screenshots/26-skeleton-grid.png"
    composeGolden: null
  - state: "Download States"
    figmaNode: "1166:3917"
    figmaScreenshot: "docs/design-cache/files-browsing-screenshots/27-download-states.png"
    composeGolden: null
  - state: "Folder Sync Badges"
    figmaNode: "1166:4028"
    figmaScreenshot: "docs/design-cache/files-browsing-screenshots/28-folder-sync-badges.png"
    composeGolden: null
  - state: "Flow · Select"
    figmaNode: "1166:4096"
    figmaScreenshot: "docs/design-cache/files-browsing-screenshots/29-flow-select.png"
    composeGolden: null
  - state: "Flow · Delete confirm"
    figmaNode: "1166:4189"
    figmaScreenshot: "docs/design-cache/files-browsing-screenshots/30-flow-delete-confirm.png"
    composeGolden: null
  - state: "Flow · Undo snackbar"
    figmaNode: "1166:4289"
    figmaScreenshot: "docs/design-cache/files-browsing-screenshots/31-flow-undo-snackbar.png"
    composeGolden: null
  - state: "Flow · Upload starting"
    figmaNode: "1167:4273"
    figmaScreenshot: "docs/design-cache/files-browsing-screenshots/32-flow-upload-starting.png"
    composeGolden: null
  - state: "Flow · Collision dialog"
    figmaNode: "1167:4361"
    figmaScreenshot: "docs/design-cache/files-browsing-screenshots/33-flow-collision-dialog.png"
    composeGolden: null
  - state: "Flow · Kept both · snackbar"
    figmaNode: "1167:4451"
    figmaScreenshot: "docs/design-cache/files-browsing-screenshots/34-flow-kept-both-snackbar.png"
    composeGolden: null
  - state: "Drag · Pickup"
    figmaNode: "1167:4549"
    figmaScreenshot: "docs/design-cache/files-browsing-screenshots/35-drag-pickup.png"
    composeGolden: null
  - state: "Drag · Valid target hover"
    figmaNode: "1167:4648"
    figmaScreenshot: "docs/design-cache/files-browsing-screenshots/36-drag-valid-target.png"
    composeGolden: null
  - state: "Drag · Invalid target"
    figmaNode: "1167:4740"
    figmaScreenshot: "docs/design-cache/files-browsing-screenshots/37-drag-invalid-target.png"
    composeGolden: null
  - state: "Drag · Dropped · snackbar"
    figmaNode: "1167:4832"
    figmaScreenshot: "docs/design-cache/files-browsing-screenshots/38-drag-dropped-snackbar.png"
    composeGolden: null
  - state: "Multi-file Delete confirm"
    figmaNode: "1173:4818"
    figmaScreenshot: "docs/design-cache/files-browsing-screenshots/39-multi-file-delete-confirm.png"
    composeGolden: null
  - state: "Bulk partial · outcome"
    figmaNode: "1173:4930"
    figmaScreenshot: "docs/design-cache/files-browsing-screenshots/40-bulk-partial-outcome.png"
    composeGolden: null
  - state: "Copy · Context menu"
    figmaNode: "1173:5028"
    figmaScreenshot: "docs/design-cache/files-browsing-screenshots/41-copy-context-menu.png"
    composeGolden: null
  - state: "Copy · Clipboard at destination"
    figmaNode: "1173:5131"
    figmaScreenshot: "docs/design-cache/files-browsing-screenshots/42-copy-clipboard-destination.png"
    composeGolden: null
  - state: "Copy · Pasted · snackbar"
    figmaNode: "1173:5218"
    figmaScreenshot: "docs/design-cache/files-browsing-screenshots/43-copy-pasted-snackbar.png"
    composeGolden: null
  - state: "Move · Selection · Move tapped"
    figmaNode: "1177:5289"
    figmaScreenshot: "docs/design-cache/files-browsing-screenshots/44-move-selection-move-tapped.png"
    composeGolden: null
  - state: "Move · Picker dialog"
    figmaNode: "1177:5384"
    figmaScreenshot: "docs/design-cache/files-browsing-screenshots/45-move-picker-dialog.png"
    composeGolden: "androidApp/src/screenshotTestDebug/reference/com/plcoding/foldio/screenshots/FileManagementScreenshotsKt/MovePickerExpandedDarkPreview_MovePicker - Expanded - Dark_cbe60166_0.png"
  - state: "Move · Outcome snackbar"
    figmaNode: "1177:5517"
    figmaScreenshot: "docs/design-cache/files-browsing-screenshots/46-move-outcome-snackbar.png"
    composeGolden: null
  - state: "Download · Available · Context menu"
    figmaNode: "1180:5554"
    figmaScreenshot: "docs/design-cache/files-browsing-screenshots/47-download-context-menu.png"
    composeGolden: null
  - state: "Download · In flight"
    figmaNode: "1180:5663"
    figmaScreenshot: "docs/design-cache/files-browsing-screenshots/48-download-in-flight.png"
    composeGolden: null
  - state: "Download · Complete · snackbar"
    figmaNode: "1180:5761"
    figmaScreenshot: "docs/design-cache/files-browsing-screenshots/49-download-complete-snackbar.png"
    composeGolden: null
  - state: "Download · Failed · Retry snackbar"
    figmaNode: "1180:5864"
    figmaScreenshot: "docs/design-cache/files-browsing-screenshots/50-download-failed-retry.png"
    composeGolden: null
  - state: "Tablet · Multi-select"
    figmaNode: "1196:5908"
    figmaScreenshot: "docs/design-cache/files-browsing-screenshots/T1-tablet-multi-select.png"
    composeGolden: null
  - state: "Tablet · Delete confirm (3 files)"
    figmaNode: "1196:6046"
    figmaScreenshot: "docs/design-cache/files-browsing-screenshots/T2-tablet-delete-confirm.png"
    composeGolden: null
  - state: "Tablet · Move to dialog"
    figmaNode: "1188:8004"
    figmaScreenshot: "docs/design-cache/files-browsing-screenshots/T3-tablet-move-dialog.png"
    composeGolden: null
  - state: "Tablet · Move outcome"
    figmaNode: "1188:8016"
    figmaScreenshot: "docs/design-cache/files-browsing-screenshots/T4-tablet-move-outcome.png"
    composeGolden: null
  - state: "Landscape · Sort/filter"
    figmaNode: "1196:6461"
    figmaScreenshot: "docs/design-cache/files-browsing-screenshots/L1-landscape-sort-filter.png"
    composeGolden: null
  - state: "Landscape · Sort applied"
    figmaNode: "1196:6581"
    figmaScreenshot: "docs/design-cache/files-browsing-screenshots/L2-landscape-sort-applied.png"
    composeGolden: null
  - state: "Landscape · Download in flight"
    figmaNode: "1188:8559"
    figmaScreenshot: "docs/design-cache/files-browsing-screenshots/L3-landscape-download-in-flight.png"
    composeGolden: null
  - state: "Landscape · Download complete"
    figmaNode: "1188:8571"
    figmaScreenshot: "docs/design-cache/files-browsing-screenshots/L4-landscape-download-complete.png"
    composeGolden: null
  - state: "Offline state (cross-cutting)"
    figmaNode: null
    figmaScreenshot: null
    composeGolden: "androidApp/src/screenshotTestDebug/reference/com/plcoding/foldio/screenshots/FileManagementScreenshotsKt/FileBrowserOfflineDarkPreview_FileBrowser - Offline - Dark_a8b89fe5_0.png"
```

Coverage today: **58 states tracked**, **2 have goldens** (Empty, MovePickerExpanded) + 1 cross-cutting Offline golden, **56 missing**. Phase E records per-state goldens as each DS atom + flow ships.

---

## Token vocabulary (dark)

Reused from `ds-components-inventory.md` "Token vocabulary" table. No new tokens introduced by Files browsing — every value below is already in `core/designsystem/Theme.kt` / `FoldioColors.kt` / `MaterialTheme.colorScheme.extended.*`.

| Role | Hex (dark) | Where it appears in Files browsing |
|---|---|---|
| `background` (screen base) | `#0F0F11` | Every screen body |
| `surface` (rows, app bar, breadcrumb chip) | `#1A1A1F` | `app-bar/browse`, `file-list-item·v2`, `breadcrumb` chip |
| `surfaceContainerHighest` | `#222228` | `item-actions-sheet`, `rename-dialog`, `sort-filter-sheet`, breadcrumb dropdown menu, `name-collision-dialog` |
| `outlineVariant` | `#2A2A32` | Row separators, sheet handle, breadcrumb hairline border |
| `onSurface` (primary text) | `#F2F2F7` | File/folder names, breadcrumb current, app-bar title, dialog title |
| `onSurfaceVariant` (secondary text) | `#8E8E9A` | Modified-date, size, breadcrumb crumbs, sort-filter summary, dialog body |
| `primary` (CTA) | `#4F8EF7` | FAB, sort-filter chip selected, multi-select counter active, primary CTA |
| `error` | `#F24D4D` | Destructive actions in `item-actions-sheet`, rename validation error, destructive dialog |
| `extended.success` | `#23C55E` | Success snackbar (Kept both, Copy pasted, Download complete) |
| `extended.warning` | `#F5B842` | Name-collision dialog, drop-target invalid feedback, partial-error chip |

Spacing tokens: `4dp`, `8dp`, `12dp` (row inset), `16dp`, `24dp`. Radii: `10dp` (rows in folder-tree), `12dp` (chips / buttons), `16dp` (sheets), `20dp` (folder-picker outer card), `24dp` (dialog cards).

---

## Cross-spec linkage

- Browse list (states 1, 23–24, 27–28, 32, 48–50): AC-002.1, AC-002.2.
- Grid view (states 2, 21, 11, L4): AC-002.2.b.
- Error state (state 6): AC-002.7.b — folder-load error UX with retry.
- Sort + filter (states 15, 24, L1, L2): AC-002.6. Backend params per `docs/backend-api/03-items.md`.
- Context menu (states 3, 12, 41, 47): AC-002.4.
- Multi-select + bulk (states 4, 21, 29–31, 39–40): AC-002.5 — batch ops (sync ≤100, async > 100 per `feedback_batch_move_async`).
- Empty state (state 5): AC-002.7 — create-folder CTA.
- Move picker (states 6 retired → 44–46, T3, T4): AC-002.4.b — Phase B folder-tree-drawer.
- Rename dialog (states 7, 13, 14): AC-002.4.a — inline rename with collision + validation feedback.
- Breadcrumb dropdown (state 8): AC-002.1.b — long-path navigation.
- Tablet rail / drawer (states 10, 11, T1–T4): AC-002.8 — adaptive layout per ADR-008 (`WindowSizeClass`).
- Pagination + skeleton + pull-to-refresh (states 16–20, 25–26): AC-002.9 — large-folder UX.
- Sync badges + download flow (states 27–28, 47–50, L3, L4): AC-006-*, AC-008-*.
- Upload collision (states 22, 33): AC-002.4.c.
- Copy / paste (states 41–43): AC-002.4.d.
- Drag-to-move (states 35–38): AC-002.4.e.

---

## Drift / DSM blockers (consolidated)

Atoms whose Figma definition diverges from current code or which don't yet exist in `core/designsystem/`. Sourced from `ds-components-inventory.md` + this Phase C analysis.

| DS atom (Figma node) | Drift type | Blocks states |
|---|---|---|
| `file-list-item·v2` (`1375:8169`) | DRIFT — 75 variants total; code likely covers ~10. Missing: Drag axis (states 35–38), Stale, UploadQueued, DownloadQueued, DownloadFailed, Conflict, full ContextMenu=On/Off split, Selection=Unchecked. | 1, 4, 23, 27, 29, 32, 34, 35–37, 48, 50, L3 |
| `app-bar/browse` (`1123:1636`) | DRIFT — 4 variants (Default·List, Default·Grid, Selection, Search); code may only cover Default. | 1, 2, 4, 21, 24, 29, T1 |
| `breadcrumb` (`1110:1606`) | DRIFT — Expanded state (`State=Expanded`, 280×218) missing from code. | 8 |
| `sync-badge` (`1001:472`) | DRIFT — 12 declared states; code covers ≤7. Missing: Conflict, UploadQueued, DownloadQueued, DownloadFailed, PartiallyOffline. | 27, 28 |
| `snackbar` (`820:192`) | DRIFT — 6 Kind variants (Success, Reconnect, Error, Info, Move, BulkPartial); verify BulkPartial + Move action-slot coverage. | 31, 34, 38, 40, 43, 46, 49, 50, T4, L4 |
| `dialog` (`820:244`) | Verify — 5 Kind variants + Horizontal/Stacked layouts. ResolveEditEdit + ResolveDeletedElsewhere are Wave 5 (out of scope for Files polish). | 30, 39, T2 |
| `fab` (`813:265`) | DRIFT — Expanded mini-menu states (Expanded, ExpandedMvp) not in code (collapsed only). | 1, 2, 5 (FAB context for create-folder/upload menu) |
| `nav` (`1052:763`) | NEW — Drawer + Rail styles missing; SyncDot overlay missing on every style. | 10, 11, T1–T4 |
| `grid-card` (`1120:1608`) | NEW | 2, 11, 21 |
| `folder-tree-drawer` (Phase B replacement; old node `1114:1579` retired) | NEW (Phase B in flight) | 10, 11, 42, 44, 45, T1, T3 |
| `item-actions-sheet` (`1150:2627`) | NEW (DS promotion) — Kind=File + Kind=Folder variants | 3, 12, 41, 47 |
| `rename-dialog` (`1151:2608`) | NEW (DS promotion) — 3 variants (Default, Error, Saving) | 7, 13, 14 |
| `sort-filter-summary` (`1988:13021`) | NEW | 1, 2, 24, L2 (visible in upper stack on default screens + Applied state) |
| `sort-filter-sheet` (`1152:2587`) | NEW — composed from sort-chips + filter-checkboxes + radio-options + sort-direction-toggle | 15, L1 |
| `sort-chips` (`825:251`) | NEW | 15 (inside sheet) |
| `sort-direction-toggle` (`825:257`) | NEW | 15 (inside sheet) |
| `filter-checkboxes` (`825:271`) | NEW (DS wrapper) | 15 (inside sheet) |
| `radio-options` (`825:281`) | NEW (DS wrapper) | 15 (inside sheet) |
| `pagination-footer` (`1154:2592`) | NEW — 3 states (Idle, Loading, End) | 16, 18, 19 |
| `pull-to-refresh` (`1155:2596`) | NEW (DS wrapper) | 17, 20 |
| `skeleton` (`1165:3766`) | NEW — Kind=ListRow + Kind=GridTile | 25, 26 |
| `name-collision-dialog` (`1159:3134`) | NEW (DS promotion) | 22, 33 |
| `progress-bar` (`1546:8774`) | NEW (DS wrapper) — Kind=Default + Kind=Critical | 32 (upload), 48 (download), L3 |
| `empty-state` (`813:324`) | Verify — 5 scenarios declared (EmptyFolder, NoResults, UpToDate, NoRecent, NoOffline). Code has EmptyFolder + NoResults only. Add Error scenario if state 6 reuses it. | 5 (confirmed), 6 (verify Error scenario) |
| `FoldioDragOverlay` | NEW + Figma gap — chip overlay during drag is implied by state 38 snackbar after drop, but no atom-level frame drawn. Implementation invents per Material drag chip conventions. | 35–38 (Drag axis support) |

**Net distinct net-new atoms requiring DS work:** 18 (excluding `folder-tree-drawer` which is Phase B; `FoldioContextMenuSheet` consolidated into `item-actions-sheet`).

The 18-atom punch list stands: every newly-resolved node ID maps to atoms that were already in the inventory. No new atom types surfaced from the enumeration.

---

## Stacked PR plan (Phase E)

Sequenced by dependency. State references updated against the full canonical 58 — atom-list per PR unchanged from the 2026-05-13 plan, but downstream state lists expand to include the newly-resolved canonical states.

### PR 1 — `FoldioSortFilterSheet` family + `FoldioContextMenuSheet` (item-actions-sheet)

**Atoms shipped:** `FoldioSortFilterSheet` (`1152:2587`), `FoldioSortChips` (`825:251`), `FoldioSortDirectionToggle` (`825:257`), `FoldioFilterCheckboxRow` (`825:271`), `FoldioRadioOptionRow` (`825:281`), `FoldioItemActionsSheet` (`1150:2627`, Kind=File + Kind=Folder).

**States covered:** 3, 12, 15, 41, 47, L1.

**LOC budget:** ~400. Goldens: 8.

### PR 2 — `FoldioSkeletonRow/GridCard` + `FoldioPaginationFooter` + `FoldioPullToRefresh`

**Atoms shipped:** `FoldioSkeletonRow` (`1165:3766` Kind=ListRow), `FoldioSkeletonGridCard` (`1165:3766` Kind=GridTile), `FoldioPaginationFooter` (`1154:2592`, 3 states), `FoldioPullToRefresh` (`1155:2596`, DS wrapper).

**States covered:** 16, 17, 18, 19, 20, 25, 26.

**LOC budget:** ~300. Goldens: 6.

### PR 3 — `FoldioGridCard` + `FoldioFileRow v2` expansion (Sync axis + Drag axis)

**Atoms shipped:** `FoldioGridCard` (`1120:1608`, 4 variants), `FoldioFileRow` Sync axis expansion (12 file Sync + 7 folder Sync states), Drag axis (4 states), Stale, ContextMenu=On/Off, Selection=Unchecked.

**States covered:** 1, 2, 4, 21, 23, 27, 28, 29, 32, 34–37, 48, 50, L3, plus indirect support for T1.

**LOC budget:** ~400. Goldens: ~15.

### PR 4 — `FoldioSyncBadge` expansion (12 states) + `FoldioProgressBar` DS wrapper

**Atoms shipped:** `FoldioSyncBadge` (`1001:472`, full 12-state enum), `FoldioProgressBar` (`1546:8774`, Kind=Default + Kind=Critical).

**States covered:** 27, 28, 32, 48, L3.

**LOC budget:** ~150. Goldens: 14.

### PR 5 — `FoldioRenameDialog` (3 states) + `FoldioNameCollisionDialog`

**Atoms shipped:** `FoldioRenameDialog` (`1151:2608`, Default + Error + Saving), `FoldioNameCollisionDialog` (`1159:3134`).

**States covered:** 7, 13, 14, 22, 33.

**LOC budget:** ~250. Goldens: 4.

### PR 6 — `FoldioDragOverlay` + Drag flow integration

**Atoms shipped:** `FoldioDragOverlay` (NEW — Figma-gap flagged; invented per Material conventions until designer adds a frame).

**States covered:** 35, 36, 37, 38.

**LOC budget:** ~150. Goldens: 3.

### PR 7 — `FoldioSnackbar` expansion (BulkPartial + Move action-slot + Success action-slot)

**Atoms shipped:** verify `FoldioSnackbar` covers all 6 Kind variants per Figma (`820:192`); add BulkPartial + Move + Success action-slot if missing.

**States covered:** 31, 34, 38, 40, 43, 46, 49, T4, L4.

**LOC budget:** ~100. Goldens: 6.

### Phase E flow integration (after DS atoms ship)

Flow-PRs consume the DS punch list:

- **E-flow-1: drag + multi-select + delete** (states 4, 21, 29, 30, 31, 35–40) — consumes PR 1, 3, 6, 7.
- **E-flow-2: upload collision + copy** (states 22, 32, 33, 34, 41–43) — consumes PR 1, 4, 5, 7.
- **E-flow-3: tablet / landscape adaptive** (states 9, 10, 11, T1–T4, L1–L4) — consumes PR 1, 3, plus Phase B folder-tree-drawer.
- **E-flow-4: sort/filter + pagination + skeleton + pull-to-refresh** (states 15, 16–20, 24, 25–26, L1, L2) — consumes PR 1, 2.
- **E-flow-5: sync badges + download flow + partial-error + error state** (states 6, 23, 27, 28, 47–50) — consumes PR 3, 4, 7.

These flow-PRs are out of Phase C scope.

---

## Pending Figma gaps (flag to design lead)

1. **`FoldioDragOverlay` undrawn at DS-atom level.** States 35–37 imply a floating chip with item name + count during drag; state 38 shows the post-drop snackbar but no during-drag overlay frame. Designer should add to `813:158` or confirm screen-level invention is acceptable.
2. **Error state (state 6) — verify `empty-state (Scenario=Error)` exists in inventory.** Inventory lists 5 scenarios (EmptyFolder, NoResults, UpToDate, NoRecent, NoOffline) — none explicitly named "Error". Confirm whether state 6 reuses one of these or needs a new scenario row.
3. **Light variants entirely descoped** per `feedback_dark_only_this_iteration` — re-document if light returns.

(Previous gap "States 6, 9–11, 12–50, T1–T4, L1–L4 node IDs unresolved" is RESOLVED as of 2026-05-14.)

---

## Provenance — screenshot URLs (captured 2026-05-14)

Short-lived URLs (~10 min from generation). Designer has no shell access per `feedback_no_shell_curl_blocker` — PNGs from this dispatch are NOT persisted to disk. URLs landed in the curl-manifest at `files-browsing-screenshots/_README.md`. Existing PNGs at `01-…` through `08-…` may remain on disk from the 2026-05-07/13 dispatches; the 2026-05-14 URLs below are the canonical references and must be re-downloaded when Phase E presentation-dev kicks off.

| Filename | Node ID | URL captured 2026-05-14 |
|---|---|---|
| `01-list-view.png` | `1139:1601` | (carried over from 2026-05-13) `https://www.figma.com/api/mcp/asset/1be1eb26-ae87-454a-b206-1bb57ed6c642` |
| `02-grid-view.png` | `1139:1727` | (2026-05-13) `https://www.figma.com/api/mcp/asset/295ff63c-5b75-4b5d-a82b-8eee602ba354` |
| `03-context-menu.png` | `1139:1847` | (2026-05-13) `https://www.figma.com/api/mcp/asset/e7b5f0af-4d0a-42a5-8fd9-c6452a4fe3fb` |
| `04-multi-select.png` | `1139:1954` | (2026-05-13) `https://www.figma.com/api/mcp/asset/c2cf0bcc-c198-49ae-b242-fa4d636c21c4` |
| `05-empty-state.png` | `1139:2064` | (2026-05-13) `https://www.figma.com/api/mcp/asset/00b71616-dce0-495b-82b3-2fb08e258654` |
| `06-error-state.png` | `1140:2051` | `https://www.figma.com/api/mcp/asset/717e4035-7dac-4ffd-b601-17b3753781ed` |
| `07-rename-dialog.png` | `1140:2125` | (2026-05-13) `https://www.figma.com/api/mcp/asset/98a66897-3ae8-431a-a782-4ab75f1db554` |
| `08-breadcrumb-dropdown.png` | `1140:2225` | (2026-05-13) `https://www.figma.com/api/mcp/asset/845f14f3-94da-4f70-b09d-4176cc118bc7` |
| `09-list-landscape.png` | `1141:2283` | `https://www.figma.com/api/mcp/asset/65d8ba4e-6294-418b-95b6-e83174c1999f` |
| `10-tablet-two-pane-list.png` | `1141:2367` | `https://www.figma.com/api/mcp/asset/02e712f3-5ba7-4dde-a328-27581152015b` |
| `11-tablet-two-pane-grid.png` | `1141:2512` | `https://www.figma.com/api/mcp/asset/c075561a-a254-4a18-8810-19df27d7e120` |
| `12-folder-context-menu.png` | `1157:2590` | `https://www.figma.com/api/mcp/asset/73a41f0c-3073-443d-8442-b6cebcbd1ab0` |
| `13-rename-error.png` | `1157:2680` | `https://www.figma.com/api/mcp/asset/44b6a3d3-fc94-4772-ac3c-e5bdb1167d10` |
| `14-rename-saving.png` | `1157:2773` | `https://www.figma.com/api/mcp/asset/2af96c7d-f921-474d-81d1-bb5cfe3a186b` |
| `15-sort-filter.png` | `1157:2867` | `https://www.figma.com/api/mcp/asset/a5c2ed03-29db-4631-9311-3a5aabeb5e5b` |
| `16-pagination-loading.png` | `1157:2977` | `https://www.figma.com/api/mcp/asset/e59a7883-20f7-4ca9-b811-0d6a824d0cf9` |
| `17-pull-refresh-refreshing.png` | `1164:4859` | `https://www.figma.com/api/mcp/asset/b012b510-6e7a-4162-82fd-5827a532423e` |
| `18-pagination-idle.png` | `1160:3112` | `https://www.figma.com/api/mcp/asset/88a949b6-f183-497e-824a-cb9128094a0f` |
| `19-pagination-end.png` | `1160:3233` | `https://www.figma.com/api/mcp/asset/aa707d55-c7a6-4758-a0c4-f5c4a6ff5a29` |
| `20-pull-refresh-pulling.png` | `1160:3353` | `https://www.figma.com/api/mcp/asset/7be5becd-dd29-4a80-8fc8-04ea3eae9057` |
| `21-grid-selection-mode.png` | `1160:3452` | `https://www.figma.com/api/mcp/asset/3909ec53-1c21-4d7f-ae1b-3d89253a46bf` |
| `22-name-collision-dialog.png` | `1160:3546` | `https://www.figma.com/api/mcp/asset/634fcd49-b5e4-4afb-8e8a-9b603ce98587` |
| `23-partial-error-row.png` | `1164:4012` | `https://www.figma.com/api/mcp/asset/1929f449-c3e8-480c-bdc9-459adcf9390b` |
| `24-sort-applied.png` | `1164:4027` | `https://www.figma.com/api/mcp/asset/ff330782-f84a-4ecc-bcea-e33ea29dfd19` |
| `25-skeleton-list.png` | `1166:3747` | `https://www.figma.com/api/mcp/asset/f6588980-cc19-4a04-a491-14c22c5daff2` |
| `26-skeleton-grid.png` | `1166:3841` | `https://www.figma.com/api/mcp/asset/c092143b-3595-4ceb-bc7d-94924bcad9f7` |
| `27-download-states.png` | `1166:3917` | `https://www.figma.com/api/mcp/asset/2690ad45-c88f-4f4f-9a7d-170c43be9137` |
| `28-folder-sync-badges.png` | `1166:4028` | `https://www.figma.com/api/mcp/asset/65863a85-fc2e-4b3a-81f8-6f20c0990b0e` |
| `29-flow-select.png` | `1166:4096` | `https://www.figma.com/api/mcp/asset/951b2d68-45a9-46e4-939e-88e645f237dc` |
| `30-flow-delete-confirm.png` | `1166:4189` | `https://www.figma.com/api/mcp/asset/5e331a6a-edd0-42c3-851f-59531a43d193` |
| `31-flow-undo-snackbar.png` | `1166:4289` | `https://www.figma.com/api/mcp/asset/b71628ac-d196-40e9-95e5-12ee386a082d` |
| `32-flow-upload-starting.png` | `1167:4273` | `https://www.figma.com/api/mcp/asset/f58ac19c-3132-4a38-9fb2-bfbb755a2990` |
| `33-flow-collision-dialog.png` | `1167:4361` | `https://www.figma.com/api/mcp/asset/aa2247b2-154b-49b4-ad16-e96bb70d7ef2` |
| `34-flow-kept-both-snackbar.png` | `1167:4451` | `https://www.figma.com/api/mcp/asset/5263efdc-5d49-487e-aaf7-7c864bff5046` |
| `35-drag-pickup.png` | `1167:4549` | `https://www.figma.com/api/mcp/asset/a886d5d0-7bb5-48f1-90de-5992609ff816` |
| `36-drag-valid-target.png` | `1167:4648` | `https://www.figma.com/api/mcp/asset/c6734ddb-5b7b-4ccb-a4cc-11c04a48f54e` |
| `37-drag-invalid-target.png` | `1167:4740` | `https://www.figma.com/api/mcp/asset/c7f23a63-914e-4062-a705-e77b23eaeaf3` |
| `38-drag-dropped-snackbar.png` | `1167:4832` | `https://www.figma.com/api/mcp/asset/d02a1c45-cadc-425d-890a-b4565a3701f8` |
| `39-multi-file-delete-confirm.png` | `1173:4818` | `https://www.figma.com/api/mcp/asset/c0f8717e-2f7a-4134-ba43-810daead8aa9` |
| `40-bulk-partial-outcome.png` | `1173:4930` | `https://www.figma.com/api/mcp/asset/69c95b60-211c-401c-8c0e-66ff5ebe394b` |
| `41-copy-context-menu.png` | `1173:5028` | `https://www.figma.com/api/mcp/asset/d0bfaccc-d4fa-4d03-9dd6-ab95b5e59f33` |
| `42-copy-clipboard-destination.png` | `1173:5131` | `https://www.figma.com/api/mcp/asset/ca699c0d-b2d7-4022-b772-a8f5c7c12151` |
| `43-copy-pasted-snackbar.png` | `1173:5218` | `https://www.figma.com/api/mcp/asset/212af468-e7aa-453d-ba54-3d7a4c570e9a` |
| `44-move-selection-move-tapped.png` | `1177:5289` | `https://www.figma.com/api/mcp/asset/51bb9a92-62f3-430a-84c8-9110dcff40c8` |
| `45-move-picker-dialog.png` | `1177:5384` | `https://www.figma.com/api/mcp/asset/17a4cbc3-671e-448f-9d83-0fe6ba79a931` |
| `46-move-outcome-snackbar.png` | `1177:5517` | `https://www.figma.com/api/mcp/asset/d872037c-95d8-4453-996c-9537003c8e2c` |
| `47-download-context-menu.png` | `1180:5554` | `https://www.figma.com/api/mcp/asset/7c98f84b-0b51-4e49-838a-3082c30105e2` |
| `48-download-in-flight.png` | `1180:5663` | `https://www.figma.com/api/mcp/asset/89d5920b-6bda-437f-b59c-8f30e8f3a4f6` |
| `49-download-complete-snackbar.png` | `1180:5761` | `https://www.figma.com/api/mcp/asset/d55e72d9-b13c-4490-9474-97e69b7c9082` |
| `50-download-failed-retry.png` | `1180:5864` | `https://www.figma.com/api/mcp/asset/48fceb99-5098-4baa-87e0-fbcb8069f0d6` |
| `T1-tablet-multi-select.png` | `1196:5908` | `https://www.figma.com/api/mcp/asset/210b2e95-2355-4e0b-adb8-e72d2d5ce016` |
| `T2-tablet-delete-confirm.png` | `1196:6046` | `https://www.figma.com/api/mcp/asset/504d2b6a-49d5-4471-aa45-5d4bcc01978c` |
| `T3-tablet-move-dialog.png` | `1188:8004` | `https://www.figma.com/api/mcp/asset/adfe96bd-6d65-4687-89e7-62d9b7aaf72a` |
| `T4-tablet-move-outcome.png` | `1188:8016` | `https://www.figma.com/api/mcp/asset/a385e14f-ff33-420c-adff-0cc10ee9078e` |
| `L1-landscape-sort-filter.png` | `1196:6461` | `https://www.figma.com/api/mcp/asset/2432b12d-370e-40fc-8c7e-cf7443bfca3a` |
| `L2-landscape-sort-applied.png` | `1196:6581` | `https://www.figma.com/api/mcp/asset/a4e37050-ed36-4461-8f29-409fe9a38c3b` |
| `L3-landscape-download-in-flight.png` | `1188:8559` | `https://www.figma.com/api/mcp/asset/d63b57a7-e545-49e3-9350-203484cf1106` |
| `L4-landscape-download-complete.png` | `1188:8571` | `https://www.figma.com/api/mcp/asset/f85afca4-2840-401c-af4c-96a232687e7d` |

DS-atom screenshots from 2026-05-13 remain in `_README.md` for drift checking pre-PR.

URLs expire ~10 min from generation. To re-render, run `mcp__figma__get_screenshot` against each node ID. Persist to disk via `curl -o files-browsing-screenshots/<name>.png "<url>"` once a Bash-equipped session is available.

---

## Verification

Re-fetch on next audit (Phase E and beyond):

```
mcp__figma__get_screenshot(fileKey="p3GmbWG5ZFgHFM4BzXHzCw", nodeId="<state node id from table above>")
mcp__figma__get_design_context(fileKey="p3GmbWG5ZFgHFM4BzXHzCw", nodeId="<atom node id>")
mcp__figma__get_variable_defs(fileKey="p3GmbWG5ZFgHFM4BzXHzCw", nodeId="<atom node id>")
```

If `get_variable_defs` starts returning non-empty entries for any DS atom, regenerate the Token vocabulary table in `ds-components-inventory.md` — design may have promoted raw hex into variables.
