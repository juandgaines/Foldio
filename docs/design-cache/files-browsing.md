# Files Browsing — Design Cache

**Date:** 2026-05-07 (visual-audit `goldens:` block added 2026-05-13)
**Figma file key:** `p3GmbWG5ZFgHFM4BzXHzCw`
**Feature node:** `1139:1595` — `Browse — v2 · Screens rebuilt with new DS components`
**Deep link:** https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1139-1595
**Spec:** `docs/spec-sections/002-file-folder-management-spec.md`
**Screenshot directory:** `docs/design-cache/files-browsing-screenshots/` (see "Screenshot capture caveat" below)

> **Stale notice (2026-05-13).** This cache predates the revised Figma scope captured in
> [`plans/happy-doodling-dolphin.md`](../../../.claude/plans/happy-doodling-dolphin.md)
> Phase C. The frame `1139:1595` now covers ~50 states (drag-to-move, copy/paste,
> move-to picker, name-collision, multi-file delete + bulk partial outcome,
> sort/filter sheet, pagination, skeleton, sync badges, download states,
> partial-error rows) — not just the 7 phone-portrait screens captured below.
> Phase C re-fetches `1139:1595` and rewrites this file with the full state matrix.
> Until then, the `goldens:` block below is partial.

## goldens

Naming bridge per `kmp-visual-comparison` SKILL.md Phase 1. One entry per captured state mapping the Figma screenshot to its Compose `@PreviewTest` golden. `composeGolden: null` means the golden hasn't been recorded yet — that state runs only the Figma↔ADB leg in Phase 4 until a golden lands.

```yaml
goldens:
  - state: "List view (default)"
    figmaScreenshot: "docs/design-cache/files-browsing-screenshots/01-list-view.png"
    composeGolden: null  # Phase C — golden coverage missing
  - state: "Grid view"
    figmaScreenshot: "docs/design-cache/files-browsing-screenshots/02-grid-view.png"
    composeGolden: null  # Phase C — golden coverage missing
  - state: "Context menu (file)"
    figmaScreenshot: "docs/design-cache/files-browsing-screenshots/03-context-menu.png"
    composeGolden: null  # Phase C — golden coverage missing
  - state: "Multi-select"
    figmaScreenshot: "docs/design-cache/files-browsing-screenshots/04-multi-select.png"
    composeGolden: null  # Phase C — golden coverage missing
  - state: "Empty state"
    figmaScreenshot: "docs/design-cache/files-browsing-screenshots/05-empty-state.png"
    composeGolden: "androidApp/src/screenshotTestDebug/reference/com/plcoding/foldio/screenshots/FileManagementScreenshotsKt/FileBrowserEmptyDarkPreview_FileBrowser - Empty - Dark_52f27971_0.png"
  - state: "Rename dialog"
    figmaScreenshot: "docs/design-cache/files-browsing-screenshots/07-rename-dialog.png"
    composeGolden: null  # Phase C — golden coverage missing
  - state: "Breadcrumb dropdown"
    figmaScreenshot: "docs/design-cache/files-browsing-screenshots/08-breadcrumb-dropdown.png"
    composeGolden: null  # Phase C — golden coverage missing
  - state: "Move picker (expanded)"
    figmaScreenshot: null  # captured at Phase C re-fetch
    composeGolden: "androidApp/src/screenshotTestDebug/reference/com/plcoding/foldio/screenshots/FileManagementScreenshotsKt/MovePickerExpandedDarkPreview_MovePicker - Expanded - Dark_cbe60166_0.png"
  - state: "Offline state"
    figmaScreenshot: null  # captured at Phase C re-fetch
    composeGolden: "androidApp/src/screenshotTestDebug/reference/com/plcoding/foldio/screenshots/FileManagementScreenshotsKt/FileBrowserOfflineDarkPreview_FileBrowser - Offline - Dark_a8b89fe5_0.png"
```

Coverage today: 8 states tracked, **3 have goldens**, **5 missing**. Phase C inventory will expand this to the full ~50-state matrix and surface the gap to Phase E.

---

## Mode + DS notices (read first)

> **Dark mode only — light deferred.** Light variants are descoped for this
> iteration. Reuse `ColorScheme.extended.*` tokens as-is; do not block on missing
> light frames. The Figma feature node is rendered in dark only.

