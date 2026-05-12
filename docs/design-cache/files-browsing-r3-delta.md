---
feature: files-browsing
delta_of: docs/design-cache/files-browsing.md
upgrade: UPG-002 — R3 Files API path migration
figma_file_key: p3GmbWG5ZFgHFM4BzXHzCw
figma_section_url: https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=1139-1595
figma_section_node: "1139:1595"
generated: 2026-05-11
cache_status: FRESH (R3 delta)
mode: dark-only (per feedback_dark_only_this_iteration)
covers_acs:
  - UPG-002-019
  - UPG-002-020
  - UPG-002-021
  - UPG-002-022
  - UPG-002-023
---

# Files Browsing — R3 Sort/Filter UI Delta

> **Phase 2 resolutions (2026-05-11, user-approved — read before coding):**
> 1. **Kind chip set:** Code the **full backend `FileKind` enum** (`IMAGE`, `VIDEO`, `AUDIO`, `DOCUMENT`, `ARCHIVE`, `OTHER`). Chip row shows `All` + 6 kind chips: `Images`, `Videos`, `Documents`, `Audio`, `Archives`, `Other` — labels copy-matched to Figma where present, the remaining three (`Audio`, `Archives`, `Other`) added per backend contract. **Figma's `Folders` and `PDF` chips are NOT in this PR** — filed as designer follow-ups (Folders = ItemType.FOLDER scope, distinct from FileKind; PDF = subset of DOCUMENT, needs server support).
> 2. **DS drift:** `FoldioSortFilterSummary` and `FoldioSortDirectionToggle` are rewritten **as a leading commit in PR2** (with `@PreviewTest` + new dark goldens per `feedback_ds_component_previews_mandatory`). If LOC pushes PR2 past ~600, split into PR2a (sort/filter + DS drift) and PR2b (batch ops).
> 3. **Responsive scope:** **Phone-Portrait only for R3.** Tablet/Foldable/Landscape variants are out of scope until Figma defines them. Designer audit (Phase 6) will not FAIL on missing variants because Figma does not define them.


> **What this is.** A delta cache for the sort/filter UI added in UPG-002 R3.
> The baseline screen layout (top bar, breadcrumb, list/grid, fab, bottom-nav,
> rename dialog, breadcrumb dropdown, context menu, multi-select, empty state)
> is documented in `docs/design-cache/files-browsing.md` (2026-05-07, FRESH).
> This file documents ONLY what is new for R3. Read both files together.

---

## 1. Headline finding — Figma vs UPG-002 spec text disagrees

**UPG-002-020 in the delta doc** describes a **scrollable row of kind-filter
chips in the top bar** with the chip set
`All, Images, Videos, Documents, Audio, Archives, Other`.

**Figma `1139:1595` shows neither:**

- There is **no standalone kind-filter chip row** in the top bar of any
  enumerated Files-browser screen (screens 1, 2, 5 inspected — list view, grid
  view, empty state). The top bar carries a single `sort-filter-summary` pill
  at (12, 154), 178×36, that opens a `sort-filter-sheet` modal.
- The kind chips live **inside** the `sort-filter-sheet` (`1152:2587`), in
  a `FILTER BY TYPE` section. The chip labels in Figma are
  `All, Folders, Images, Docs, Video, PDF` — **6 chips, not 7**, and the
  labels do not map 1:1 to the spec's `FileKind` enum
  (`IMAGE, VIDEO, AUDIO, DOCUMENT, ARCHIVE, OTHER`).

**Implication for the dev team.** Presentation-dev cannot implement
UPG-002-020 verbatim from the spec — the design canvas has resolved the
"chip row" UX into a **combined sort+filter sheet opened from a single
summary pill**. The eight UPG-002-020 chip values must be reconciled with
the Figma six-chip set, and the spec ↔ Figma mismatch is escalated to the
designer / product owner before Phase 3 code starts.

**Recommended resolution (proposed, awaits confirmation):**

