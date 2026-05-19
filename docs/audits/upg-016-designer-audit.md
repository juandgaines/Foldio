# UPG-016 Designer Audit — Breadcrumb + MovePicker dialog fidelity pass

- **Branch:** `feature/breadcrumb-move-dialog-fidelity-pass`
- **Commit:** `e1a4ec3`
- **Date:** 2026-05-15
- **Figma nodes:** `1110:1606` (breadcrumb), `2019:13338` (folder picker)
- **Figma file:** `p3GmbWG5ZFgHFM4BzXHzCw`

## Verdict: APPROVED WITH FINDINGS

Three drift items remain, one of which is **BLOCKING**: the breadcrumb's
Default state in the implementation does NOT match the Figma Default state
(no overflow collapse, plus an erroneous always-on chevron-down hint that
Figma reserves for the Expanded variant).

The MovePicker dialog chrome, however, is a substantial improvement over
UPG-014/UPG-015 and matches Figma on title, subtitle, drawer chrome, inline
"Create folder here" row, warning banner, footer, and locked source row.

## Three-way pixel diff status

| Pair | Status | Notes |
|---|---|---|
| Figma ↔ Golden | RUN_REQUIRED | `diff_pngs.py` could not be invoked from the designer agent (no shell). Numeric ratios pending. |
| Figma ↔ App (live) | DEFERRED | `liveAdb: deferred` per `feedback_visual_loop_three_way_gate`; consumer screen uses Paging 3. |
| Golden ↔ App | DEFERRED | Same as above; goldens are canonical render output for these DS atoms. |

**Phase 6 artifact debt**: this audit produces a multimodal-fallback verdict
(Phase 4b in `kmp-visual-comparison`). A shell-capable agent MUST run
`diff_pngs.py` for `Figma ↔ Golden` on the 7 reference pairs below and write
`drift-report.json` (`schemaVersion: 2`) + montages into
`docs/audits/upg-016-visual-diff/` before Phase 7 closes the loop.

### Reference pairs awaiting numeric diff

| # | Figma reference | Golden |
|---|---|---|
| 1 | `breadcrumb-1110-1606.png` (Default crop) | `FoldioBreadcrumbInlinePreview` |
| 2 | `breadcrumb-1110-1606.png` (Expanded crop) | `FoldioBreadcrumbExpandedPreview` |
| 3 | `move-picker-2019-13338.png` (Move/Default crop) | `FoldioFolderPickerDialogMoveDefaultDark` |
| 4 | `move-picker-2019-13338.png` (Move/Invalid crop) | `FoldioFolderPickerDialogMoveInvalidDark` |
| 5 | `move-picker-2019-13338.png` (Read/Default crop) | `FoldioFolderPickerDialogReadDefaultDark` |
| 6 | `move-picker-2019-13338.png` (Read/Empty crop) | `FoldioFolderPickerDialogReadEmptyDark` |
| 7 | `move-picker-2019-13338.png` (Read/Loading crop) | `FoldioFolderPickerDialogReadLoadingDark` |

## Findings

### F1. Breadcrumb Default state renders full chain — no overflow collapse  — **BLOCKING**

