# UPG-016 — Breadcrumb (1110:1606) + MovePicker dialog (2019:13338) fidelity pass

**Track:** DS Migration (Figma revision applied to already-shipped DS atoms)
**Branch:** `feature/breadcrumb-move-dialog-fidelity-pass`
**Owner:** presentation-dev (solo)
**Phase 2:** SKIPPED — Figma IS the input (design cache fetched 2026-05-15)

## Sources of truth

- Figma `1110:1606` — Breadcrumb (Default + Expanded variants)
- Figma `2019:13338` — FolderPicker (Move + Read modes × Default/Empty/Invalid/Loading states)
- Design cache: `docs/design-cache/breadcrumb-move-dialog.md`
- Screenshots: `docs/design-cache/breadcrumb-move-dialog-screenshots/`

## Why this pass

UPG-015 (PR #95) shipped a partial breadcrumb match — pill chrome correct, but
`Expanded` state never authored. UPG-014 (PR #94) migrated the move picker to a
dialog but the chrome was hand-rolled, not pixel-mapped against the revised
Figma. User feedback after #95 merge: **"current result is very poor"** for both
the breadcrumb and the move-folder dialog.

This pass closes the visual gap. No new business logic, no new ViewModel
surface, no API touches. Pure presentation + DS rework.

## Acceptance criteria

### A. Breadcrumb (Default state, all hosts)

- **A1** Pill background = `colorScheme.surface` (`#1a1a1f`).
- **A2** Border = 1dp `colorScheme.outlineVariant` (`#2a2a32`).
- **A3** Corner radius = 10dp.
- **A4** Inner padding: start 15dp, end 1dp, top/bottom 1dp.
- **A5** Gap between items = 4dp.
- **A6** Text = Inter Medium 13sp.
- **A7** Ancestor crumbs = `onSurfaceVariant` (`#8e8e9a`).
- **A8** Current (last) crumb = `onSurface` (`#f2f2f7`).
- **A9** Separator = `Icons.Default.ChevronRight` 14dp, **tint `colorScheme.outline` (`#6b7280`)** — currently wrong, fix.
- **A10** Overflow `…` placeholder uses Inter Medium 13sp `onSurfaceVariant` (matches A7).

### B. Breadcrumb (Expanded state — mobile only)

- **B1** New `expandable: Boolean = false` parameter. Default false preserves all current callers (tablet rail, dialog header).
- **B2** When `expandable=true` AND `path.size > 1`, current crumb is tappable; tap toggles a hoisted `expanded` state via `onExpandedChange`.
- **B3** Expanded affordance: a `expand_more` (KeyboardArrowDown) 14dp icon `colorScheme.onSurfaceVariant` rendered BELOW the current crumb when `expandable && !expanded`. (Figma shows the chevron-down hint on the Expanded variant — verify in Default state too; treat as expandable-host affordance.)
- **B4** Popover panel renders below the pill when `expandable && expanded`:
  - bg = `colorScheme.surfaceVariant` (`#222228`)
  - corner radius 16dp
  - shadow elevation 8dp
  - width 280dp
  - inner padding 6dp
  - anchored top = 4dp below pill, left = aligned with pill left (account for 1dp border)
- **B5** Popover rows (one per crumb in `path`, in order from Root to current):
  - height 40dp, padding 12dp horizontal / 10dp vertical, gap 10dp, corner 10dp
  - leading icon: `Icons.Filled.Home` 20dp for `id == null` (Root), `Icons.Filled.Folder` 20dp otherwise, tint `onSurfaceVariant` (unselected) or `primary` (selected)
  - label Inter Medium 14sp, tint `onSurface` (unselected) or `primary` (selected)
  - selected row: background `colorScheme.primary.copy(alpha=0.12f)`, trailing `Icons.Filled.Check` 18dp tinted `primary`
  - "selected" is the row whose `id == path.last().id` (the current folder)
  - tapping any row calls `onItemClick(item.id)` AND `onExpandedChange(false)`
- **B6** Tapping outside the popover dismisses (`onExpandedChange(false)`).
- **B7** When `expandable=false`, the popover, chevron-down hint, and current-crumb tap behavior are all suppressed. Ancestor crumbs remain navigable in both modes.

### C. Breadcrumb host wiring

- **C1** `FileBrowserAdaptiveContainer` (or wherever the file-browser breadcrumb renders) passes `expandable = (windowSizeClass == COMPACT)` so mobile gets expansion and tablet/landscape stays non-expandable.
- **C2** `FoldioFolderPickerDialog` / `FoldioFolderTreeDrawer` header pass `expandable = false`. The breadcrumb is reused visually but is never expandable inside the dialog.
- **C3** Expanded/expanded-change state is hoisted in the file-browser ViewModel or screen-level remember (not in the DS atom).

### D. MovePicker dialog visual chrome

- **D1** Dialog Surface bg = `colorScheme.surfaceVariant` (`#222228`) — currently uses `surfaceContainerHighest`; verify it resolves to the same hex or switch.
- **D2** Width = 340dp ✓ (current matches).
- **D3** Corner radius = 20dp ✓ (current matches).
- **D4** Padding = 20dp ✓ (current matches).
- **D5** Column gap = 14dp ✓ (current matches).
- **D6** Title Inter SemiBold 18sp `onSurface` ✓ (current matches).
- **D7** Subtitle Inter Regular 13sp `onSurfaceVariant` ✓ (current matches).

### E. FolderTreeDrawer inside dialog

- **E1** Drawer bg = `colorScheme.surface` (`#1a1a1f`), corner 16dp, padding 12dp ✓.
- **E2** Drawer **fixed height** — 349.5dp for Default/Invalid, 245.5dp for Loading. Currently intrinsic; add `Modifier.height(349.dp)` / `Modifier.height(246.dp)`.
- **E3** Drawer width matches dialog inner width (`300dp` after dialog 20dp padding); currently `width(PanelWidth = 280.dp)` — change `FoldioFolderTreeDrawer` to accept fill-width via modifier when hosted in the dialog (don't break standalone callers). Practically: drop the hardcoded `.width(PanelWidth)` in favor of consumer-provided modifier, with PanelWidth applied as a default-arg via the modifier chain at the standalone call site (none today — only the dialog hosts it). **Action:** remove `.width(PanelWidth)` from `FoldioFolderTreeDrawer` and let callers pass `Modifier.width(...)` or `fillMaxWidth()`.
- **E4** Folder rows match Figma `2305:14267..14275`:
  - h 40dp, gap 8dp, padding-start 8dp, padding-end 10dp, padding-vertical 10dp, corner 10dp ✓
  - leading icon `Icons.Default.Folder` 20dp tint `onSurface` ✓
  - label Inter Medium 14sp `onSurface` ✓
  - trailing `chevron_right` 16dp tint `onSurfaceVariant` ✓
- **E5** Locked row (Invalid state, source folder): row opacity 0.4, trailing `Icons.Default.Lock` 14dp tint `onSurfaceVariant` ✓ (verify).
- **E6** Skeleton rows (Loading): keep existing private skeleton; verify widths roughly match Figma's Short/Medium/Long variations.

### F. "Create folder here" inline action

- **F1** Inline row appears BETWEEN drawer and footer in Default/Invalid Move states + Read/Default state (NOT in Read/Empty which has its own button row).
- **F2** Row chrome:
  - intrinsic width (NOT fill), padding 12dp horizontal / 8dp vertical, gap 8dp, corner 10dp, items-center
  - leading `Icons.Default.CreateNewFolder` 18dp tint `primary` (`#4f8cf7`)
  - label "Create folder here" Inter SemiBold 13sp tint `primary`
  - path hint trailing the label: `in /Work/Projects` etc. — JetBrains Mono Regular 11sp tint `onSurfaceVariant` (use the standard project font fallback if JetBrains Mono unavailable in resources)
- **F3** In Loading state the row exists but at `alpha = 0.4f` and is not clickable.
- **F4** **Currently the drawer's header `create_new_folder` icon-button is the only entry point.** This pass ADDS the inline "Create folder here" row per Figma. Both entry points should call `onCreateFolder`. We may keep the header icon-button as well, OR remove it and rely solely on the inline row — the Figma DOES show both (header icon-button inside drawer + inline row outside). **Decision: keep both**, they're two distinct affordances per Figma.

### G. Invalid-state warning banner

- **G1** Banner renders INSIDE the dialog body (between "Create folder here" row and footer), NOT as a snackbar.
- **G2** Banner chrome:
  - bg `extended.warning.copy(alpha=0.1f)`
  - border 1dp `extended.warning.copy(alpha=0.3f)`
  - corner 10dp
  - padding 12dp horizontal / 10dp vertical
  - fill width
  - leading `Icons.Default.Warning` 16dp tint `extended.warning`
  - label Inter Regular 12sp tint `extended.warning`, message = the `Invalid(message)` payload
- **G3** Currently this is already wired in `InvalidWarningBanner` — verify it matches and is ordered correctly (after "Create folder here", before footer).

### H. Footer buttons

- **H1** Layout: Row `fillMaxWidth`, gap 10dp, `Arrangement.End`, items-center ✓.
- **H2** Cancel button — width 120dp, height 40dp, corner 12dp, Inter SemiBold 15sp `onSurface`, background `Color.Transparent` (ghost). ✓
- **H3** Primary button — width 140dp, height 40dp, corner 12dp, Inter SemiBold 15sp `onPrimary`, background `colorScheme.primary` ✓.
- **H4** Primary label: "Move" (Move mode) / "Upload here" (Read mode) ✓.
- **H5** Primary disabled state — `alpha = 0.38f` when `primaryEnabled = false`. ✓
- **H6** Read/Empty action row — replace single Cancel with `Upload to Root` ghost (140dp) + `Create folder` primary (140dp). ✓ (already implemented).

### I. Goldens

- **I1** Add a new `FoldioBreadcrumb` golden in Expanded state (mobile path).
- **I2** Re-record any existing breadcrumb goldens whose chevron tint changes (A9).
- **I3** Re-record `FoldioFolderPickerDialog` Move/Default, Move/Invalid, Read/Default, Read/Loading goldens with the inline "Create folder here" row + fixed drawer height.

## Regression risk register

| Risk | Likelihood | Mitigation |
|---|---|---|
| Removing `.width(PanelWidth)` from `FoldioFolderTreeDrawer` breaks the tablet rail consumer | Med | The rail consumer uses `Modifier.width(...)` in its own host; verify before/after. Audit `FileBrowserAdaptiveContainer` for the rail width source. |
| Chevron-down expand affordance pushes pill height above 37.5dp on Default state | Low | Render the chevron-down as an absolutely-positioned overlay (Box with chevron at bottom-center) OR omit it on Default state when `expandable=false`. Match Figma: only render on Expanded variant. |
| Tablet rail breadcrumb begins to expand because someone forgets `expandable=false` | Low | Default value is `false`; only the mobile file-browser path opts in. Add a code-review checklist note. |
| Mobile rail in COMPACT (none exists today — rail hides) | None | n/a |
| New JetBrains Mono font dependency | Low | Fall back to existing monospace token if not bundled; the visual diff allowance covers this. |
| Goldens for tablet rail (which uses the breadcrumb) shift | Med | Re-record + verify diff is purely the chevron-tint change, not layout. |

## Out of scope (deferred)

- Issue #89 — rail click events not firing (separate iteration).
- Issue #90 sibling-folder dropdown that opens when tapping a non-current crumb — UPG-016 ships the Expanded variant on the current crumb only. Sibling-picker per ancestor crumb is a separate UX (and a separate Figma node, not the `Expanded` variant of `1110:1606`).
- WARN-001 from UPG-014 — `MovePickerEvent.ShowError` silent drop. Tracked.
- NOTE-004 from UPG-014 — stale comment cleanup.

## Acceptance shape (Phase 7)

Track: DS Migration → verdict format: **APPLIED** / INCOMPLETE.

- Delta items A1–H6 applied ✓ or specific gap noted.
- Pixel diff against the two Figma PNGs ≤ visual-loop threshold (30, per `feedback_visual_loop_three_way_gate`).
- Three-way diff per `kmp-visual-comparison`: Figma↔App, Golden↔App, Figma↔Golden.
- Zero non-MINOR drift findings from designer audit.
- No regression in existing breadcrumb / dialog goldens beyond the documented chevron-tint and chrome changes.