| Spec `FileKind` | Map to Figma chip | Rationale |
|---|---|---|
| (n/a — folder filter) | `Folders` | Figma extra; spec scope expects `ItemType.FOLDER` already exposed via the list (always grouped first) |
| `IMAGE` | `Images` | Direct |
| `VIDEO` | `Video` | Direct |
| `DOCUMENT` | `Docs` | Direct |
| `DOCUMENT` (subtype) | `PDF` | Figma narrows to PDF; backend `kind=document` will return PDFs and other docs |
| `AUDIO` | — (missing in Figma) | **Gap. Spec requires Audio chip. Designer escalation.** |
| `ARCHIVE` | — (missing in Figma) | **Gap. Spec requires Archives chip. Designer escalation.** |
| `OTHER` | — (missing in Figma) | **Gap. Spec requires Other chip. Designer escalation.** |
| (default) | `All` | Maps to `kindFilter = null` |

See section 8 "Figma gaps blocking Phase 3" at the bottom.

---

## 2. Sort menu design (UPG-002-019)

### 2.1 Where it lives in the top bar

The sort control is the **`sort-filter-summary` pill** placed below the
breadcrumb and above the list/grid frame:

```
y=0    status-bar (44h)
y=44   app-bar / browse (56h)             ← title, back, view-mode toggle, overflow
y=108  breadcrumb (37.5h, x=12)
y=154  sort-filter-summary (178×36, x=12) ← sort + filter combined pill
y=197.5 list / grid frame
```

This is **not** in the `app-bar / browse` action row. It is a sibling row
between the breadcrumb and the list body. Present on every populated
screen variant (list, grid, empty state). Absent in the **multi-select**
state (screen 4 — confirmed by re-reading `files-browsing.md` "screen 4 ·
Multi-select" — the breadcrumb row collapses and the list jumps straight
to y=108; the sort-filter-summary is also hidden because sort/filter has
no meaning during a bulk selection).

### 2.2 Affordance — combined sort+filter summary pill (NOT a separate icon button)

Figma `1988:13021` "sort-filter-summary" is actually a **two-chip horizontal
group**, not a single pill as the inventory implied:

```
[chip · Name ↑]  [chip · All types]
```

- Both chips share the same `surfaceVariant` border treatment (`#2A2A32`
  1dp), `18dp` corner radius, `36dp` height.
- Tapping **either** chip opens the same combined `sort-filter-sheet`.
- The left chip reflects the active sort key + direction arrow
  (`Name ↑`, `Date ↓`, `Size ↑`, `Type ↑`).
- The right chip reflects the active kind filter — default label
  `All types` when `kindFilter == null`; switches to `Images`,
  `Docs`, etc. when a kind is active.

**Drift from current code:** `core/designsystem/components/FoldioSortFilterSummary.kt`
currently renders a **single** pill with a `Tune` icon and one label
(see "Reuse of existing DS components" below). This needs to be updated to
match Figma's two-chip layout before Phase 3 — track as DSM update inside
PR2, or as a small DSM-up patch before PR2.

### 2.3 Menu surface — combined sort+filter modal bottom sheet

Figma `1152:2587` "sort-filter-sheet":

- **Width:** 390dp (full phone width). **Height:** 530dp.
- **Container:** `surfaceVariant` `#222228`, top corners `24dp` radius,
  no bottom radius (standard modal bottom sheet).
- **Drop shadow:** none in Figma; relies on scrim behind sheet.
- **Grab handle:** `4dp × 40dp` rounded `2dp`, fill `#2A2A32`, centered
  in a 20dp tall region at top.

Sheet content layout (top → bottom):

| Region | Dimensions | Content |
|---|---|---|
| grab-handle | 20h | 4×40 pill |
| title-wrap | 40h, 20-px horizontal | "Sort & filter" — Inter SemiBold 17, `onSurface` |
| section header `SORT BY` | 28h | Inter SemiBold 12, `onSurfaceVariant`, uppercase |
| `radio · Name` | 48h | radio + label, default **selected** state |
| `radio · Date modified` | 48h | radio + label |
| `radio · Size` | 48h | radio + label |
| `radio · Type` | 48h | radio + label |
| divider | 13h | 1px line, full width minus 40-px insets |
| section header `ORDER` | 28h | uppercase label |
| order chip group | 44h | `[Ascending]` selected (`primary 16%` fill + `primary` border + `primary` text) and `[Descending]` (border `outline`, text `onSurface`) |
| divider | 13h | |
| section header `FILTER BY TYPE` | 28h | uppercase label |
| filter chip row | 44h | 6 chips: `All` (selected), `Folders`, `Images`, `Docs`, `Video`, `PDF` |
| actions | 56h, 12-px gap | `[Reset]` ghost button + `[Apply]` primary button, each `flex-1` (split 50/50), 44dp tall, `10dp` radius |