> **DS source of truth.** Component shapes, dimensions, variant matrices, and
> tokens come from `docs/design-cache/ds-components-inventory.md`. Where a
> screen mock here disagrees with the inventory, the inventory wins. This file
> only references DS components by name + node ID; it does not redefine them.

> **Screenshot capture caveat.** The Figma MCP `get_screenshot` returned
> short-lived URLs in this dispatch but the agent had no shell to `curl` them
> to disk. Per-screen PNG references below point at the directory path; devs
> should re-fetch by running `mcp__figma__get_screenshot` against the listed
> node IDs and saving to `files-browsing-screenshots/<name>.png`. The Figma
> deep links per screen are the authoritative live reference.

> **Coverage note.** The full feature node is too large for a single MCP call
> in this environment (`get_design_context` and `get_metadata` exceeded the
> token cap on `1139:1595`). Phone-portrait Row 1 (screens 1–5) and three
> screens of Row 2 (screen 7 Rename dialog, screen 8 Breadcrumb dropdown) were
> captured directly. Per the title text on `1139:1597`, this feature
> **mirrors the 11 screens of legacy `8:2`** using the new DS components,
> meaning screens 6, 9, 10, 11 exist on the canvas but their direct node IDs
> were not enumerable in this dispatch — see "Unresolved nodes" at bottom.

---

## Token vocabulary (dark)

These are the dark-only tokens observed on the new DS components — see the
inventory's "Token vocabulary" table for the canonical list. Files browsing
reuses every value below from `core/designsystem/Theme.kt` /
`FoldioColors.kt` / `MaterialTheme.colorScheme.extended.*`.

| Role | Hex (dark) | Where it appears in Files browsing |
|---|---|---|
| `background` (screen base) | `#0F0F11` | Every screen body |
| `surface` (rows, app bar, breadcrumb chip) | `#1A1A1F` | `app-bar / browse`, `file-list-item · v2`, `breadcrumb` chip |
| `surfaceVariant` | `#222228` | `item-actions-sheet`, `rename-dialog`, sort-filter sheet, breadcrumb dropdown menu |
| `outline` (divider) | `#2A2A32` | Row separators, sheet handle |
| `onSurface` (primary text) | `#F2F2F7` | File/folder names, breadcrumb current, app-bar title |
| `onSurfaceVariant` (secondary text) | `#8E8E9A` | Modified-date, size, breadcrumb crumbs, sort-filter summary |
| `primary` (CTA) | `#4F8EF7` | FAB, sort-filter chip selected, multi-select counter active |
| `error` | `#F24D4D` | Destructive actions in `item-actions-sheet`, rename validation error |

Spacing tokens observed: `8dp`, `12dp` (row inset), `16dp`, `24dp`. Radii:
`12dp` for chips/buttons, `16dp` for sheets, `24dp` for dialogs.

---

## Cross-spec linkage

- Browse list (screens 1, 2): AC-002.1 — folder navigation, AC-002.2 — file list display.
- Sort + filter chip / sheet (`sort-filter-summary` + `sort-filter-sheet`): AC-002.6 — sort by name/date/size, filter by type. See `docs/backend-api/03-items.md` query params.
- Context menu (screen 3): AC-002.4 — per-item actions (rename, move, delete, share, info).
- Multi-select (screen 4): AC-002.5 — batch ops (move, delete) — see `feedback_batch_move_async.md`.
- Empty state (screen 5): AC-002.7 — empty folder UX with create-folder CTA.
- Move picker (screen 6 — uses `folder-tree-drawer`): AC-002.4.b — move target selection.
- Rename dialog (screen 7): AC-002.4.a — inline rename with collision validation.
- Breadcrumb dropdown (screen 8): AC-002.1.b — long-path navigation.
- Tablet rail / drawer (screens 9–11 expected): AC-002.8 — adaptive layout.

---

## Screens

Listed in Figma canvas order. Screen counter follows the `# · Name` text label
that the Figma frames carry.

### Screen 1 · List View · Phone Portrait

