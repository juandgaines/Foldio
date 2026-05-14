# Design Cache: DS atom · `folder-tree-drawer` + consumers

## Figma Source

- **File:** `p3GmbWG5ZFgHFM4BzXHzCw` (Foldio)
- **DS section root:** `813:158` (DS components is the source of truth — components win over screen mocks)
- **Master container (showcase):** [`2305:14279`](https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=2305-14279) — four variants laid out side-by-side, NOT a separate tablet-rail variant
- **Master component variants** (`FolderTreeDrawer`, `Mode=ByLevel`):
  - `State=Root` → [`2305:14223`](https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=2305-14223) (280×280)
  - `State=Nested` → [`2305:14248`](https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=2305-14248) (280×246)
  - `State=Loading` → [`2313:14260`](https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=2313-14260) (280×246)
  - `State=Invalid` → [`2315:14262`](https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=2315-14262) (280×246)
- **Folder picker dialog** (`FolderPicker`, `Mode` × `State`):
  - `Read/Default` → [`2019:13250`](https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=2019-13250) (340×454)
  - `Move/Default` → [`2019:13264`](https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=2019-13264) (340×454)
  - `Read/Empty` → [`2019:13277`](https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=2019-13277) (340×360)
  - `Move/Invalid` → [`2019:13294`](https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=2019-13294) (340×508)
  - `Read/Loading` → [`2019:13337`](https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=2019-13337) (340×454)
- **Spec reference:** `docs/design-cache/ds-components-inventory.md` (`folder-tree-drawer` + `folder-picker` entries) — this is a DS atom, not a feature spec
- **Legacy node referenced by current code (`1114:1579`)** — **NO LONGER RESOLVABLE in Figma.** The DS team retired the indented-tree symbol and replaced it with the by-level-drill-down model documented here. The current 139-LOC implementation targets a design that has been removed.

## Generated: 2026-05-13
## Cache Status: FRESH

---

## Mode + DS notices

- **Dark-only this iteration** per [[feedback_dark_only_this_iteration]]. Light variants are descoped; do not block on them.
- **DS source-of-truth** per [[project_figma_sections_2026_05_07]]: when this DS atom contradicts a screen mock that still embeds the legacy indented tree (e.g. `files-browsing.md` screen 6, written before the redesign landed), this cache wins.
- All hex tokens are read directly from the Figma `get_design_context` payload — `get_variable_defs` returned `{}` for every node in this component family, so Figma is shipping these as raw hex. The Compose theme must continue to consume them via `ColorScheme` semantic slots, not literal `#hex` values.

---

## Design Proof (Screenshots)

Captured via `mcp__figma__get_screenshot` on 2026-05-13. Designer has no shell access (per [[feedback_no_shell_curl_blocker]]) — the PNGs themselves are not on disk yet. URLs and curl commands live in `docs/design-cache/ds-folder-tree-screenshots/README.md`; expire ~10 min after generation.

| # | Screen / State | Figma node | Filename |
|---|---|---|---|
| 01 | Master · `State=Root` | `2305:14223` | `01-master-root.png` |
| 02 | Master · `State=Nested` | `2305:14248` | `02-master-nested.png` |
| 03 | Master · `State=Loading` | `2313:14260` | `03-master-loading.png` |
| 04 | Master · `State=Invalid` | `2315:14262` | `04-master-invalid.png` |
| 05 | Picker · `Mode=Read,State=Default` | `2019:13250` | `05-picker-read-default.png` |
| 06 | Picker · `Mode=Move,State=Default` | `2019:13264` | `06-picker-move-default.png` |
| 07 | Picker · `Mode=Read,State=Empty` | `2019:13277` | `07-picker-read-empty.png` |
| 08 | Picker · `Mode=Move,State=Invalid` | `2019:13294` | `08-picker-move-invalid.png` |
| 09 | Picker · `Mode=Read,State=Loading` | `2019:13337` | `09-picker-read-loading.png` |