**Radio control spec (Figma).** Outer ring 20×20, 1.5dp border `outline`
(`#8E8E9A` for unselected; `primary` `#4F8EF7` for selected). Inner dot 10dp
diameter, `primary` fill, only present on selected.

### 2.4 Sort options shown (confirmed in Figma)

| Option label (Figma) | Maps to spec `SortBy` |
|---|---|
| Name | `SortBy.NAME` |
| Date modified | `SortBy.DATE` |
| Size | `SortBy.SIZE` |
| Type | `SortBy.TYPE` |

Order is exactly `Name → Date modified → Size → Type`. Spec docs label the
second option just "Date" — use `Date modified` for the UI string, map
internally to `SortBy.DATE`.

### 2.5 Direction toggle UX

**In the sheet, not in the summary pill.** Renders as a two-chip pill row
under the `ORDER` section header:

- `[Ascending]` selected: `bg = primary @ 16% alpha = rgba(79,142,247,0.16)`,
  border `primary 1dp`, text `primary` (`#4F8EF7`).
- `[Descending]` unselected: transparent fill, border `outline`
  (`#2A2A32` 1dp), text `onSurface` (`#F2F2F7`).
- Chip height 36dp, padding 12dp left / 14dp right, radius 18dp,
  gap between chips 8dp.

**Drift from current code:** `FoldioSortDirectionToggle.kt` renders a
**segmented toggle inside a rounded surface container** (45dp tall, 12dp
radius) with Asc/Desc using arrow icons + filled-primary background for the
selected pill. Figma uses **two outline-style chips** with no leading icon
and a primary-tinted fill (16% alpha) on the selected one. **The current
implementation does not match Figma.** Track as DSM-up patch before PR2 —
either:

- (a) update `FoldioSortDirectionToggle` to the chip-style treatment, OR
- (b) replace it inside the sort-filter-sheet with a `FoldioSortChipsRow`
  parametrized for `SortDirection.ASC` / `SortDirection.DESC` with custom
  labels.

### 2.6 States

| State | Visual treatment | Wired? |
|---|---|---|
| `summary collapsed` (default) | two outlined chips at (12, 154) | yes (component exists, layout drift) |
| `sheet expanded` | full modal bottom sheet over scrim | yes (`FoldioSortFilterSheet` slot-based) |
| `active sort indicator` | left chip text reads `Name ↑`, `Date ↓`, etc. — arrow indicates direction | not in current code (current `FoldioSortFilterSummary` only carries a single string label) |
| `active filter indicator` | right chip text reads `All types`, `Images`, etc. | not in current code |
| `offline-disabled` | **NOT DRAWN IN FIGMA** — see section 4 | n/a |

### 2.7 Reuse of existing DS components