- **Figma node:** `1139:1601` (inner artboard `1139:1603`)
- **Deep link:** https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1139-1601
- **Screenshot:** `files-browsing-screenshots/01-list-view.png`
- **Layout (top → bottom, all dp):**
  - status bar (44h)
  - `app-bar / browse` — node ref `1123:1636` from inventory (56h, full width)
  - `breadcrumb` — node ref `1110:1606`, position (12, 108), single-line variant 240×38
  - `sort-filter-summary` — node ref `1988:13021`, position (12, 154), 178×36
  - `list` frame at y=197.5, full width 390×568, padded 16dp inset on rows
    - 7 × `file-list-item · v2` (node ref `1375:8169`), each 358×72, 8dp gap baked into the row
  - `fab` — node ref `813:265`, 56×56 at (318, 715)
  - `bottom-nav` — node ref `1052:763` / `971:399`, 78h at y=787
- **State drawn:** populated, no selection, no offline banner.
- **DS components used:** `app-bar / browse`, `breadcrumb`, `sort-filter-summary`, `file-list-item · v2`, `fab`, `nav` (bottom-bar variant).

### Screen 2 · Grid View · Phone Portrait

- **Figma node:** `1139:1727` (artboard `1139:1729`)
- **Deep link:** https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1139-1727
- **Screenshot:** `files-browsing-screenshots/02-grid-view.png`
- **Layout:**
  - Same status bar / `app-bar / browse` / `breadcrumb` / `sort-filter-summary` stack as screen 1.
  - `grid` frame at y=197.5, 2-column, 16dp horizontal padding, 12dp gap.
    - 7 × `grid-card` (node ref `1120:1608`), each 170×170, with `sync-badge` overlay support per inventory.
  - `fab` and `bottom-nav` identical to screen 1.
- **State drawn:** populated. Variant difference from screen 1 is the body region (grid vs list).
- **DS components used:** `grid-card` is the headline addition (variants=4 per inventory).

### Screen 3 · Context Menu · Phone Portrait

- **Figma node:** `1139:1847` (artboard `1139:1849`)
- **Deep link:** https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1139-1847
- **Screenshot:** `files-browsing-screenshots/03-context-menu.png`
- **Layout:**
  - Same upper stack as screen 1.
  - 4 × `file-list-item · v2` rows visible above sheet.
  - Full-screen `scrim` rectangle (`1139:1915`) — opacity per surface scrim token.
  - `item-actions-sheet` (node ref `1150:2627`), position (0, 404), 390×461.
    - Sheet variant `Kind=File` (per inventory the component has `Kind=File` and `Kind=Folder` variants).
- **State drawn:** sheet open over a populated list; the row that triggered the action is presumed highlighted but the master sheet doesn't drive that — see `file-list-item · v2` Variant matrix (75 variants) for the focused row state.
- **DS components used:** `item-actions-sheet`.

### Screen 4 · Multi-select · Phone Portrait

- **Figma node:** `1139:1954` (artboard `1139:1956`)
- **Deep link:** https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1139-1954
- **Screenshot:** `files-browsing-screenshots/04-multi-select.png`
- **Layout:**
  - status bar (44h)
  - `app-bar / browse` (56h) — in selection mode (per inventory variant matrix the
    app-bar has 4 states; multi-select swaps the leading icon to ✕ and the title
    to a count)
  - **No breadcrumb** in multi-select (row at y=108 jumps straight into list)
  - `list` frame, 6 × `file-list-item · v2` rows showing mixed selection (some
    rows in `selection=Selected` variant, some in `selection=None`)
  - `bottom-nav` at y=787 — note the **FAB is hidden** in this mode
- **State drawn:** active multi-select, partial selection.
- **DS components used:** `file-list-item · v2` Selected variant + the
  multi-select variant of `app-bar / browse`.
- **Spec:** AC-002.5 — batch ops via async path (see
  `feedback_batch_move_async.md`).

### Screen 5 · Empty State · Phone Portrait

- **Figma node:** `1139:2064` (artboard `1139:2066`)
- **Deep link:** https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1139-2064
- **Screenshot:** `files-browsing-screenshots/05-empty-state.png`
- **Layout:**
  - Standard upper stack (status bar, `app-bar / browse`, `breadcrumb`,
    `sort-filter-summary`)
  - `empty-state` (node ref `813:324`, variant `Scenario=EmptyFolder`),
    240×160 centered at (75, 336)
  - `fab` and `bottom-nav` retained.