> Verify designs at: [Master showcase](https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=2305-14279) · [Picker container](https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=2019-13338)

---

## goldens

Existing on disk:

| state | figmaNode | figmaScreenshot | composeGolden |
|---|---|---|---|
| Indented tree · expanded 3 levels (LEGACY — wrong model) | n/a | n/a | `androidApp/src/screenshotTestDebug/reference/com/plcoding/foldio/screenshots/DesignSystemScreenshotsPart2Kt/FoldioFolderTreeDrawerPreview_Folder tree drawer_3cfdecb3_0.png` |

Required after Phase B3 (golden recording is presentation-dev's job — listed here so the design contract is explicit):

| state | figmaNode | figmaScreenshot | composeGolden |
|---|---|---|---|
| Master · Root | `2305:14223` | `ds-folder-tree-screenshots/01-master-root.png` | null — to be recorded in Phase B3 |
| Master · Nested (level ≥ 1, breadcrumb visible) | `2305:14248` | `ds-folder-tree-screenshots/02-master-nested.png` | null |
| Master · Loading (4 skeleton rows) | `2313:14260` | `ds-folder-tree-screenshots/03-master-loading.png` | null |
| Master · Invalid (first row lock-disabled, others enabled) | `2315:14262` | `ds-folder-tree-screenshots/04-master-invalid.png` | null |
| Picker · Read/Default (Upload here) | `2019:13250` | `ds-folder-tree-screenshots/05-picker-read-default.png` | null |
| Picker · Move/Default (Move N items) | `2019:13264` | `ds-folder-tree-screenshots/06-picker-move-default.png` | null |
| Picker · Read/Empty (no folders yet) | `2019:13277` | `ds-folder-tree-screenshots/07-picker-read-empty.png` | null |
| Picker · Move/Invalid (warning banner, Move disabled) | `2019:13294` | `ds-folder-tree-screenshots/08-picker-move-invalid.png` | null |
| Picker · Read/Loading (skeleton + disabled CTA) | `2019:13337` | `ds-folder-tree-screenshots/09-picker-read-loading.png` | null |
| Tablet rail · embedded Root | `2305:14223` (same node, hosted in two-pane scaffold) | reuses `01-master-root.png` | null — recorded as part of Files tablet preview |

The legacy `FoldioFolderTreeDrawerPreview` golden must be **regenerated or deleted** in Phase B3 once the new API lands — its contents (indented `Documents > 2026 > Q1 / Q2`) no longer match the design.

---

## Variant matrix

| Variant axis | Values | Figma frame | Header content | Row affordance | Footer affordance |
|---|---|---|---|---|---|
| `state=Root` | initial drill-down level | `2305:14223` | "Folders" label (text `#8E8E9A`, 13 SemiBold) + `create_new_folder` icon-button right-aligned | folder-row · chevron_right | none |
| `state=Nested` | level ≥ 1 | `2305:14248` | `Breadcrumb` component (max width fills, `…  >  Projects  >  Assets`) + `create_new_folder` icon-button | folder-row · chevron_right | none |
| `state=Loading` | data fetch in progress | `2313:14260` | same as Nested but `create_new_folder` at `opacity=0.4` | 4× `SkeletonRow` (Medium / Long / Short / Medium widths) | none |
| `state=Invalid` | row disabled (e.g. self-into-itself move target) | `2315:14262` | same as Nested | first matching row at `opacity=0.4` + `lock` trailing icon (14sp) in place of chevron; other rows enabled | none |

Each row is `40dp` tall, `8dp/10dp` horizontal padding, `10dp` rounded corner, `8dp` gap between rows (`gap-[4px]` in the container's flex-col → `4dp` actual vertical gap), `12dp` outer panel padding, `16dp` panel corner radius, `280dp` panel width.

Row layout (left → right):
- `folder` material icon, 20sp, color `#F0F0F7`
- folder name — Inter Medium 14, color `#F0F0F7`, ellipsize, `flex 1`
- trailing affordance — `chevron_right` 16sp (enabled) OR `lock` 14sp (disabled), color `#8E8E9A`

No expand/collapse chevron. No indent-per-depth. **The component is no longer a tree widget — it is a single-level folder list with a header that conveys depth via breadcrumb.**

---

## Token vocabulary

`get_variable_defs` returned `{}` — Figma is shipping raw hex. Map each to the existing Material3 / extended slot in code; never bake the hex into the composable.

| Figma raw hex | Compose slot | Used for |
|---|---|---|
| `#1A1A1F` | `ColorScheme.surface` (or `surfaceContainerHigh` for the picker outer card at `#222228`) | panel background |
| `#2A2A32` | `ColorScheme.outlineVariant` | breadcrumb hairline border (1dp solid) |
| `#F0F0F7` | `ColorScheme.onSurface` | folder name, folder icon, header text on dark |
| `#F2F2F7` | `ColorScheme.onSurface` (lighter tint) | picker title text |
| `#8E8E9A` | `ColorScheme.onSurfaceVariant` | breadcrumb crumbs, "Folders" header label, chevron, lock |
| `#8F8F99` | `ColorScheme.onSurfaceVariant` | picker subtitle |
| `#6B7280` / `#6B7380` | `ColorScheme.onSurfaceVariant` at reduced emphasis | breadcrumb separator, "in /…" path-hint mono |
| `#4F8CF7` / `#4F8EF7` | `ColorScheme.primary` | `create_new_folder` icon, "Create folder here" link, primary CTA fill |
| `#F5B842` (with `0.1` fill / `0.3` border) | `ColorScheme.extended.warning` (alpha 0.1 fill, 0.3 outline) | Move-Invalid warning banner |
| `#222228` | `ColorScheme.surfaceContainerHighest` | picker outer card (different from inner tree panel) |
| `#23232A` | `ColorScheme.surfaceContainer` | empty-state icon-tile background (48×48 rounded 14) |
| `#2D2D35` | `ColorScheme.surfaceVariant` | skeleton blocks (`#2D2D35`, opacity from row container) |

Type ramp (Inter):
- 18 SemiBold — picker title
- 14 Medium — folder row name
- 13 SemiBold — "Folders" Root header, "Create folder here" link
- 13 Regular — picker subtitle, breadcrumb crumbs
- 13 Medium — breadcrumb crumbs (slight weight bump on current crumb)
- 12 Regular — empty-state secondary line, Move-Invalid warning body
- 11 Regular JetBrains Mono — `in /Work/Projects` path hint
- Material Icons Regular — 16 / 18 / 20 / 28 sp variants for `folder`, `chevron_right`, `lock`, `create_new_folder`, `warning`

Dimensions to lock in code:
- Panel width: **280dp** (current code already uses this — confirmed).
- Panel corner radius: **16dp** (currently no rounding in `FoldioFolderTreeDrawer`).
- Panel padding: **12dp all sides** (currently `0`; section header has ad-hoc padding).
- Row height: **40dp** (currently `40dp` — confirmed).
- Row padding: `8dp` start / `10dp` end / `10dp` vertical.
- Row corner radius: **10dp** (currently `0`).
- Vertical gap between rows: **4dp** (currently `0`).
- Icon size in row: `20sp` folder, `16sp` chevron, `14sp` lock.
- Header height: ~`28dp` (icon-button) — header total `~37.5dp` for breadcrumb variants, `~28dp` for Root.
- Picker outer card: `340dp` width, `20dp` padding, `20dp` corner radius.

---

## Accessibility contract

Phase B4 work — owned by presentation-dev. Listed here so the design's a11y intent is explicit before implementation. None of this is "done" yet.

| Concern | Contract |
|---|---|
| **Touch target** | Every folder row's clickable hitbox must be ≥ 48dp tall even though the visual is 40dp — add an outer `Modifier.minimumInteractiveComponentSize()` wrapper or extend padding so the ripple area is 48dp. Same applies to the `create_new_folder` icon-button (visual 28dp, needs 48dp hitbox). |
| **collectionInfo / collectionItemInfo** | The folder list is a flat list at each level. Wrap with `Modifier.semantics { collectionInfo = CollectionInfo(rowCount = nodes.size, columnCount = 1) }` on the container, and `collectionItemInfo` on each row carrying `rowIndex = index, rowSpan = 1, columnIndex = 0, columnSpan = 1`. No `expanded` state needed (by-level model). |
| **stateDescription** | For Invalid-disabled rows: `stateDescription = "Disabled: cannot move into itself or its subfolders"`. For the selected row in the tablet-rail consumer: `stateDescription = "Selected"`. |
| **contentDescription** | Folder icon decorative (`null`). Trailing chevron decorative when the whole row is clickable; promote the *row's* `onClick` to carry `Role.Button` semantics with `contentDescription = folder.name + " — opens folder"`. Trailing `lock` icon: `contentDescription = "Locked"`. |
| **Keyboard navigation** | Up/Down arrows move focus between rows. Enter / Space activates focused row. Left arrow on Nested = "go up one level" (mirrors back-press). Right arrow on a focused row = same as Enter. Phone modal: Escape dismisses picker. |
| **TalkBack reading order** | Header → rows top-to-bottom → footer (Create-folder-here + Cancel/CTA). The current LazyColumn order already produces this; new picker must keep title + subtitle as the first two `traversalIndex`. |
| **Live-region** | Breadcrumb updates when user drills down/up — wrap breadcrumb container with `Modifier.semantics { liveRegion = LiveRegionMode.Polite }` so TalkBack announces "Now in Projects > Assets". |
| **Reduced motion** | Drill-down transition (slide between levels) must respect `accessibility / reduce_motion` — fall back to crossfade. Skeleton shimmer respects the same setting. |
| **Focus-trap (picker dialog)** | The picker is a modal — focus must trap inside while open, and return to the invoking control on dismiss. Compose `Dialog` gives this for free; do NOT use `Popup` which doesn't. |

---

## Consumer 1: Folder picker dialog (`FolderPicker`, 2019:13338)

A modal dialog that wraps `FolderTreeDrawer` plus a "Create folder here" footer and a Cancel + primary-CTA action row.

**Outer card:** `340dp` wide, `20dp` padding, `20dp` corner radius, surface `#222228` (slightly lighter than the embedded tree-drawer panel `#1A1A1F` so the inner panel reads as a recessed surface).

**Stack:** column with `14dp` gap:
1. **Title** (Inter SemiBold 18, `#F0F0F7`).
   - Mode=Move → `"Move N items"` or `"Move \"Design\""` (single-item special-case)
   - Mode=Read → `"Upload to"`
2. **Subtitle** (Inter Regular 13, `#8F8F99`).
   - Mode=Move → `"Choose a destination folder"`
   - Mode=Read/Default → `"Choose a destination folder"`
   - Mode=Read/Empty → `"Create your first folder to organize uploads"` (264dp width, wraps to 2 lines)
   - Mode=Read/Loading → `"Loading subfolders…"`
3. **Body** — the embedded `FolderTreeDrawer` instance OR (in Read/Empty) a centered empty-state card (300×200, `#1A1A1F` background, 16dp corner): folder-tile icon → "No folders yet" (SemiBold 14) → "Files can also live at the Root." (Regular 12).
4. **"Create folder here" row** (12dp horizontal padding, 8dp vertical, 10dp corner — visually a tappable inline link, NOT a fully-styled button):
   - Leading `create_new_folder` icon, 18sp, `#4F8CF7`.
   - Label "Create folder here" Inter SemiBold 13, `#4F8CF7`.
   - Trailing path hint, JetBrains Mono Regular 11, `#6B7380`: `in /Work/Projects` (Move) or `in /Design/Assets` (Read).
   - In Read/Loading: same row at `opacity=0.4`, path hint `in /`.
   - In Move/Invalid: this row is **replaced** by an inline warning banner (40dp tall, `rgba(245,184,66,0.1)` fill, `rgba(245,184,66,0.3)` 1dp border, 10dp corner, 12dp horizontal padding): leading `warning` icon 16sp `#F5B842`, body "You can't move a folder into itself or its subfolders." Inter Regular 12 `#F5B842`. The "Create folder here" affordance is then shown **below** the warning, as a separate inline row.
5. **Action row** (right-aligned, 10dp gap between buttons):
   - Ghost Cancel button (120dp wide, 40dp tall, 12dp corner, transparent fill, label `#F2F2F7` SemiBold 15).
   - Primary CTA (140dp wide, 40dp tall, 12dp corner, fill `#4F8EF7`, label white SemiBold 15).
     - Move/Default → "Move"
     - Read/Default → "Upload here"
     - Read/Empty → "Create folder" (with a secondary "Upload to Root" ghost-button **next to it** at 140dp — so the Empty footer is `Upload to Root | Create folder`, both buttons equal-width, right-aligned)
     - Move/Invalid → "Move" at `opacity=0.38` (disabled state)
     - Read/Loading → "Upload here" at `opacity=0.38` (disabled state)

**Breadcrumb behavior:** the embedded tree-drawer's breadcrumb shows the **destination path the user is currently browsing**, not the source path. The "in /…" path hint on the footer "Create folder here" row likewise reflects the destination scope. When the user drills into a folder inside the picker, both update.

**Empty-state inside the picker (Mode=Read,State=Empty):** no embedded tree-drawer at all. Instead a centered 300×200 card with the folder icon-tile + copy. The footer becomes a two-button row (Upload to Root | Create folder), no Cancel.

**Footer "Create folder here" position:** between the body and the action row. It is a **link affordance, not a button**. Tapping it opens a separate "Create folder" inline state (NOT documented in the variants captured — assume Phase B2 inherits the existing `FoldioRenameDialog`-style inline-edit pattern, but **flag this as a Figma gap** for the implementation-plan author).

---

## Consumer 2: Tablet two-pane rail (uses same `FolderTreeDrawer`, embedded in a two-pane scaffold per ADR-008)

The prompt named `2305:14279` as the tablet-rail consumer, but on inspection that node is the **showcase container** (1200×312) holding all four master variants side-by-side. There is **no separate tablet-rail variant of FolderTreeDrawer** in Figma — the master `2305:14223` (`State=Root`) is intended to be hosted, as-is, inside the WindowSizeClass-aware `Files` scaffold.

**Composition on tablet (per ADR-008 `WindowSizeClass = EXPANDED` or `MEDIUM`-landscape):**
- Left rail: `FolderTreeDrawer state=Root` at fixed `280dp` width, full-height of the content area, anchored to the start edge.
- Right pane: the existing `Files` list/grid screen (browse content for whatever the currently-selected folder is). When the user taps a row on the left rail, the right pane updates and the left rail transitions to `state=Nested` (now showing the children of the tapped folder, with a breadcrumb back to root).
- **Selected state:** the row currently scoping the right pane should render in a "selected" treatment. **Figma does NOT ship a `Selected` row variant for this component.** Implementation must add one: either (a) tint the row background with `primary.copy(alpha=0.12f)` + bump the folder icon to `primary`, OR (b) render a 3dp leading accent bar. **Flag as a Figma gap** — the design lead should add this to the master, but for Phase B2 the developer should ship option (a) and call it out in the audit.
- **Header treatment:** on tablet the rail is part of the main scaffold, not a dialog. The `create_new_folder` icon-button in the header creates a folder at the current rail-level (i.e. same semantic as in the picker — but here the action lands a new folder in the Files-scope, not a destination scope). No "Files icon + label" prefix — the rail header is just `Breadcrumb / Folders` + icon-button.
- **Relation to bottom-bar destinations on tablet:** the bottom-bar is replaced by a `NavigationRail` per ADR-008 on `EXPANDED`. The folder-tree rail sits **between** the navigation rail (far left, ~80dp) and the content list (right). So the tablet layout is `NavigationRail (80) | FolderTreeDrawer (280) | Files content (remainder)`. The two rails coexist; one is destination-navigation, the other is folder-tree drill-down. Confirm this with a layout sketch in `docs/design-cache/files-browsing-figma-responsive.md` if it exists; otherwise flag for a follow-up Files tablet design.
- **Phone-portrait fallback:** on `COMPACT`, the rail is hidden. The Files screen uses the existing breadcrumb-in-app-bar pattern.
- **Phone-landscape / Tablet-portrait (`MEDIUM`):** rail is hidden by default but can be opened as a modal drawer from a hamburger affordance in the app-bar. Same `FolderTreeDrawer` instance, hosted in a Compose `ModalDrawerSheet` instead of an inline column.

This is a fairly large Files-screen contract that the current `feature/file-management` does NOT yet honor. Phase B2 must NOT implement the Files-scaffold changes — that's a follow-up wave. Phase B2 only ships the **component-level** rewrite of `FoldioFolderTreeDrawer`. The picker dialog is also Phase B2 scope (new component `FoldioFolderPickerDialog`).

---

## Drift from current implementation

Source: `composeApp/src/commonMain/kotlin/com/plcoding/foldio/core/designsystem/components/FoldioFolderTreeDrawer.kt` (139 LOC, dated pre-2026-05-07).

Each row below is a Phase B2 punch-list item for presentation-dev.

| # | Current code | Revised Figma | Severity | Phase B2 action |
|---|---|---|---|---|
| D1 | `FolderTreeNode(id, name, depth, isExpanded, hasChildren)` — indented tree model | By-level drill-down — single flat list per level + header carrying a breadcrumb | **CRITICAL** | Replace the data type. Suggested new types: `FolderEntry(id, name, isDisabled = false, isSelected = false)` for rows, plus a separate `FolderTreeHeader(state = Root or Nested(breadcrumbCrumbs))`. The `depth` and `isExpanded` fields disappear. |
| D2 | LazyColumn with per-row indent `(16 + depth * 16).dp` | Flat list, no indent | **CRITICAL** | Remove the `depth * 16dp` padding math. All rows have the same `start=8dp` inset. |
| D3 | Expand/collapse chevrons (`KeyboardArrowDown` / `KeyboardArrowRight`) clickable per-row | No expand/collapse — entire row is clickable, drill-down is full-screen-replace within the panel | **CRITICAL** | Delete `onToggleExpand` callback. `onFolderClick` becomes the single row callback, semantically "drill into this folder". Parent controls the level → loads children → re-renders the same drawer with a new entries list + new header state. |
| D4 | Panel has **no** corner radius, **no** outer padding, **no** background-surface contrast | Panel is `#1A1A1F` (one step darker than the dialog surrounding it), `16dp` corner, `12dp` padding, rendered as a rounded card | **MAJOR** | Wrap the LazyColumn in a `Surface(shape = RoundedCornerShape(16.dp), color = colorScheme.surfaceContainer)` with `Modifier.padding(12.dp)` inside. |
| D5 | Rows have **no** corner radius, no inter-row vertical gap | Rows are `10dp` rounded with `4dp` vertical gap | **MAJOR** | Add `Modifier.clip(RoundedCornerShape(10.dp))` to each row and `verticalArrangement = Arrangement.spacedBy(4.dp)` to the LazyColumn. |
| D6 | Section header literal text is `"FOLDERS"` (all caps), `labelSmall`, with hardcoded padding `start=16, top=16, bottom=8` | Header in `State=Root` is `"Folders"` (sentence case) + a `create_new_folder` icon-button right-aligned. `State=Nested/Loading/Invalid` swaps "Folders" for the `FoldioBreadcrumb` component, also right-aligned with the icon-button. | **MAJOR** | Replace the `sectionHeader: String?` param with a sealed `FolderTreeHeader` state class. Add an `onCreateFolder: () -> Unit` callback for the right-aligned icon-button. |
| D7 | Selected-row treatment: background `primary.copy(alpha=0.16f)` + trailing `Check` icon + name tinted `primary` | Figma master ships **no `Selected` variant** for the tree-drawer rows. The current "selected" UX is only meaningful for the tablet-rail consumer (current scope) and the picker shows no selected state at all. | **MAJOR** + **Figma gap** | Keep a softer selected treatment for the tablet rail (drop the trailing Check; use `primary.copy(alpha=0.12f)` background + icon-tint). For the picker, remove selected-state entirely. Flag the Figma gap for the design lead. |
| D8 | Trailing affordance: `Check` only when selected, nothing otherwise | Trailing `chevron_right` on every enabled row (drill-down affordance), or `lock` on disabled rows in Invalid state | **CRITICAL** | Replace the conditional `Check` with an always-present `KeyboardArrowRight` (or Material `chevron_right`). Add `isDisabled` to the row, which swaps the chevron for a `Lock` icon and applies `alpha=0.4`. |
| D9 | Folder icon is `Icons.Default.Folder` at 18sp, tinted `primary` always | Figma uses 20sp at `#F0F0F7` (= onSurface), NOT `primary`. The primary-blue tint in the current code is a long-standing bug. | **MINOR** | Change tint to `colorScheme.onSurface` and size to 20sp. |
| D10 | `HorizontalSpacer(width = 4.dp)` between chevron and folder icon, then `width = 8.dp` between icon and text | Figma uses a single `8.dp` gap between folder icon and text; no leading chevron in front of the folder icon | **MAJOR** | Once D3 lands (chevron column removed), this becomes simpler: 8dp gap, folder icon, 8dp gap, text, weighted spacer, trailing chevron/lock. |
| D11 | No loading state | Figma `State=Loading` ships 4 skeleton rows (40dp tall, 18×18 leading skel-icon at `#2D2D35`, varying-width skel-line `Medium/Long/Short/Medium`) | **MAJOR** | Add `FoldioFolderTreeDrawer(state: TreeState)` where `TreeState` is sealed `Loading`, `Loaded(entries)`, `Invalid(entries, disabledIds)`. Reuse the existing `FoldioSkeletonRow` if it exists; if not, build one as a small DS sibling. |
| D12 | No error state | Figma `State=Invalid` exists for the picker only — for the master, treat the same row-by-row `isDisabled` flag with the `lock` icon. No separate "error" surface. | **MAJOR** | Covered by D8 + the `Invalid` discriminator in D11. |
| D13 | No breadcrumb in header | `State=Nested/Loading/Invalid` shows the `FoldioBreadcrumb` DS component in the header, with a 1dp `#2A2A32` border, 10dp corner, 15dp horizontal padding, `#1A1A1F` fill (matches panel) | **CRITICAL** | Compose breadcrumb into the header for non-Root states. Wire `breadcrumb` from the parent. |
| D14 | No `create_new_folder` action | Header carries a 28×28 icon-button with 6dp corner, `create_new_folder` material icon at 18sp `#4F8CF7` | **MAJOR** | Add `onCreateFolder` callback; show the icon-button in all states except when disabled (Loading shows it at `opacity=0.4`). |
| D15 | Existing golden `FoldioFolderTreeDrawerPreview_Folder tree drawer_3cfdecb3_0.png` shows indented `Documents > 2026 > Q1 / Q2` | New design has no indented tree | **CRITICAL** | Phase B3 deletes this golden and records 4 new ones (Root / Nested / Loading / Invalid). The legacy golden filename hash will change anyway once the `@PreviewTest` body changes. |
| D16 | No `FolderPicker` component at all in DS (`folder-picker.png` is a feature-owned construct today) | Figma promotes `FolderPicker` to a DS atom with 5 mode×state variants | **MAJOR** + **NEW** | Phase B2 ships a new `FoldioFolderPickerDialog` composable in `core/designsystem/components/`. Wraps `FoldioFolderTreeDrawer` + title + subtitle + create-here link + action row. The current feature-side implementation (if any) is promoted into DS. |

---

## Phase B2 contract (for presentation-dev)

When Phase B2 lands, the new `FoldioFolderTreeDrawer` should satisfy:

```kotlin
data class FolderEntry(
    val id: String,
    val name: String,
    val isDisabled: Boolean = false,   // Invalid-state row
    val isSelected: Boolean = false,   // Tablet rail only
)

sealed interface FolderTreeHeader {
    data object Root : FolderTreeHeader                          // shows "Folders" label
    data class Nested(val crumbs: List<BreadcrumbCrumb>) : FolderTreeHeader
}

sealed interface FolderTreeState {
    data class Loaded(val entries: List<FolderEntry>) : FolderTreeState
    data object Loading : FolderTreeState                        // 4 skeleton rows
}

@Composable
fun FoldioFolderTreeDrawer(
    header: FolderTreeHeader,
    state: FolderTreeState,
    onFolderClick: (folderId: String) -> Unit,
    onCreateFolder: () -> Unit,
    onBreadcrumbCrumbClick: (crumbIndex: Int) -> Unit,
    modifier: Modifier = Modifier,
)
```

The new `FoldioFolderPickerDialog` should satisfy:

```kotlin
sealed interface FolderPickerMode {
    data class Move(val itemCount: Int, val singleItemName: String? = null) : FolderPickerMode
    data object Read : FolderPickerMode  // upload destination
}

sealed interface FolderPickerState {
    data object Default : FolderPickerState
    data object Empty : FolderPickerState                        // Read mode only
    data object Loading : FolderPickerState
    data class Invalid(val message: String) : FolderPickerState  // Move mode only
}

@Composable
fun FoldioFolderPickerDialog(
    mode: FolderPickerMode,
    state: FolderPickerState,
    treeHeader: FolderTreeHeader,
    treeState: FolderTreeState,
    onFolderClick: (String) -> Unit,
    onBreadcrumbCrumbClick: (Int) -> Unit,
    onCreateFolderHere: () -> Unit,
    onPrimaryAction: () -> Unit,
    onCancel: () -> Unit,
)
```

API names are advisory — presentation-dev owns the final signatures.

---

## Pending Figma gaps (flag to design lead)

1. **No Selected-row variant** for FolderTreeDrawer rows. Tablet-rail consumer needs one — Phase B2 will ship a default treatment (`primary @ 0.12f` background) but the design lead should add a canonical variant.
2. **"Create folder here" inline-edit affordance** is not drawn anywhere. When the user taps the link, the row should turn into a text field with confirm/cancel. Borrow from `FoldioRenameDialog` (`1151:2608`) until Figma ships a dedicated frame.
3. **Breadcrumb dropdown** in the picker header — when the breadcrumb gets long, does it overflow into a `...` dropdown like the standalone breadcrumb (variant `1110:1606`)? Figma doesn't show this; assume yes and reuse the existing breadcrumb behavior.
4. **Error state for tree load failure** (network down, server 500) — Figma only ships Loading + Invalid (Invalid = row-level lock, not panel-level failure). The picker dialog needs a panel-level error variant with retry; flag this as a follow-up frame.

---

## Verification

Re-fetch on next audit (Phase B5):

```
mcp__figma__get_design_context(nodeId="2305:14279", fileKey="p3GmbWG5ZFgHFM4BzXHzCw")
mcp__figma__get_design_context(nodeId="2019:13338", fileKey="p3GmbWG5ZFgHFM4BzXHzCw")
mcp__figma__get_variable_defs(nodeId="2305:14223", fileKey="p3GmbWG5ZFgHFM4BzXHzCw")
```

If `get_variable_defs` starts returning non-empty entries, regenerate the Token vocabulary table — design may have promoted the raw hex into variables.