The DSM-003 sweep (2026-05-07, PR #29/#31–#35) already added the relevant
sort/filter primitives. Audit results:

| DS component (file) | Status | Action required for R3 |
|---|---|---|
| `FoldioSortFilterSummary.kt` | EXISTS — drift | **Update to two-chip layout** (current single-pill with Tune icon doesn't match Figma `1988:13021`). API: `FoldioSortFilterSummary(sortLabel, sortDirection, kindLabel, onSortClick, onFilterClick, modifier)`. Both chips clickable, both open the same sheet — `onSortClick`/`onFilterClick` may be the same lambda, but separate slots let callers scroll-anchor the sheet to either section in the future. |
| `FoldioSortFilterSheet.kt` | EXISTS — content slot | **Reuse as-is**; pass radios + order chips + filter chips into the `content` slot. Title text becomes "Sort & filter". Apply/Reset buttons already provided. |
| `FoldioSortChipsRow.kt` (`FoldioFilterChips.kt`) | EXISTS — generic | **Reuse for the `FILTER BY TYPE` chip row inside the sheet.** Generic `<T>` over options; provide `FileKind` values + a `label(FileKind)` mapper. |
| `FoldioSortDirectionToggle.kt` | EXISTS — drift | **Update to chip-style or replace usage with `FoldioSortChipsRow<SortDirection>`** to match Figma's outline-chip treatment. |
| `FoldioRadioRow` | MUST EXIST in DS | Used inside the sheet for the four sort-key options. **Verify it exists.** If it doesn't, ship it in PR2 with `@PreviewTest` + golden per `feedback_ds_component_previews_mandatory`. |
| `FoldioScopeChips.kt` | EXISTS — different purpose | **Do not reuse.** This is for the Search Current/Everywhere toggle; the chip styling is filled-primary on selected, not outline. Wrong semantics here. |

### 2.8 New DS component needed? — **NO**, with two caveats

No new component is needed for R3 UI; everything composes from existing DS
primitives. The two **drift fixes** above (`FoldioSortFilterSummary`
two-chip rewrite, `FoldioSortDirectionToggle` chip-style rework) ship under
the **DS component** umbrella and per `feedback_ds_component_previews_mandatory`
require `@PreviewTest` + golden updates in the same commit.

If `FoldioRadioRow` does NOT already exist in `core/designsystem/components/`,
that IS a new DS component and triggers the mandatory preview+golden rule.

---

## 3. Kind-filter "chip row" (UPG-002-020)

### 3.1 Reconciled position — INSIDE the sheet, NOT in the top bar

**Spec text says** top-bar scrollable chip row.
**Figma `1139:1595` says** chips live inside the `sort-filter-sheet`
`FILTER BY TYPE` section.

The Figma decision is **stronger UX**: the top bar stays uncluttered, sort
and filter are colocated under a single mental model, and persistent state
is signalled by the second pill in the `sort-filter-summary`. **Per
designer→source-of-truth rule, Figma wins** unless product overrides.

**Action for spec-analyzer in Phase 1 follow-up:** propose updating
UPG-002-020 to:

> "The Files browser top bar displays a `sort-filter-summary` two-chip
> indicator (sort + filter). Tapping either chip opens a combined sort &
> filter bottom sheet that contains: four sort options (radio), an order
> chip group (Ascending/Descending), and a horizontal kind-filter chip
> row (All, Folders, Images, Docs, Video, PDF). 'All' is the default
> (`kindFilter = null`)…"

### 3.2 Chip set drawn in Figma

```
[All] [Folders] [Images] [Docs] [Video] [PDF]
```

vs spec `FileKind` (`IMAGE, VIDEO, AUDIO, DOCUMENT, ARCHIVE, OTHER`).

Mismatch noted in section 1 headline. **Audio, Archive, Other are NOT
drawn.** Designer escalation required. If product agrees with the Figma
six-chip set, update `FileKind` to:

```kotlin
enum class FileKind {
    FOLDER,    // server-side this may map to ItemType.FOLDER passthrough
    IMAGE,
    DOCUMENT,
    VIDEO,
    PDF,       // narrowed from DOCUMENT
}
```

If product agrees with the spec seven-chip set, designer must add the
three missing chips to `1152:2587` before Phase 3 code starts.

### 3.3 Chip visual treatment

- **Unselected:** transparent fill, `1dp` `outline` border (`#2A2A32`),
  text `onSurface` (`#F2F2F7`) Inter Medium 14.
- **Selected:** `primary @ 16% alpha` fill, `1dp` `primary` border
  (`#4F8EF7`), text `primary` (`#4F8EF7`) Inter Medium 14.
- **Height:** 36dp. **Radius:** 18dp. **Padding:** 12dp left, 14dp right.
- **Gap between chips:** 8dp.
- **Row layout:** `flex-wrap` in Figma (`content-start flex flex-wrap`)
  — so the chips wrap to 2 lines if needed rather than scrolling. The
  Figma frame is fixed to a single row at 6 chips and 390-px width with
  20-px horizontal padding (350dp interior); 6 × ~70dp chips + 5 × 8dp
  gaps ≈ 460dp, which **does** exceed 350dp and would wrap.

**Implementation note:** Use `FoldioSortChipsRow<FileKind>` (which uses
`horizontalScroll`) inside the sheet. Despite Figma showing wrap,
horizontal scroll inside a 530dp sheet is the standard mobile pattern and
preserves a single visual row. If product wants wrap behavior to match
Figma exactly, swap `horizontalScroll` for `FlowRow`.

### 3.4 Scroll behavior

`horizontalScroll(rememberScrollState())` (already in `FoldioSortChipsRow`).
Figma's `flex-wrap` is treated as a hint, not a hard requirement, per the
note above.

### 3.5 Reuse of existing DS component

`FoldioSortChipsRow` (in `FoldioFilterChips.kt`) is the correct reuse. Pass
the `FileKind` list + an `"All"` sentinel (or a sealed marker). No new DS
component needed.

---

## 4. Offline state (UPG-002-022)

**Figma 1139:1595 does NOT show a disabled state** for either the
`sort-filter-summary` pill or any of the controls inside `sort-filter-sheet`.

The seven enumerated screens (1, 2, 3, 4, 5, 7, 8) all draw the
sort-filter-summary in its default state. There is no `offline` variant on
the sheet or the summary.

**Documented gap:** ask designer to add an `offline-disabled` variant to
`1988:13021` (`sort-filter-summary`) before Phase 7 acceptance.

**Proposed treatment (not yet in Figma — implement based on DS conventions):**

- Summary pill: container `surfaceVariant @ 50%` opacity, text + arrows
  `onSurfaceVariant @ 50%`, `clickable = false`, no ripple. Tooltip
  optional ("Sort & filter require an active connection").
- Sheet never opens while offline — short-circuit the `onClick` lambda
  rather than route to the sheet. If sheet was already open when the
  network drops, do not auto-dismiss; just disable the `Apply` button.

**Token mapping:**

- `disabled-foreground` → `MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)`
- `disabled-background` → `MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)`

Confirm these against `ColorScheme.extended.*` once designer publishes
explicit disabled tokens.

---

## 5. Per-screen variant inventory (responsive)

Probe of `1139:1595` sibling frames at the parent level:

| Variant | Result |
|---|---|
| Phone Portrait — screens 1, 2, 3, 4, 5, 7, 8 | Enumerated; sort-filter-summary present on 1, 2, 5 (and inferred on others except 4 Multi-select). |
| Phone Landscape | **NOT RESOLVED.** Existing `files-browsing.md` lists this as part of unresolved screens 9–11; no `Landscape` frame ID has been pinned. |
| Tablet Portrait | **NOT RESOLVED.** Same. |
| Tablet Landscape | **NOT RESOLVED.** Same. |
| Foldable | **NOT RESOLVED.** No `Foldable` keyword found in the existing cache or in the depth-1 metadata probes. |

**Inherited gap from 2026-05-07 dispatch:** The Figma section's tablet/
landscape/foldable frames either do not exist or have node IDs that the
MCP tool surface cannot enumerate without a direct ID hand-off from the
Figma desktop app. Treat this as: **R3 ships Phone Portrait only for the
sort/filter UI.** Tablet/landscape adaptation is deferred until the
unresolved nodes are pinned.

**Implication for presentation-dev:** the sort-filter-summary at (12, 154)
on a 390-wide canvas leaves 200dp of horizontal headroom. On Tablet the
expectation (per `nav` rail variant) is that the same two-chip summary
remains at the same y-position, anchored 16dp from the rail's right edge,
but this is an inference until Figma confirms. **Build for Phone Portrait
only in PR2; deviation record `DEV-R3-002` once filed will track the
tablet/landscape carry-over.**

---

## 6. Screenshots

Captured 2026-05-11. Short-lived MCP URLs (~7 days). The designer agent in
this environment cannot land the PNG bytes to disk without shell — devs
should run `curl -o <local-path> <url>` against each row before the URLs
expire, or re-fetch via `mcp__figma__get_screenshot` against the node IDs.

Save to `docs/design-cache/files-browsing-r3-delta-screenshots/`.

| Filename | Node ID | Screenshot URL | What it shows |
|---|---|---|---|
| 01-sort-filter-summary.png | `1988:13021` | https://www.figma.com/api/mcp/asset/0ba6dab8-3c4e-44aa-a4e3-7e4fd7e0a86a | The two-chip summary `[Name ↑] [All types]`, 178×36, default state |
| 01b-sort-filter-summary-active-name.png | `1993:13393` | https://www.figma.com/api/mcp/asset/f0df2ee9-c0cc-4c2f-a090-122bc08cd7b7 | Instance placed on screen 1 — same dimensions, default content |
| 02-sort-filter-sheet.png | `1152:2587` | https://www.figma.com/api/mcp/asset/f2708f4a-59e6-4764-ba63-73354916de18 | Full sheet 390×530 — radios, order chips, filter chips, Reset/Apply |
| 03-screen-1-list-view-context.png | `1139:1601` | https://www.figma.com/api/mcp/asset/92208d8f-2d04-4cb0-86af-0ed8fefd06e8 | Full list-view screen at 390×888 — shows where the summary lives in context |

**Missing screenshots (designer escalation):**

- Sheet expanded state with a non-default selection (e.g., Date + Descending + Images)
- Summary pill in `offline-disabled` state
- Tablet / landscape variant of any screen carrying the summary

---

## 7. Implementation notes for presentation-dev

### 7.1 DS components — reuse map

| Surface | DS component file | Notes |
|---|---|---|
| Top-bar sort+filter pill | `core/designsystem/components/FoldioSortFilterSummary.kt` | **Pre-PR2 drift fix required** — rewrite from 1-pill+Tune to 2-chip outline layout |
| Sheet container | `core/designsystem/components/FoldioSortFilterSheet.kt` | Reuse as-is; pass content via slot |
| Sort radios | `core/designsystem/components/FoldioSelectionRows.kt` → verify `FoldioRadioRow` exists | New if missing; preview+golden mandatory |
| Order chip group (Asc/Desc) | `core/designsystem/components/FoldioSortDirectionToggle.kt` | **Pre-PR2 drift fix** — chip-outline treatment, not segmented surface |
| Kind filter chip row | `core/designsystem/components/FoldioFilterChips.kt` → `FoldioSortChipsRow<FileKind>` | Reuse as-is |
| Reset / Apply | Already inside `FoldioSortFilterSheet` | No work needed |

### 7.2 Color & spacing tokens

| Use | Token (canonical name) | Resolved value (dark) |
|---|---|---|
| Sheet container | `MaterialTheme.colorScheme.surfaceVariant` | `#222228` |
| Sheet text (primary) | `MaterialTheme.colorScheme.onSurface` | `#F2F2F7` |
| Sheet section header / label / placeholder | `MaterialTheme.colorScheme.onSurfaceVariant` | `#8E8E9A` |
| Chip outline (unselected) | `MaterialTheme.colorScheme.outline` (or `surfaceVariant`-equivalent) | `#2A2A32` |
| Chip selected fill | `MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)` | `rgba(79,142,247,0.16)` |
| Chip selected border | `MaterialTheme.colorScheme.primary` | `#4F8EF7` |
| Chip selected text | `MaterialTheme.colorScheme.primary` | `#4F8EF7` |
| Apply button (primary) | `MaterialTheme.colorScheme.primary` / `onPrimary` | `#4F8EF7` / `#FFFFFF` |
| Reset button (ghost border) | `MaterialTheme.colorScheme.outline` | `#2A2A32` |

Spacing:
- Sheet inner horizontal padding: `20dp` (note: this is NOT the standard
  `16dp` used elsewhere in the DS — Figma uses `20dp` specifically for the
  sort-filter-sheet inner content).
- Section header padding: `pt-12dp pb-4dp`.
- Radio row height: `48dp`. Icon-to-label gap: `12dp`.
- Chip group gap: `8dp`. Chip height: `36dp`. Chip radius: `18dp`.
- Action row top padding: `16dp`. Action button height: `44dp`. Gap: `12dp`.

Radii:
- Sheet top corners: `24dp`.
- Chip: `18dp`.
- Action button: `10dp`.

### 7.3 Disabled state (UPG-002-022) token usage

Until designer publishes explicit `disabled` tokens, use:

```kotlin
val disabledAlpha = 0.38f
val disabledContainerAlpha = 0.5f

// pill in offline state
modifier.alpha(disabledAlpha)  // simplest treatment
// or per-element:
containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = disabledContainerAlpha)
labelColor = MaterialTheme.colorScheme.onSurface.copy(alpha = disabledAlpha)
```

If the designer publishes a token via `ColorScheme.extended.disabled*`, swap
to that.

### 7.4 Mandatory preview+golden checklist (per `feedback_ds_component_previews_mandatory`)

If any of these files are touched/added in PR2, the SAME commit must ship a
`@PreviewTest` and a golden PNG:

- [ ] `FoldioSortFilterSummary` rewrite — 2 goldens minimum:
      `summary_default.png` and `summary_active_date_desc_images.png`.
- [ ] `FoldioSortDirectionToggle` rewrite — 2 goldens:
      `direction_asc.png` and `direction_desc.png`.
- [ ] `FoldioRadioRow` (new if missing) — 2 goldens:
      `radio_selected.png` and `radio_unselected.png`.

The sheet composition itself is verified end-to-end via a screen-level
preview test on `FileBrowserScreen` (`sheet_open_default.png`).

---

## 8. Figma gaps blocking Phase 3

| Gap | Severity | Blocks |
|---|---|---|
| Spec vs Figma chip-set mismatch (Audio, Archive, Other missing from `1152:2587`) | HIGH | UPG-002-020 (cannot implement faithfully without product decision on which side wins) |
| Offline-disabled state not drawn on `1988:13021` or `1152:2587` | MEDIUM | UPG-002-022 (presentation-dev must guess at token usage) |
| Sort summary current implementation drift (single pill vs Figma two-chip) | MEDIUM | Visual audit will fail Phase 6 unless DS component is patched in PR2 |
| Sort direction toggle implementation drift (segmented vs Figma outline chips) | MEDIUM | Same as above |
| Tablet/landscape/foldable variants of the Files-browser screen unresolved (inherited from `files-browsing.md`) | LOW (for R3 — phone-portrait only is acceptable for PR2) | Tablet adaptation deferred; track via deviation if not back-filled before Wave 6 |

**Action required before Phase 3 code begins:**

1. Product/designer decides chip set: keep Figma 6 or expand to spec 7+
   (audio, archive, other).
2. Designer adds offline-disabled variant to `1988:13021`.
3. DS migration of `FoldioSortFilterSummary` + `FoldioSortDirectionToggle`
   scheduled either inside PR2 (as a leading commit) or as a tiny stacked
   DSM-up branch ahead of PR2.

---

## Cross-spec linkage (updated for R3)

| AC | Reference in this delta |
|---|---|
| UPG-002-019 — sort menu with Name/Date/Size/Type + direction toggle | §2 (combined sheet, not standalone menu); §2.4 sort options; §2.5 direction toggle |
| UPG-002-020 — kind filter chips (All, Images, Videos, Documents, Audio, Archives, Other) | §1 + §3 (Figma shows 6 chips inside sheet, not 7 in top bar — escalation) |
| UPG-002-021 — selections persisted in ViewModel | §2.7 (DS components are stateless; state lives in `FileBrowserState`) |
| UPG-002-022 — disabled when offline | §4 (no Figma variant; proposed treatment + token mapping) |
| UPG-002-023 — new DS components ship with preview+golden | §7.4 (drift-fix commits required to include goldens) |

---

*Designer dispatch — 2026-05-11. Mode: dark-only. File key:
`p3GmbWG5ZFgHFM4BzXHzCw`. Figma node: `1139:1595`. No source code modified.*
