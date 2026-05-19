# Design Cache — Breadcrumb (1110:1606) + MovePicker dialog (2019:13338)

Fetched via Figma MCP on 2026-05-15 for UPG-016. PNGs captured under
`docs/design-cache/breadcrumb-move-dialog-screenshots/`.

This is the authoritative spec for the redo of `FoldioBreadcrumb` +
`FoldioFolderPickerDialog`. UPG-015 (PR #95) shipped a partial match — this
pass eliminates the remaining drift and adds mobile breadcrumb expansion +
in-dialog reuse on tablet.

---

## 1. Breadcrumb — node `1110:1606`

Variants: `state ∈ { Default, Expanded }`.

### Container (pill) — both states

| Property | Value | Token |
|---|---|---|
| Background | `#1a1a1f` | `colorScheme.surface` (matches existing dark surface) |
| Border | 1dp solid `#2a2a32` | `colorScheme.outlineVariant` |
| Corner radius | 10dp | — |
| Gap | 4dp | — |
| Padding (start) | 15dp | — |
| Padding (end) | 1dp | — |
| Padding (top/bottom) | 1dp | — |

### Default state — `824:253`
- Height 37.5dp → render as `Modifier.heightIn(min = 36.dp)` so text baseline can sit centered.
- `items-center`, single row, horizontal scroll permitted.
- Width is intrinsic (Figma shows 239.594dp for example).

### Expanded state — `1110:1579` (mobile only)
- Pill height grows to 217.5dp with popover anchored inside it. **In our Compose
  implementation the popover renders ANCHORED BELOW the pill** rather than as
  part of the same container — Figma flattens the layers but the popover is
  visually a separate dropdown with shadow. The pill row itself stays at 37.5dp;
  the expanded variant only adds the chevron-down hint + popover panel.
- A chevron pointing DOWN (`expand_more` 14sp, tint `#8e8e9a`) appears under the
  last (current) crumb when expanded. This is the affordance indicating the
  current crumb is a dropdown opener.

### Text items
- Ancestors: Inter Medium 13sp, color `#8e8e9a` → `colorScheme.onSurfaceVariant`.
- Current (last): Inter Medium 13sp, color `#f2f2f7` → `colorScheme.onSurface`.
- Overflow indicator `…`: Inter Medium 13sp, color `#8e8e9a`, fixed width 11.836dp ≈ 12dp.
- Separators: Material Symbols Outlined `chevron_right`, 14sp, tint `#6b7280`
  (≈ `colorScheme.outline`). Note: this is **darker** than the ancestor text tint.

### Inline overflow rule (revised 2026-05-15)

Per user direction the pill shows at most **3 named crumbs**. When the path
exceeds 3, the head collapses into a leading `…` and the pill renders
`[…, *path.takeLast(3)]` (4 visible elements total). The expanded popover
always shows the FULL path regardless of inline collapse.

Examples:
- `[Root, Assets]` → `Root > Assets` (no collapse, 2 ≤ 3)
- `[Root, Work, Assets]` → `Root > Work > Assets` (no collapse, 3 ≤ 3)
- `[Root, Work, Projects, Assets]` → `… > Work > Projects > Assets`
- `[Root, A, B, C, D, E]` → `… > C > D > E`

### Popover panel — `1110:1592` (mobile expanded only)
| Property | Value |
|---|---|
| Background | `#222228` → `colorScheme.surfaceVariant` |
| Corner radius | 16dp |
| Shadow | `0 12 32 rgba(0,0,0,0.5)` → elevation 8dp |
| Width | 280dp |
| Inner padding | 6dp |
| Row gap | 0dp (rows stack flush) |
| Anchor offset | top = 4dp below pill, left = -1dp (sits flush with pill left edge accounting for the 1dp border) |

#### Popover rows — `1110:1593..1605`
| Property | Value |
|---|---|
| Height | 40dp |
| Padding | 12dp horizontal / 10dp vertical |
| Gap | 10dp |
| Corner radius | 10dp |
| Width | 268dp (inner, given 6dp parent padding) |
| Leading icon | Material Symbols Outlined, 20sp, tint `#8e8e9a` for unselected. Root uses `home` icon; ancestors use `folder`. |
| Label | Inter Medium 14sp, tint `#f2f2f7` |
| Selected row bg | `rgba(79,142,247,0.12)` → `colorScheme.primary.copy(alpha=0.12f)` |
| Selected row text + icon | `#4f8ef7` → `colorScheme.primary` |
| Selected row trailing | `check` 18sp |

The selected row IS the row matching the last crumb (the current folder). Tapping
ancestor rows navigates to that ancestor; tapping the selected row dismisses
without navigation.

### Behavior

| Window class | Behavior |
|---|---|
| COMPACT (mobile) | Pill is tappable on the last (current) crumb only. Tap toggles `expanded`. The popover lists Root + every ancestor crumb in `path` plus the current crumb (in `path` order). Tapping any row navigates to that ancestor and dismisses. Tapping outside dismisses. |
| MEDIUM, EXPANDED (tablet + landscape) | Pill is read-only (no expansion). The crumbs themselves remain navigable — tap an ancestor crumb to navigate. The current crumb is not interactive. |
| Inside `FoldioFolderPickerDialog` (any window class) | Pill reused **as a header** for the FolderTreeDrawer. Crumb taps navigate the picker's own internal cursor, NOT the file-browser. Never expandable inside the dialog. |

### Compose contract

```kotlin
@Composable
fun FoldioBreadcrumb(
    path: List<BreadcrumbItem>,
    onItemClick: (id: String?) -> Unit,   // null id = Root
    modifier: Modifier = Modifier,
    expandable: Boolean = false,           // false on tablet + inside dialog
    expanded: Boolean = false,
    onExpandedChange: ((Boolean) -> Unit)? = null,
)
```

`expandable=false` ⇒ ignore `expanded` + `onExpandedChange`. No down-chevron, no
popover. The popover only renders when `expandable && expanded && path.size > 1`.

### What changes vs UPG-015 (current code)

UPG-015 already gets the pill chrome correct (background, border, radius,
padding, font, colors). The remaining gaps:

1. **Chevron tint is wrong** — currently `onSurfaceVariant` (`#8e8e9a`), Figma is `#6b7280` (`outline`).
2. **No expand affordance** — Figma `Expanded` state shows a chevron-down under the current crumb when on mobile. Missing.
3. **Overflow `…` popover differs structurally** — UPG-015 uses a generic `MAX_INLINE_PATH_DEPTH=4` collapse list. Figma's `Expanded` state shows the **entire** ancestor chain (Root + every parent + current). Rename + redirect: the popover anchored to the current crumb shows the full path, not just "hidden middle" crumbs.
4. **Selected-row trailing check icon is missing** in current `OverflowPopover` (Figma `1110:1605`).
5. **Row icons are missing** in current popover — Figma shows `home` (Root) / `folder` leading icons at 20sp.
6. **Tablet must not be expandable** — current code conflates the two; needs `expandable` flag plumbed from window class.

---

## 2. MovePicker dialog — node `2019:13338`

The Move variant of `FolderPicker` is the source of truth for the move dialog.
Figma names this component `FolderPicker` with `mode: Read | Move` and
`state: Default | Empty | Invalid | Loading`.

For UPG-016 we focus on the **Move** mode + dialog reuse on tablet. Read mode
(used by upload) inherits the same chrome.

### Dialog container

| Property | Value |
|---|---|
| Background | `#222228` → `colorScheme.surfaceVariant` |
| Padding | 20dp on all sides |
| Corner radius | 20dp |
| Width | 340dp |
| Gap between children (column) | 14dp |

### Title — Move modes

| State | Title text | Subtitle text |
|---|---|---|
| `Move/Default` (n selected) | `Move 3 items` (param `Move %d item(s)`) | `Choose a destination folder` |
| `Move/Default` (single-file from row menu) | `Move "Filename.png"` | `Choose a destination folder` |
| `Move/Invalid` | `Move "Design"` (folder name in quotes) | `Choose a destination folder` |
| `Read/Default` (upload) | `Upload to` | `Choose a destination folder` |
| `Read/Empty` | `Upload to` | `Create your first folder to organize uploads` |
| `Read/Loading` | `Upload to` | `Loading subfolders…` |

Title typography: Inter SemiBold 18sp, color `#f0f0f7` (`onSurface`).
Subtitle: Inter Regular 13sp, color `#8f8f99` (`onSurfaceVariant`).

### FolderTreeDrawer — node `2305:14248` (Nested) / `2313:14260` (Loading) / `2315:14262` (Invalid)

The tree drawer is the body of the dialog.

| Property | Default/Invalid | Loading |
|---|---|---|
| Background | `#1a1a1f` (`surface`) | same |
| Padding | 12dp | same |
| Corner radius | 16dp | same |
| Width | 280dp (inner — 300dp counting the 20dp left/right dialog padding) | same |
| Height | 349.5dp | 245.5dp |
| Layout | Column, gap 4dp | same |

#### Header (inside drawer) — `2305:14249`
- Row, `items-center`, gap 8dp.
- LEFT: `FoldioBreadcrumb` (Default, **not expandable**, fills width).
- RIGHT: `create_new_folder` icon button — 28dp square, rounded 6dp, primary tint `#4f8cf7` (`primary`), icon 18sp. Disabled state: opacity 40 (i.e. `alpha = 0.4f`).

#### Folder rows — `2305:14267..14275`
| Property | Value |
|---|---|
| Height | 40dp |
| Gap | 8dp |
| Padding-left | 8dp |
| Padding-right | 10dp |
| Padding-vertical | 10dp |
| Corner radius | 10dp |
| Width | fill parent |
| Leading icon | Material Icons `folder` 20sp, tint `#f0f0f7` (`onSurface`) |
| Label | Inter Medium 14sp, tint `#f0f0f7`, ellipsis |
| Trailing | `chevron_right` 16sp, tint `#8e8e9a`. Locked folders: `lock` 14sp, tint `#8e8e9a`, row opacity 0.4. |
| Hover/press | not specified — use default Compose ripple |

#### Loading rows — `2326:14216`
Use existing `FoldioSkeletonRow` (from PR #82) with widths `Medium`, `Long`,
`Short`, `Medium` (matches Figma). Each 40dp tall.

#### Invalid rows — `2315:14277..14289`
- One row shows the source folder being moved with `lock` icon + opacity 0.4 (cannot move into itself).
- Other rows render normally.

### Create-folder action

**Revised 2026-05-15:** Figma `2019:13257` shows an inline "Create folder here"
row between the drawer and the footer, but in practice this duplicated the
drawer-header `create_new_folder` icon-button (Figma `2305:14261` etc.). Per
user direction the inline row was **removed**; the icon-button inside the
drawer header is the single canonical entry point. Both the Default+Invalid
Move states and the Read/Default upload state surface it via the same
`onCreateFolder` callback.

The drawer-header create-folder icon-button chrome stays per the `2305:14249`
header spec: 28dp square button, 18sp `create_new_folder` icon tinted
`#4f8cf7` (`primary`), opacity 0.4 when the tree is `Loading`.

When the dialog is in `Invalid` state a warning banner still renders between
the drawer and the footer:

| Property | Value |
|---|---|
| Background | `rgba(245,184,66,0.1)` |
| Border | 1dp `rgba(245,184,66,0.3)` |
| Padding | 12dp horizontal / 10dp vertical |
| Corner radius | 10dp |
| Width | fill (300dp inside the dialog) |
| Leading icon | `warning` 16sp, tint `#f5b842` (`warning` extended color) |
| Text | Inter Regular 12sp, tint `#f5b842` — "You can't move a folder into itself or its subfolders." |

In Invalid state: drawer → warning banner → footer. (The inline "Create
folder here" row was removed 2026-05-15 — see "Create-folder action" above.)

### Footer — `2019:13247` / `2019:13261` / `2019:13291` / `2019:13334`

| Property | Value |
|---|---|
| Layout | Row, gap 10dp, `justify-end`, fill width |
| Cancel button | Ghost kind, width 120dp, height 40dp, label "Cancel" |
| Primary button | Primary kind, width 140dp, height 40dp, label "Move" (or "Upload here") |
| Primary disabled state | opacity 0.38 (`Invalid`, `Loading` states) |

The buttons match the existing DS `FoldioButton` definitions (kind=Primary/Ghost,
size=Default).

### Dialog reuse — tablet / landscape

On MEDIUM and EXPANDED window classes the **same** dialog opens. There is no
two-pane variant of the picker — Figma only specifies the 340dp dialog. The
breadcrumb inside the dialog is the non-expandable variant regardless of host
window class.

### What changes vs UPG-014 (current code)

`FoldioFolderPickerDialog` (PR #76) wraps `FoldioFolderTreeDrawer` and `FoldioFolderPickerActionRow`. Current chrome diverges from Figma in several ways:

1. **Dialog width** — Figma is 340dp; verify current modal isn't `fillMaxWidth` on phones.
2. **Title + subtitle pair** — Figma always shows both; current state may show only title.
3. **Title text for Move (n items)** — current "Move 3 items" copy needs to match; verify pluralization wiring through `MovePickerEvent`.
4. **Tree drawer height** — Figma is fixed 349.5dp (Default/Invalid) / 245.5dp (Loading). Current implementation may be intrinsic-height.
5. **"Create folder here" action row** — needs the breadcrumb path hint in JetBrains Mono trailing the label.
6. **Footer buttons** — must be Ghost + Primary `FoldioButton` (not custom). Width 120dp + 140dp. Disabled state opacity 0.38 on Invalid/Loading.
7. **Invalid state warning banner** — currently rendered as snackbar (per WARN-001); Figma puts it INLINE in the dialog body.
8. **Breadcrumb inside drawer header** — currently shows the breadcrumb pill, but per UPG-015 the chrome already matches. Verify reuse is non-expandable.
9. **Locked row** for source folder in Move/Invalid — current code may not visually disable the source row.