- **State drawn:** logged-in user, valid folder, zero items.
- **DS components used:** `empty-state` (5 declared scenarios per inventory).

### Screen 6 · Move Picker · Phone Portrait

- **Figma node:** **NOT RESOLVED IN THIS DISPATCH** — see "Unresolved nodes".
- **Expected layout per the feature title text:** uses `folder-tree-drawer`
  (node ref `1114:1579` per inventory, marked `yes (NEW)` for drift).
- **Spec:** AC-002.4.b move-target picker.

### Screen 7 · Rename (Dialog) · Phone Portrait

- **Figma node:** `1140:2125` (artboard `1140:2127`)
- **Deep link:** https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1140-2125
- **Screenshot:** `files-browsing-screenshots/07-rename-dialog.png`
- **Layout:**
  - Standard upper stack with 4 visible `file-list-item · v2` rows.
  - Full-screen `scrim` (`1140:2214`).
  - `rename-dialog` (node ref `1151:2608`), 320×216 at (35, 293) — variants=3 per
    inventory (idle / typing / collision-error).
  - `bottom-nav` retained beneath scrim.
- **State drawn:** dialog open, presumed default variant (idle text input).
- **DS components used:** `rename-dialog`.

### Screen 8 · Breadcrumb Dropdown · Phone Portrait

- **Figma node:** `1140:2225` (artboard `1140:2227`)
- **Deep link:** https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1140-2225
- **Screenshot:** `files-browsing-screenshots/08-breadcrumb-dropdown.png`
- **Layout:**
  - status bar + `app-bar / browse`.
  - `breadcrumb` expands to **dropdown variant**: width 280, height 217.5 at
    (12, 108) — the breadcrumb component declares 2 variants per inventory; this
    is the long-path expanded one.
  - `list` slides down to y=154 with 3 visible rows.
  - `fab` (318, 715), `bottom-nav` (y=787).
- **State drawn:** breadcrumb dropdown menu open over the list.
- **DS components used:** `breadcrumb` expanded variant.

### Screens 9–11 · Tablet/Landscape variants

- **Figma nodes:** **NOT RESOLVED IN THIS DISPATCH** — see "Unresolved nodes".
- **Expected per title text:** mirror legacy `8:2` so ~3 adaptive layouts —
  Phone Landscape, Tablet Portrait, Tablet Landscape — each using the `nav`
  rail/drawer variants and the `app-bar / browse` adapted-width.
- **Spec:** AC-002.8 adaptive layout.

---

## Drift / DSM blockers

Components used by this feature that the inventory flagged as drifted or
NEW (i.e. not yet implemented in code, or known mismatched):

| DS component | Drift flag | Used by screens |
|---|---|---|
| `app-bar / browse` (`1123:1636`) | `?` | All screens |
| `breadcrumb` (`1110:1606`) | `?` | 1, 2, 5, 7, 8 (expanded) |
| `sort-filter-summary` (`1988:13021`) | `yes (NEW)` | 1, 2, 5, 7 |
| `sort-filter-sheet` (`1152:2587`) | `yes (NEW)` | (sheet variant — when summary is tapped) |
| `file-list-item · v2` (`1375:8169`) | `yes` (75 variants) | 1, 3, 4, 7, 8 |
| `grid-card` (`1120:1608`) | `yes (NEW)` | 2 |
| `item-actions-sheet` (`1150:2627`) | `?` (Kind=File / Kind=Folder) | 3 |
| `rename-dialog` (`1151:2608`) | `?` (3 variants) | 7 |
| `folder-tree-drawer` (`1114:1579`) | `yes (NEW)` | 6 (move picker) |
| `fab` (`813:265`) | `yes` | 1, 2, 5, 8 |
| `nav` (`1052:763`) | `yes` (9 variants — bottom/rail/drawer) | 1, 2, 4, 5, 8 + tablet/landscape |
| `empty-state` (`813:324`) | `?` (5 scenarios) | 5 |

**Pipeline impact.** Every NEW-flagged component above blocks the corresponding
screen — file these as DSM tasks before scheduling Wave 2 v2 retrofit. Per the
inventory: "File mismatches as DSM tasks through the agent team
(`kmp-improvement-pipeline`), not as ad-hoc fixes inside feature branches."