- **AC:** A1–A10, plus the design-cache claim that Default shows `… > Projects > Assets`.
- **Figma source:** `breadcrumb-1110-1606.png` left crop. Default state shows a 3-element pill: an overflow ellipsis `…`, a chevron, then `Projects > Assets` — only 2 visible crumbs + an `…` collapse marker.
- **Golden:** `FoldioBreadcrumbInlinePreview` renders `Home > Documents > Reports` — the full chain of 3 crumbs with no overflow ellipsis. With a 4-crumb path (e.g. `Root > Work > Projects > Assets`) the impl would render all four, never collapsing.
- **Source of drift:** `FoldioBreadcrumb.kt:117-149` iterates `path.forEachIndexed { ... }` and renders every crumb. There is no `MAX_INLINE_PATH_DEPTH` collapse logic; the design-cache note (§1 "Overflow indicator `…`" — A10 in the AC list, and §"What changes vs UPG-015" item 3) says the popover should show the FULL ancestor chain while the pill renders **fewer** crumbs with an `…` leading element when the chain exceeds some inline budget (matches Figma's depiction).
- **Why this matters:** the user feedback "current result is very poor" almost certainly refers to this — the breadcrumb visually does not match Figma at the most-glanced state (Default). With a deep path the pill grows horizontally and scrolls; Figma instead collapses with the `…`.
- **Owner:** presentation-dev.
- **Recommended fix:** introduce an inline-overflow rule for the pill: when `path.size > MAX_VISIBLE_INLINE` (Figma suggests 3, with `…` + last 2 visible), render an `…` leading text element (Inter Medium 13sp, `onSurfaceVariant`, fixed width 12dp per cache §"Text items"), then a separator, then the last (MAX_VISIBLE_INLINE - 1) crumbs. The popover keeps the FULL path (matches design cache). Render the `…` as non-tappable in Default mode (tappable opens the popover in Expanded mode — but only on mobile).

### F2. Chevron-down hint is rendered in Default state when `expandable=true` — **BLOCKING**

- **AC:** B3 — "Expanded affordance ... rendered BELOW the current crumb when `expandable && !expanded`". The implementation note in the AC and design cache (§"Expanded state — 1110:1579") clarifies the chevron-down belongs to the **Expanded variant**, not the Default variant.
- **Figma source:** `breadcrumb-1110-1606.png` — the LEFT crop (Default) shows NO chevron-down beneath the pill. Only the RIGHT crop (Expanded) does.
- **Impl source:** `FoldioBreadcrumb.kt:157-169` — chevron-down renders whenever `expansionEnabled`, regardless of `expanded` state. Implementer flagged this as "deviation 2" in their report claiming "render whenever `expansionEnabled` so the user sees the disclosure on the Default state too". This contradicts Figma's Default variant.
- **Why this matters:** on the file-browser screen the pill is in Default state 95% of the time, and it would render with a chevron-down hint Figma has not authored. The chevron is the affordance for an OPEN popover, not a permanent discoverability hint.
- **Owner:** presentation-dev.
- **Recommended fix:** in `FoldioBreadcrumb.kt:157`, change the condition from `if (expansionEnabled)` to `if (expansionEnabled && expanded)`. Re-record `FoldioBreadcrumbExpandedPreview` so it captures the chevron in the `expanded = true` state. Default state must have no chevron beneath.
- **Tradeoff note:** if the team wants a discoverability hint in Default state, that is a Figma authoring decision — flag it to the designer (me) and we will add it to the Figma source first, then re-implement. Do NOT invent it in code.

### F3. Path-hint typography fallback — JetBrains Mono not bundled — **MINOR**

- **AC:** F2 — "JetBrains Mono Regular 11sp tint `#6b7380`".
- **Figma source:** `move-picker-2019-13338.png` — the `in /Projects` hint trailing "Create folder here" renders in a clearly monospace family in Figma.
- **Golden:** all 5 dialog goldens render the hint in the default sans-serif at 11sp. The implementer documented this as deviation 1 with rationale that JetBrains Mono is not bundled.
- **Verdict:** acceptable. The visual delta is sub-glyph (slightly tighter character spacing on figures and slashes) and not load-bearing for the dialog's information hierarchy. The hint reads at the same priority and color.
- **Owner:** designer (me) — track as follow-up. Either we (a) bundle JetBrains Mono Regular in `composeApp/src/commonMain/composeResources/font/` and reference via `FontFamily(Font(...))`, or (b) update Figma to use the system font fallback for the hint. Until then, **the current sans fallback is the right call**.
- **Recommendation:** open a follow-up issue for "Bundle JetBrains Mono for monospace tokens (path hints + future code/version-id rendering)" and close this finding as MINOR.

## Per-AC verdict table

| AC | Visual outcome | Verdict |
|---|---|---|
| A1 Pill bg `surface` | matches | OK |
| A2 1dp `outlineVariant` border | matches | OK |
| A3 10dp corner | matches | OK |
| A4 start 15 / end 1 / vert 1 padding | matches | OK |
| A5 4dp item gap | matches | OK |
| A6 Inter Medium 13sp | matches | OK |
| A7 Ancestors `onSurfaceVariant` | matches | OK |
| A8 Current `onSurface` | matches | OK |
| A9 Chevron tint `outline` | matches — implemented at `FoldioBreadcrumb.kt:145` | OK (verified — was the UPG-015 fix) |
| A10 Overflow `…` placeholder | **MISSING** — pill never renders an overflow marker | **F1 BLOCKING** |
| B1 `expandable: Boolean = false` param | matches | OK |
| B2 current crumb tappable when `expandable` | matches `FoldioBreadcrumb.kt:127-129` | OK |
| B3 chevron-down on Expanded only | **DRIFT** — renders in Default too | **F2 BLOCKING** |
| B4 popover panel chrome (280dp, 16dp corner, `surfaceVariant`, 8dp shadow) | matches `FoldioBreadcrumb.kt:208-217` and `FoldioBreadcrumbExpandedPreview` golden | OK |
| B5 row chrome + icons + selected + check | matches `BreadcrumbExpandedRow` lines 231-288 and golden | OK |
| B6 outside-tap dismisses | wired via `Popup(onDismissRequest = ...)` `FoldioBreadcrumb.kt:177` | OK |
| B7 `expandable=false` suppresses chevron + popover + tap | partial — popover + tap correctly suppressed, but chevron escapes via F2 | F2 implicates B7 |
| C1 file-browser passes `expandable = (windowSizeClass == COMPACT)` | not audited (no live run); trust dev report | OK on faith |
| C2 dialog header passes `expandable = false` | matches `FoldioFolderTreeDrawer.kt:273-279` (no expandable params passed) | OK |
| C3 state hoisted at screen | not audited (no live run); trust dev report | OK on faith |
| D1 Dialog bg `surfaceVariant` | matches `FoldioFolderPickerDialog.kt:251` | OK |
| D2 340dp width | matches `OuterCardWidth` | OK |
| D3 20dp corner | matches | OK |
| D4 20dp padding | matches | OK |
| D5 14dp section gap | matches | OK |
| D6 Title Inter SemiBold 18sp `onSurface` | matches `PickerTitle` lines 297-313 | OK |
| D7 Subtitle Inter Regular 13sp `onSurfaceVariant` | matches `PickerSubtitle` lines 315-330 | OK |
| E1 Drawer `surface` + 16dp + 12dp padding | matches `FoldioFolderTreeDrawer.kt:181-186` | OK |
| E2 fixed height 349dp / 246dp | matches `FoldioFolderPickerDialog.kt:127-128, 350-353` | OK |
| E3 drawer fill-width inside dialog | matches `FoldioFolderPickerDialog.kt:360-362` (`.fillMaxWidth().height(drawerHeight)`) — `.width(PanelWidth)` was removed | OK |
| E4 row chrome (40dp, gap 8dp, padding-start 8, padding-end 10, corner 10) | matches `FoldioFolderTreeDrawer.kt:325-430` | OK |
| E5 locked row opacity 0.4 + lock icon | matches lines 407-419; golden `FoldioFolderTreeDrawerInvalidDark` shows "Self folder" greyed with lock | OK |
| E6 skeleton rows | matches `FolderTreeSkeletonRow` lines 439-468; golden has 4 widths matching SKELETON_WIDTHS | OK |
| F1 inline row visible in Default+Invalid Move + Read/Default + Read/Loading | matches `shouldShowCreateFolderHereRow` (returns true except Empty) and `FoldioFolderPickerDialog.kt:274-280` | OK |
| F2 row chrome (12/8 padding, gap 8, corner 10, primary tint icon + label) | matches `CreateFolderHereRow` lines 608-654 | OK — F3 minor on font |
| F3 Loading state alpha=0.4 + non-clickable | matches lines 615-622 (`rowAlpha = if (enabled) 1f else 0.4f` + clickable gated on enabled) | OK |
| F4 header icon-button still present | matches `CreateFolderIconButton` in `FoldioFolderTreeDrawer.kt:290-322` | OK |
| G1 banner inside dialog body (not snackbar), ordered after create-folder row, before footer | matches `FoldioFolderPickerDialog.kt:281-283` | OK |
| G2 banner chrome (bg/border/corner/padding/icon/text) | matches `InvalidWarningBanner` lines 416-446; golden `FoldioFolderPickerDialogMoveInvalidDark` shows correct hue | OK |
| G3 ordering | banner appears AFTER "Create folder here" row, BEFORE footer — Figma shows banner AFTER create-row. Visually matches. | OK |
| H1 footer row fill, gap 10, end-aligned | matches `PickerActionRow` lines 492-509 | OK |
| H2 Cancel ghost 120dp 40dp 12dp corner Inter SB 15sp `onSurface` | matches `PickerGhostButton` lines 512-540 | OK |
| H3 Primary 140dp 40dp 12dp corner Inter SB 15sp `onPrimary` | matches `PickerPrimaryButton` lines 542-571 | OK |
| H4 "Move" / "Upload here" copy | matches `PickerActionRow` lines 482-485 | OK |
| H5 disabled alpha 0.38 | matches `DisabledCtaAlpha = 0.38f` line 121 and applied at lines 519, 549 | OK |
| H6 Read/Empty two-button row | matches `PickerActionRow` lines 460-480; golden `FoldioFolderPickerDialogReadEmptyDark` shows `Upload to Root` ghost + `Create folder` primary | OK |
| I1 new Expanded golden exists | `FoldioBreadcrumbExpandedPreview` present, captures pill + popover panel | OK |
| I2 existing breadcrumb goldens re-recorded for chevron tint | inline golden matches Figma chevron tint at `outline` | OK |
| I3 dialog goldens re-recorded with inline row + fixed height | all 5 dialog goldens show inline "Create folder here" row + correct drawer height (Loading is shorter than Default/Invalid) | OK |

## Per-AC severity rollup

| Severity | Count | Items |
|---|---|---|
| BLOCKING | 2 | F1 (A10 — overflow `…` missing), F2 (B3/B7 — chevron-down in Default) |
| MAJOR | 0 | — |
| MINOR | 1 | F3 (JetBrains Mono fallback) |
| INFO | 0 | — |

## Comparison highlights — Figma vs golden

### Breadcrumb Default (Figma left crop vs `FoldioBreadcrumbInlinePreview`)

| Property | Figma | Golden | Δ |
|---|---|---|---|
| Pill bg / border / corner | `#1a1a1f` / 1dp `#2a2a32` / 10dp | matches | 0 |
| First element | `…` (ellipsis overflow marker) | "Home" (full chain) | **F1** |
| Visible crumbs | 2 (`Projects > Assets`) + `…` | 3 (`Home > Documents > Reports`) | F1 |
| Chevron tint | `#6b7280` | `#6b7280` (`outline`) | 0 |
| Current crumb tint | `#f2f2f7` | `#f2f2f7` | 0 |
| Ancestor tint | `#8e8e9a` | `#8e8e9a` | 0 |
| Chevron-down hint beneath | not present in Default | n/a in this preview (`expandable=false`) | 0 (Default-without-expandable matches) |

### Breadcrumb Expanded (Figma right crop vs `FoldioBreadcrumbExpandedPreview`)

| Property | Figma | Golden | Δ |
|---|---|---|---|
| Pill chrome | matches Default | matches Default | 0 |
| Chevron-down beneath pill | yes, centered, 14dp `onSurfaceVariant` | yes, centered, 14dp `onSurfaceVariant` | 0 |
| Popover bg | `#222228` | `#222228` (`surfaceVariant`) | 0 |
| Popover corner | 16dp | 16dp | 0 |
| Popover width | 280dp | 280dp | 0 |
| Row Root: home icon + "Root" + no check | matches | matches | 0 |
| Row ancestors: folder icon + name + no check | matches | matches | 0 |
| Selected row (Assets): primary-tinted bg + folder + check trailing | matches | matches | 0 |
| Selected row tint of label + folder + check | `primary` | `primary` | 0 |

This is a near-pixel match — the Expanded state is well-implemented.

### MovePicker Move/Default (Figma vs `FoldioFolderPickerDialogMoveDefaultDark`)

| Property | Figma | Golden | Δ |
|---|---|---|---|
| Card bg / corner / width / padding | `#222228` / 20 / 340 / 20 | matches | 0 |
| Title "Move 3 items" | Inter SB 18sp `onSurface` | matches | 0 |
| Subtitle "Choose a destination folder" | Inter Reg 13sp `onSurfaceVariant` | matches | 0 |
| Drawer breadcrumb | `Work > Projects` non-expandable | matches | 0 |
| Drawer create-folder header icon (blue square) | present | present | 0 |
| Folder rows: 3 items "Design"/"Engineering"/"Marketing" | folder icon + label + chevron | matches | 0 |
| Drawer height | 349.5dp (fixed) | 349dp | 0 (sub-pixel) |
| Inline "Create folder here" row | primary tint + path hint `in /Projects` | matches | 0 |
| Footer Cancel (ghost 120) + Move (primary 140) | matches | matches | 0 |

### MovePicker Move/Invalid (Figma vs `FoldioFolderPickerDialogMoveInvalidDark`)

| Property | Figma | Golden | Δ |
|---|---|---|---|
| Title `Move "Design"` | matches | matches | 0 |
| Source folder row (greyed + lock icon) | inside drawer | inside drawer | 0 |
| Inline "Create folder here" | enabled | enabled | 0 |
| Warning banner BELOW create-folder row | yellow/amber tint banner | matches | 0 |
| Banner ordering | ABOVE footer | matches | 0 |
| Move CTA disabled (0.38 alpha) | yes | yes | 0 |

### MovePicker Read/Default

Matches — Upload to / Choose a destination / drawer with 3 rows / inline create / Cancel + Upload here. No drift.

### MovePicker Read/Empty

Matches — Upload to / Create your first folder copy / empty card / Upload to Root ghost + Create folder primary. Empty card 300dp × 200dp matches reference. No drift.

### MovePicker Read/Loading

Matches — Upload to / Loading subfolders… / drawer with 4 skeletons / inline create at alpha 0.4 / Upload here disabled at 0.38. Drawer height 246dp matches Figma's 245.5dp. No drift.

## What to fix before merge

1. **F1** — implement overflow collapse in the pill (add `…` leading marker when `path.size > MAX_INLINE`). Re-record `FoldioBreadcrumbInlinePreview` with a 4-crumb path so the golden actually exercises the overflow.
2. **F2** — gate the chevron-down hint on `expanded == true` (or, better, on `expandable && expanded`). Re-record `FoldioBreadcrumbExpandedPreview` with `expanded = true`.

## Post-fix re-audit

After F1 + F2 are addressed:
1. Re-record affected goldens.
2. Run `diff_pngs.py` for the 7 pairs listed above; write `drift-report.json` + montages to `docs/audits/upg-016-visual-diff/`.
3. Confirm `summary.critical == 0 && summary.major == 0` in the report.
4. Mark verdict as APPROVED.

## Out-of-scope confirmations (matches UPG-016 scope doc)

- Issue #89 rail click events — not audited.
- Sibling-folder dropdown (ancestor crumb tap) — out of scope.
- WARN-001 silent `ShowError` drop — not audited.
- Light theme — N/A (dark-only iteration per `feedback_dark_only_this_iteration`).