---

## Unresolved nodes

The following Figma frames are visible from the feature title text
(`1139:1597`: "Mirrors the 11 screens of 8:2 …") but their node IDs were not
enumerable in this dispatch because the `1139:1595` subtree exceeds the MCP
token cap and surrounding-ID probing returned `invalid` for non-contiguous
spans:

- Screen 6 · Move Picker
- Screens 9–11 · adaptive (phone landscape, tablet portrait, tablet landscape)

**To unblock:** run `get_metadata` against `1139:1595` from a session with a
larger context window, or open the file in the Figma desktop app to inspect
the row 2 strip frame ID directly. Once IDs are known, append them here under
new "Screen N" sections — the structural pattern will mirror screens 1–5
plus a `nav` rail/drawer swap for the tablet variants (per the Search and
Recents feature nodes which both have `nav` width=72 for phone-landscape and
width=232 for tablet-drawer).

**2026-05-07 dispatch update.** A second attempt to enumerate screens 6 and
9–11 from a tool surface limited to Read/Write/Edit/Grep/Glob (no Bash) also
failed:

- `get_metadata(1139:1595)` → 107,785 chars on a single JSON line, dumped to
  `tool-results/mcp-figma-get_metadata-1778167952437.txt`.
- `Grep` confirms `screen · 6 ·`, `screen · 9 ·`, `screen · 10 ·`,
  `screen · 11 ·` all exist inside that dump (so the four unresolved screens
  are real frames, not aspirational), but `Grep` emits
  `[Omitted long matching line]` instead of printing the surrounding
  `id="...:..."` attribute, and `Read` rejects a single line over 25k tokens.
- Sequential `get_metadata` probes against IDs immediately after screen 8
  (`1140:2303`, `1140:2305`, `1140:2350`, `1147:2700`) all returned
  `invalid node ID`, so probing without a known starting point is not viable.

**Still unresolved — needs human input.** Either a Bash-equipped dispatch
(`jq` over the dumped file) or a reviewer pasting the four screen node IDs
from the Figma desktop app will unblock these.

---

## Provenance — screenshot + tree URLs (captured 2026-05-07)

Screenshots are short-lived URLs (~7 days from issue). Tree JSONs are saved
unmodified to `files-browsing-trees/`. To materialize the PNGs to disk, run:
`bash docs/design-cache/files-browsing-screenshots/_DOWNLOAD.sh`. If the URLs
have expired, re-fetch via `mcp__figma__get_screenshot` against the listed
node IDs.

| Filename | Node ID | Screenshot URL | Tree JSON |
|---|---|---|---|
| 01-list-view.png | 1139:1601 | https://www.figma.com/api/mcp/asset/05dde918-13a0-481a-8e3b-e792ced08958 | `files-browsing-trees/01-list-view.json` |
| 02-grid-view.png | 1139:1727 | https://www.figma.com/api/mcp/asset/6b25e02d-f49c-4455-9493-4a589c44fca9 | `files-browsing-trees/02-grid-view.json` |
| 03-context-menu.png | 1139:1847 | https://www.figma.com/api/mcp/asset/dc7e7b6b-3375-4756-9acf-4586036ba713 | `files-browsing-trees/03-context-menu.json` |
| 04-multi-select.png | 1139:1954 | https://www.figma.com/api/mcp/asset/4fd62ab9-8821-4aed-ac99-a7e8b4d6d869 | `files-browsing-trees/04-multi-select.json` |
| 05-empty-state.png | 1139:2064 | https://www.figma.com/api/mcp/asset/08b53870-8f9a-4d6e-8bd1-91c122ba1123 | `files-browsing-trees/05-empty-state.json` |
| 07-rename-dialog.png | 1140:2125 | https://www.figma.com/api/mcp/asset/40dcde0d-6737-402d-924a-434f21a7de68 | `files-browsing-trees/07-rename-dialog.json` |
| 08-breadcrumb-dropdown.png | 1140:2225 | https://www.figma.com/api/mcp/asset/d9c11c6a-1ef0-4480-a18d-a73add772e11 | `files-browsing-trees/08-breadcrumb-dropdown.json` |

Screens 06 (Move Picker) and 09–11 (adaptive) — see "Unresolved nodes" above.
