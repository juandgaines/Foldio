# File Management -- Design Cache

> Figma file: https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio
> Date: 2026-04-13
> Cache Status: FRESH -- Extracted from Figma screenshots and design system tokens

## Figma Source

- **File:** https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio
- **Spec:** `docs/spec-sections/002-file-folder-management-spec.md`
- **Frame IDs (Dark):**
  - Files Browser: `8:2`
  - Search: `9:2`
  - Recents: `10:2`
  - Dialogs & Edge Cases: `12:2`
  - Home Screen (reference for storage/FAB): `7:2`
- **Frame IDs (Light):**
  - Files Browser: `312:2`
  - Search: `299:2`
  - Recents: `313:2`
  - Dialogs & Edge Cases: `315:2`
  - Home Screen: `311:2`
- **Direct links:**
  - Dark Files Browser: https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=8-2
  - Light Files Browser: https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=312-2
  - Dark Search: https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=9-2
  - Light Search: https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=299-2
  - Dark Recents: https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=10-2
  - Light Recents: https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=313-2
  - Dark Dialogs: https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=12-2
  - Light Dialogs: https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=315-2

## Design Proof (Screenshots)

Screenshots captured from Figma via `get_screenshot` on 2026-04-13. Re-capture with:
```
get_screenshot(nodeId="<node>", fileKey="p3GmbWG5ZFgHFM4BzXHzCw")
```

| Screen | Theme | Figma Node | Description |
|---|---|---|---|
| Files Browser | Dark | `8:2` | All states: list, grid, context menu, multi-select, empty, error, inline rename, breadcrumb, move picker, landscape, tablet |
| Files Browser | Light | `312:2` | Light mirror of all dark states |
| Files Browser -- List View | Dark | `8:7` | Individual list view phone portrait |
| Files Browser -- Row (5 screens) | Dark | `8:6` | Row of 5 phone screens: list, grid, context menu, multi-select, empty |
| Search | Dark | `9:2` | All states: default, typing, no results, search everywhere, tablet |
| Search | Light | `299:2` | Light mirror of all search states |
| Recents | Dark | `10:2` | Populated, empty, tablet portrait, tablet landscape |
| Recents | Light | `313:2` | Light mirror of all recents states |
| Dialogs | Dark | `12:2` | Delete single, delete batch, storage full, new folder, clear cache, resolve conflict, offline file not found, passphrase, system notifications |
| Dialogs | Light | `315:2` | Light mirror of all dialog states |

---

## Design Tokens

### Color Tokens (from FoldioColors.kt -- Figma-verified)

| Token | Dark | Light | Usage in File Management |
|---|---|---|---|
| `primary` | `#4F8EF7` | `#4F8EF7` | FAB, active tab, search field focus border, sync status icon |
| `onPrimary` | `#FFFFFF` | `#0F0F11` | FAB icon, text on primary buttons |
| `surface` | `#1A1A1F` | `#FFFFFF` | Cards, list item backgrounds, dialog backgrounds |
| `surfaceVariant` | `#222228` | `#F0F0F5` | Context menu background, elevated surfaces |
| `onSurface` | `#F2F2F7` | `#0F0F11` | Primary text (file names, folder names) |
| `onSurfaceVariant` | `#8E8E9A` | `#5A5A68` | Secondary text (dates, sizes, paths), icon tints |
| `background` | `#0F0F11` | `#F8F8FA` | Screen background |
| `outline` | `#2A2A32` | `#E4E4EA` | Dividers between list items, borders |
| `error` | `#F24D4D` | `#F24D4D` | Delete button, error states, destructive actions |
| `onError` | `#FFFFFF` | `#FFFFFF` | Text on destructive buttons |
| `errorContainer` | `#7A1A1A` | `#FDE8E8` | Error banner backgrounds |
| `onErrorContainer` | `#FDE8E8` | `#7A1A1A` | Error banner text |
| `secondary` | `#8E8E9A` | `#6B6B7A` | Inactive bottom nav icons |
| `primaryContainer` | `#1A3866` | `#D7E5FD` | Selected item highlight in multi-select |
| `onPrimaryContainer` | `#D7E5FD` | `#1A3866` | Text on selected items |

### Extended Colors

| Token | Value | Usage |
|---|---|---|
| `extended.success` | `#23C55E` | Synced indicator dot on file items |
| `extended.warning` | `#F5A623` | Conflict indicator on file items, storage warning |
| `extended.offline` | `#6B7280` | Offline status banner, disabled FAB tint |

### Typography Tokens (from FoldioTypography.kt)

| Token | Weight | Size/Line | Usage |
|---|---|---|---|
| `headlineSmall` | ExtraBold 800 | 24/32sp | Screen titles ("Files", "Recents", "Search") -- but Figma shows these as top bar centered title, closer to `titleLarge` at 20sp |
| `titleLarge` | Bold 700 | 20/28sp | Section titles ("Files" top bar) |
| `titleMedium` | Bold 700 | 17/24sp | Dialog titles ("Delete banner_final.png?", "New Folder") |
| `titleSmall` | SemiBold 600 | 15/22sp | File/folder names in list items |
| `bodyMedium` | Normal 400 | 14/20sp | File metadata (date, size) in list items |
| `bodySmall` | Normal 400 | 13/18sp | Dialog body text, breadcrumb paths, file paths in search results |
| `labelLarge` | SemiBold 600 | 15/22sp | Button labels ("Cancel", "Delete", "Create") |
| `labelMedium` | Medium 500 | 12/16sp | Section headers ("TODAY", "YESTERDAY", "THIS WEEK"), form labels |
| `labelSmall` | Medium 500 | 10/14sp | Bottom nav labels |

### Spacing Tokens (from FoldioSpacing)

| Token | Value | Usage |
|---|---|---|
| `xs` | 4dp | Icon-to-text gap in inline elements |
| `sm` | 8dp | Internal padding in chips, horizontal padding in small elements |
| `smMd` | 12dp | Vertical padding within list items |
| `md` | 16dp | Horizontal screen padding, gap between list items and edge, dialog content padding |
| `lg` | 24dp | Dialog internal padding, section gaps |
| `xl` | 32dp | Vertical spacing between major sections |
| `xxl` | 48dp | Top padding in empty states |
| `xxxl` | 64dp | Large empty state illustration spacing |

### Shape Tokens (from FoldioShapes)

| Token | Radius | Usage |
|---|---|---|
| `buttonShape` | 12dp | All buttons (primary, secondary, destructive) |
| `fieldShape` | 12dp | Search text field, folder name input in dialogs |
| `bannerShape` | 12dp | Offline banner, error banner |
| (new) `dialogShape` | 24dp | Dialog containers |
| (new) `cardShape` | 16dp | Grid view thumbnail cards |
| (new) `fabShape` | 16dp | Floating action button |
| (new) `thumbnailShape` | 8dp | Thumbnail images in list/grid |
| (new) `contextMenuShape` | 16dp | Context menu / bottom sheet |

---

## Screens

### 1. File Browser -- List View

- **Figma frame (dark):** `8:7` -- https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=8-7
- **Figma frame (light):** `312:2` (within the light browse page)
- **Layout:** `Column` with `Scaffold`
  - `topBar`: Custom top bar (not standard M3 TopAppBar)
    - Center: "Files" title (`titleLarge`, `onSurface`)
    - Right: Search icon + overflow menu ("..." icon)
    - Left: Back arrow (only when inside a subfolder; root level has no back arrow)
  - `content`: `LazyColumn`
    - Folders first, then files (server-enforced ordering)
    - Each item is a `FileItemRow` component
  - `floatingActionButton`: Blue FAB with "+" icon
  - `bottomBar`: `FoldioBottomBar` (3 tabs: Files selected, Recents, Settings)

#### Top Bar Spec
- Height: 56dp (standard M3)
- Background: `surface` (dark: `#1A1A1F`, light: `#FFFFFF`)
- Title: "Files" centered, `titleLarge` (Bold 20sp), color `onSurface`
- When inside subfolder: title changes to folder name, back arrow appears at left
- Right actions: Search (magnifying glass icon, 24dp), View toggle (grid/list icon, 24dp), Overflow ("..." 24dp)
- Action icon color: `onSurface`
- Action icon padding: 12dp between icons

#### File Item Row Spec
- Height: ~72dp (16dp top/bottom padding + 40dp icon)
- Horizontal padding: 16dp (`md`) from screen edges
- Icon area: 40x40dp rounded rect with `thumbnailShape` (8dp radius)
  - Folder icon: `outline`-colored folder icon on `surfaceVariant` background
  - File type icons: colored backgrounds per file type (see File Type Icon System below)
- Text area (to right of icon, 12dp gap):
  - Primary: File/folder name, `titleSmall` (SemiBold 15sp), `onSurface`
    - Font: JetBrains Mono Medium 15sp (Figma) -- fallback to system monospace if unavailable
  - Secondary: Date + size, `bodyMedium` (Normal 14sp), `onSurfaceVariant`
    - Format: "Mar 15, 2026 . 4.2 MB" (date + dot separator + size)
    - Folders show date only (no size)
- Right side:
  - Sync status indicator: 16dp circle
    - Synced: `#23C55E` (success green) checkmark
    - Syncing: `#4F8EF7` (primary blue) sync arrows icon
    - Conflict: `#F5A623` (warning amber) alert icon
    - Offline: `#6B7280` (offline gray) -- not shown, just absent
  - Overflow menu: 3-dot vertical icon, 24dp, `onSurfaceVariant`
  - Gap between status icon and overflow: 8dp
- Divider: None between items (Figma shows no explicit dividers; items separated by spacing alone)

#### FAB Spec
- Size: 56x56dp
- Shape: `fabShape` (16dp radius)
- Background: `primary` (`#4F8EF7`)
- Icon: "+" (Material Icons `Add`), 24dp, color `onPrimary`
- Position: Bottom-right, 16dp from edge (standard M3 FAB placement)
- When offline: disabled state -- `primary.copy(alpha = 0.4f)` background, icon at `0.6f` alpha
- Elevation: 6dp (standard M3 FAB)

#### Bottom Navigation Spec
- Already implemented in `FoldioBottomBar.kt` with 3 tabs
- Background: `surface` (dark: `#1A1A1F`, light: `#FFFFFF`)
- Active tab: `primary` (`#4F8EF7`) icon + label
- Inactive tab: `onSurfaceVariant` icon, no label
- Figma shows 5 tabs (Home, Files, Recents, Sync, Settings) but current code has 3 (Files, Recents, Settings)
- **For Wave 2:** Use existing 3-tab setup. Home and Sync tabs are future waves.

### 2. File Browser -- Grid View

- **Figma frame (dark):** Within `8:6` row, second screen
- **Layout:** Same scaffold as list view, but content uses `LazyVerticalGrid` (2 columns)
  - `GridCells.Fixed(2)` on phone
  - `GridCells.Adaptive(minSize = 160.dp)` on tablet

#### Grid Card Spec
- Width: fill available (2 columns with 12dp gap between)
- Height: ~160dp total (120dp thumbnail area + 40dp name area)
- Shape: `cardShape` (16dp radius)
- Background: `surfaceVariant` (dark: `#222228`, light: `#F0F0F5`)
- Thumbnail area: 120dp height
  - File has thumbnail: Show thumbnail image, fill, `thumbnailShape` (8dp) inner radius
  - File has no thumbnail: Centered file type icon (48dp) on card background
  - Folder: Centered folder icon (48dp) on card background
- Sync status badge: 12dp circle, positioned top-right of thumbnail area, 8dp inset
- Name area: Below thumbnail
  - Padding: 8dp horizontal, 8dp vertical
  - Text: File name, `bodyMedium` (14sp), `onSurface`, maxLines = 1, ellipsis overflow
- Long press: Same context menu as list view

### 3. File Browser -- Empty State

- **Figma frame (dark):** Within `8:6` row, fifth screen ("Assets" folder empty)
- **Layout:** Centered in content area, above FAB and below top bar
  - Icon: Folder outline icon, 64dp, `onSurfaceVariant` color
  - Title: "This folder is empty", `bodyLarge` (15sp), `onSurface`
  - Subtitle: "Add files using the + button below", `bodySmall` (13sp), `onSurfaceVariant`
  - Gap between icon and title: 16dp
  - Gap between title and subtitle: 8dp
- **Root-level empty (new account):**
  - Same pattern, different text: "No files yet" / "Create a folder to get started"
  - Optional CTA button: "Create folder" using `FoldioPrimaryButton`

### 4. File Browser -- Error State

- **Figma frame (dark):** Within `8:2`, second row first screen ("Couldn't load files")
- **Layout:** Centered vertically in content area
  - Icon: Cloud-error icon (outlined), 64dp, `onSurfaceVariant`
  - Title: "Couldn't load files", `titleSmall` (SemiBold 15sp), `onSurface`
  - Subtitle: "Check your connection and try again", `bodySmall` (13sp), `onSurfaceVariant`
  - Retry button: `FoldioPrimaryButton`, "Retry", width ~120dp (not full width)
  - Gap: icon -> title 16dp, title -> subtitle 8dp, subtitle -> button 24dp
- **Component:** Enhance existing `FoldioErrorState` with icon parameter

### 5. File Browser -- Multi-Select Mode

- **Figma frame (dark):** Within `8:6` row, fourth screen ("3 selected")
- **Layout:** Top bar changes when multi-select is active:
  - Left: Back arrow (exits multi-select)
  - Center: "[N] selected" text, `titleLarge`
  - Right: Action icons: Copy, Download, Share, Delete (24dp icons)
  - Background: `surface`
- Items:
  - Selected items: `primaryContainer` background highlight, checkbox checked (filled `primary`)
  - Unselected items: Normal background, checkbox unchecked (outline only)
  - Checkboxes appear on the left side of each item (replacing file icon area)
- Bottom bar: Hidden during multi-select
- FAB: Hidden during multi-select

### 6. File Browser -- Breadcrumb Navigation (Subfolder)

- **Figma frame (dark):** Within `8:2`, second row third screen ("Assets" with breadcrumb)
- **Layout:** Below the top bar, horizontal scrollable row
  - Format: "Root > Work > Projects > Assets" (current folder highlighted with `primary` color)
  - Each segment is tappable
  - Text style: `bodySmall` (13sp), `onSurfaceVariant` for ancestors, `primary` for current
  - Separator: `Icons.AutoMirrored.Filled.KeyboardArrowRight` icon, 16dp, `onSurfaceVariant`, decorative (`contentDescription = null` — screen readers do not announce it)
  - Horizontal padding: 16dp
  - Vertical padding: 8dp top and bottom

### 7. Create Folder Dialog

- **Figma frame (dark):** Within `12:2`, first row fourth screen ("New Folder")
- **Figma frame (light):** Within `315:2`
- **Layout:** Material3 AlertDialog
  - Background: `surfaceVariant` (dark: `#222228`, light: `#F0F0F5`)
  - Corner radius: 24dp (`dialogShape`)
  - Internal padding: 24dp (`lg`)
  - Title: "New Folder", `titleMedium` (Bold 17sp), `onSurface`
  - Content:
    - Text field: `FoldioTextField` with label (empty or "FOLDER NAME")
    - Placeholder: "Assets" (example name)
    - Error state: Red text below field "A folder with this name already exists", `error` color
  - Actions: Horizontal row at bottom
    - "Cancel": `FoldioSecondaryButton` (outline style)
    - "Create": `FoldioPrimaryButton`
    - Gap between buttons: 12dp
    - Button alignment: Right-aligned
  - Title-to-content gap: 16dp
  - Content-to-actions gap: 24dp

### 8. Rename Dialog

- **Same structure as Create Folder Dialog**
- Title: "Rename"
- Text field prefilled with current file/folder name, text selected
- Error state: "A file with this name already exists"
- Actions: "Cancel" + "Rename" (primary)

### 9. Delete Confirmation Dialog

- **Figma frame (dark):** Within `12:2`, first row first and second screens
- **Layout:** Material3 AlertDialog
  - Background: `surfaceVariant`
  - Corner radius: 24dp
  - Internal padding: 24dp
  - Title: "Delete banner_final.png?" (includes item name), `titleMedium`, `onSurface`
  - Body: "This file will be permanently deleted and cannot be recovered.", `bodySmall`, `onSurfaceVariant`
  - For folders with contents: "This folder and all its contents will be permanently deleted and cannot be recovered."
  - Actions:
    - "Cancel": `FoldioSecondaryButton`. `FoldioDialog.cancelText` has NO default value — callers must pass `stringResource(Res.string.cancel_button)` (or the equivalent) explicitly.
    - "Delete": `FoldioDestructiveButton` (red background `#F24D4D`, white text). While `isConfirmLoading = true`, the destructive button is disabled in-place (no in-button spinner, matching Material's destructive-action pattern).
  - **Batch delete variant:**
    - Title: "Delete 4 files?"
    - Body: "These files will be permanently deleted and cannot be recovered."
    - Same button layout

### 10. Move Picker Screen

- **Figma frame (dark):** Within `8:2`, second row third screen (breadcrumb navigation to select destination)
- **Layout:** Full-screen (not dialog)
  - Top bar: Back arrow + "Move to" title
  - Content: Folder tree
    - Root level items visible
    - Expandable folder nodes (tap to expand/collapse)
    - Current location: highlighted with `primaryContainer` background
    - Each folder row: folder icon + name + expand chevron
    - Indentation: 24dp per nesting level
  - Bottom: Confirm button "Move here", full-width `FoldioPrimaryButton`
  - Bottom padding: 16dp

### 11. Search Screen

- **Figma frame (dark):** `9:2` -- https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=9-2
- **Figma frame (light):** `299:2` -- https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=299-2

#### States (4 phone screens in Figma):

**State 1 -- Default (empty)**
- Top bar: Back arrow + Search text field (auto-focused, no text)
  - Search field: Rounded `fieldShape` (12dp), `surfaceVariant` background
  - Placeholder: "Search files...", `bodyLarge`, `onSurfaceVariant`
  - Focus border: `primary` color
- Below field: Scope chips row
  - "Searching in Projects" chip (gray, `secondaryContainer` bg)
  - "Search everywhere" text link (`primary` color)
- Content area: Centered search icon (64dp, `onSurfaceVariant`) + "Start typing to search" text

**State 2 -- Typing with results**
- Search field: Has query text ("report"), clear X button on right
- Results list: Same `FileItemRow` style as browser
  - File name in JetBrains Mono Medium 15sp
  - Path below: "Work / Projects / Q4" in `bodySmall`, `onSurfaceVariant`
  - Chevron right indicator (">") on right side
- Scope chips still visible below search field

**State 3 -- No results**
- Search field has query text ("xyznotfound")
- Content area: Centered no-results icon (64dp) + "No results for 'xyznotfound'" text

**State 4 -- Search everywhere mode**
- "Searching everywhere" chip is now `primary` colored (active/selected)
- Results span all folders (paths show full hierarchy)

#### Search Field Spec
- Height: ~48dp
- Background: `surfaceVariant`
- Border: 1dp, `primary` when focused, `outline` when unfocused
- Shape: `fieldShape` (12dp)
- Left icon: Magnifying glass, 20dp, `onSurfaceVariant`
- Clear button (when has text): X icon, 20dp, `onSurfaceVariant`
- Text: `bodyLarge` (15sp), `onSurface`
- Horizontal padding: 16dp

#### Search Result Item
- Same height as `FileItemRow` (~72dp)
- Icon: File type icon (40dp, same coloring as browser)
- Name: `titleSmall` (SemiBold 15sp), `onSurface`
- Path: `bodySmall` (13sp), `onSurfaceVariant`
- Right: Chevron right icon, 20dp, `onSurfaceVariant`

### 12. Recents Screen

- **Figma frame (dark):** `10:2` -- https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=10-2
- **Figma frame (light):** `313:2` -- https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=313-2

#### Layout
- Top bar: "Recents" title, centered, `titleLarge`
- Content: `LazyColumn` with sticky section headers
  - Section headers: "TODAY", "YESTERDAY", "THIS WEEK", "EARLIER"
    - Text: `labelMedium` (Medium 12sp, uppercase), `onSurfaceVariant`
    - Padding: 16dp horizontal, 12dp top, 4dp bottom
  - Items: Same `FileItemRow` style
    - Name: `titleSmall`, `onSurface`
    - Metadata: path + " . " + relative time ("Just now", "2 hrs ago", "Yesterday 3:20 PM")
    - Sync status dot: same as file browser
  - Max 20 items (server limit, no pagination)
- Bottom bar: `FoldioBottomBar` with "Recents" tab selected
- No FAB on this screen

#### Empty State
- Centered icon: Clock outline, 64dp, `onSurfaceVariant`
- Text: "No recent files yet", `bodyLarge`, `onSurfaceVariant`
- No CTA button

### 13. Context Menu / Long-Press Menu

- **Figma frame (dark):** Within `8:6` row, third screen (context menu visible)
- **Trigger:** Long-press on any file/folder item, OR tap overflow "..." menu
- **Layout:** Bottom sheet style (slides up from bottom)
  - Background: `surfaceVariant`
  - Corner radius: 16dp top-left and top-right (`contextMenuShape`)
  - Internal padding: 0dp horizontal (items fill width), 8dp top (handle area)
  - Handle bar: 32dp wide, 4dp tall, `onSurfaceVariant` at 0.3 alpha, centered
  - File info header:
    - File type icon (40dp) + file name (`titleSmall`) + metadata (`bodySmall`)
    - Separator: 1dp `outline` divider below header
    - Metadata: "1.8 MB . 302 Document" or date
    - Bottom text: "Modified Mar 13, 2026 - Syncing..."
  - Actions list (each ~48dp height):
    - Rename: pencil icon + "Rename"
    - Move: folder-arrow icon + "Move"
    - Copy: copy icon + "Copy"
    - Download: download icon + "Download"
    - Share: share icon + "Share"
    - Delete: trash icon + "Delete" (BOTH icon and text in `error` color)
  - Icon size: 24dp, color `onSurface` (except Delete which uses `error`)
  - Text: `bodyLarge` (15sp), `onSurface` (except Delete which uses `error`)
  - Gap between icon and text: 16dp
  - Item horizontal padding: 16dp
  - When offline: Rename, Move, Copy, Delete items are disabled
    - Disabled: `onSurfaceVariant` at 0.38 alpha (standard M3 disabled)
    - Only Download and Share remain active (for locally cached files)

### 14. Offline Indicator Banner

- **Figma frame (dark):** Home screen `7:2` third variant ("You're offline")
- **Layout:** Full-width banner below status bar, above content
  - Background: `extended.warning` (`#F5A623`) with 0.15 alpha overlay on `background`
  - Left icon: WiFi-off icon, 20dp, `extended.warning`
  - Text: "You're offline -- showing cached files", `bodySmall` (13sp), `onSurface`
  - Horizontal padding: 16dp
  - Vertical padding: 8dp
  - Shape: `bannerShape` (12dp) -- or no radius (full-width flush to edges)
- **Behavior:** Shown at the top of Files Browser when device has no network
- **FAB:** When offline, FAB is disabled (alpha 0.4, not hidden)

### 15. Storage Usage Bar

- **Figma frame (dark):** Home screen `7:2` (storage card at top)
- **Note:** The storage bar appears on the Home Screen, not directly on Files Browser. But it is referenced in spec 2.3 "Storage and recents" acceptance criteria. The Files Browser top bar has a "..." overflow that could include a "Storage" option. For Wave 2, the storage bar is on the Home screen; devs should not add it to the Files Browser top bar.
- **Layout (Home Screen storage card):**
  - Container: Rounded card, `surfaceVariant` background, 16dp radius
  - Progress ring: 40dp circular progress indicator showing usage percentage
    - Track: `outline` color
    - Fill: `primary` when < 80%, `extended.warning` when 80-95%, `error` when > 95%
  - Text: "4.2 GB of 15 GB used", `bodyMedium`, `onSurface`
  - Label: "Storage used", `labelMedium`, `onSurfaceVariant`

---

## New Design System Components Needed

These components do not exist in the codebase and must be created for file management.

### 1. FileItemRow

The core reusable row for displaying files/folders throughout the app.

```
FileItemRow(
    icon: @Composable () -> Unit,     // File type icon or folder icon
    name: String,                      // File/folder name
    metadata: String,                  // Date, size, path
    syncStatus: SyncStatus?,           // Synced, Syncing, Conflict, null
    onOverflowClick: () -> Unit,       // Three-dot menu
    onLongPress: () -> Unit,           // Context menu
    isSelected: Boolean = false,       // Multi-select mode
    modifier: Modifier = Modifier,
)
```

- Dimensions: height ~72dp, full width
- Padding: 16dp horizontal, 16dp vertical
- Icon: 40x40dp with `thumbnailShape` (8dp radius)
- Name: `titleSmall` (SemiBold 15sp, `onSurface`)
- Metadata: `bodyMedium` (Normal 14sp, `onSurfaceVariant`)
- Icon-to-text gap: 12dp
- Text-to-trailing gap: 8dp

### 2. FileTypeIcon

Colored icon component for file types. Every background + icon-tint pair is routed through `MaterialTheme.colorScheme.*` or `.extended.*` in `rememberFileTypeStyle()` — do NOT hardcode `Color.White` or raw palette constants. The light-theme `onPrimary` is a dark color (`#0F0F11`) for WCAG contrast, so literal "white" references in this doc are for mental mapping only.

| File Extension | Background token | Icon tint token |
|---|---|---|
| Folder | `colorScheme.surfaceVariant` | `colorScheme.onSurfaceVariant` |
| .png, .jpg, .jpeg, .gif, .webp | `colorScheme.primary` | `colorScheme.onPrimary` |
| .pdf | `colorScheme.error` | `colorScheme.onError` |
| .mp4, .mov, .avi | `colorScheme.tertiary` | `colorScheme.onTertiary` |
| .doc, .docx | `colorScheme.primary` | `colorScheme.onPrimary` |
| .xls, .xlsx | `extended.success` | `extended.onSuccess` |
| .pptx, .ppt | `extended.warning` | `extended.onWarning` |
| .zip, .rar | `extended.offline` | `extended.onOffline` |
| .txt, .md | `extended.offline` | `extended.onOffline` |
| Other | `extended.offline` | `extended.onOffline` |

- Container: 40x40dp, `FoldioTheme.shapes.thumbnailShape`
- Icon: 24dp, centered

### 3. FoldioFab

Floating action button matching Figma spec.

```
FoldioFab(
    onClick: () -> Unit,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    icon: @Composable () -> Unit = { Icon(Icons.Default.Add, "Add") },
)
```

- Size: 56x56dp
- Shape: 16dp radius (NOT M3 default which is circular/pill)
- Background: `primary`; disabled: `primary.copy(alpha = 0.4f)`
- Icon: `onPrimary`; disabled: `onPrimary.copy(alpha = 0.6f)`
- Elevation: 6dp

### 4. FoldioDialog

Confirmation dialog matching Figma pattern.

```
FoldioDialog(
    title: String,
    body: String? = null,
    confirmText: String,
    cancelText: String = "Cancel",
    isDestructive: Boolean = false,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
    content: @Composable (() -> Unit)? = null,  // For text field dialogs
)
```

- Background: `surfaceVariant`
- Shape: 24dp radius (`dialogShape`)
- Padding: 24dp internal
- Title: `titleMedium` (Bold 17sp), `onSurface`
- Body: `bodySmall` (13sp), `onSurfaceVariant`
- Buttons: right-aligned, `FoldioPrimaryButton` or `FoldioDestructiveButton` + `FoldioSecondaryButton`
- Title-to-body gap: 8dp
- Body-to-buttons gap: 24dp
- Button-to-button gap: 12dp

### 5. FoldioBottomSheet

For context menu actions.

```
FoldioBottomSheet(
    onDismiss: () -> Unit,
    header: @Composable (() -> Unit)? = null,
    actions: List<BottomSheetAction>,
)

data class BottomSheetAction(
    val icon: ImageVector,
    val label: String,
    val isDestructive: Boolean = false,
    val enabled: Boolean = true,
    val onClick: () -> Unit,
)
```

- Background: `surfaceVariant`
- Top corners: 16dp radius
- Handle: 32w x 4h dp, centered, `onSurfaceVariant` at 0.3 alpha
- Action items: 48dp height, 16dp horizontal padding
- Icon: 24dp, `onSurface` (or `error` for destructive)
- Label: `bodyLarge` (15sp), `onSurface` (or `error` for destructive)
- Icon-label gap: 16dp

### 6. FoldioBreadcrumb

Path navigation for subfolder browsing.

```
FoldioBreadcrumb(
    path: List<BreadcrumbItem>,  // name + id pairs
    onItemClick: (String) -> Unit,  // Navigate to folder by id
)
```

- Height: ~36dp
- Horizontal scrollable
- Segments: `bodySmall` (13sp), `onSurfaceVariant`; current folder: `primary`
- Separator: " > ", `onSurfaceVariant`
- Horizontal padding: 16dp

### 7. FoldioSearchBar

Dedicated search text field.

```
FoldioSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    onClear: () -> Unit,
    onBackClick: () -> Unit,
    placeholder: String = "Search files...",
)
```

- Height: ~48dp
- Background: `surfaceVariant`
- Shape: `fieldShape` (12dp)
- Leading: Back arrow (24dp, `onSurface`)
- Trailing: Clear X when text present (24dp, `onSurfaceVariant`)
- Text: `bodyLarge` (15sp), `onSurface`

### 8. Enhanced FoldioEmptyState

Upgrade existing `FoldioEmptyState` to support icon and optional CTA.

```
FoldioEmptyState(
    message: String,
    icon: ImageVector? = null,
    iconSize: Dp = 64.dp,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
)
```

### 9. SectionHeader

For time-grouped lists (Recents).

```
SectionHeader(
    title: String,  // "TODAY", "YESTERDAY", etc.
    modifier: Modifier = Modifier,
)
```

- Text: `labelMedium` (Medium 12sp, uppercase, 0.5sp tracking), `onSurfaceVariant`
- Padding: 16dp horizontal, 12dp top, 4dp bottom

---

## Existing Components Reused

| Component | Where Used | Notes |
|---|---|---|
| `FoldioPrimaryButton` | Create folder, Move confirm, Retry, Search CTA | No changes needed |
| `FoldioSecondaryButton` | Cancel in all dialogs | No changes needed |
| `FoldioDestructiveButton` | Delete confirm in dialogs | No changes needed |
| `FoldioTextField` | Folder name in Create/Rename dialogs | Reuse as-is with label |
| `FoldioLoadingIndicator` | Loading state for file list | No changes needed |
| `FoldioErrorState` | Error loading files | Enhance with icon parameter |
| `FoldioScaffold` | All screens | Already has FAB + snackbar support |
| `FoldioBottomBar` | Files, Recents tabs | Already implemented with 3 tabs |
| `FoldioInlineErrorBanner` | Could adapt for offline banner | May need color customization |

---

## File Type Icon System

Figma uses colored square icons (40dp, 8dp radius) per file type. Each has a distinct background color and a white icon.

| Type | BG Color | Icon Symbol |
|---|---|---|
| Folder (dark) | `#222228` | Folder outline (`#8E8E9A`) |
| Folder (light) | `#F0F0F5` | Folder outline (`#5A5A68`) |
| Image (.png, .jpg) | `#4F8EF7` | Mountain/image |
| PDF (.pdf) | `#F24D4D` | "PDF" text or document |
| Video (.mp4, .mov) | `#9B6FEB` | Play triangle |
| Document (.doc, .docx) | `#4F8EF7` | Document lines |
| Spreadsheet (.xls, .xlsx) | `#23C55E` | Grid/table |
| Presentation (.pptx) | `#F5A623` | Slide/screen |
| Archive (.zip) | `#6B7280` | Box/package |
| Code/Text (.txt, .md) | `#8E8E9A` | Code brackets |
| Other/Unknown | `#6B7280` | Generic file |

---

## Interaction Flows

### Browse Files Flow
1. App opens -> Files tab is selected by default -> `FileBrowserRoute`
2. Root level shows folders + files -> ordered folders-first
3. Tap folder -> Navigate into it, breadcrumb updates, back arrow appears
4. Tap file -> File preview (Wave 5, not Wave 2)
5. Tap search icon -> Navigate to Search screen
6. Tap grid/list toggle -> Switch view mode (client-side only, persisted locally)

### Create Folder Flow
1. Tap FAB "+" -> Create Folder dialog appears
2. Enter folder name -> "Create" button enabled
3. Tap "Create" -> API call `POST /api/v1/items` with type=FOLDER
4. Success -> Dialog dismissed, new folder appears in list
5. Error (duplicate name) -> Red error text below field: "A folder with this name already exists"
6. Cancel -> Dialog dismissed, no action

### Rename Flow
1. Long-press item OR tap "..." -> Context menu
2. Tap "Rename" -> Rename dialog with prefilled name (text selected)
3. Edit name -> "Rename" button enabled
4. Tap "Rename" -> API call `PATCH /api/v1/items/{id}` with new name
5. Success -> Dialog dismissed, name updates immediately in list
6. Error (duplicate) -> Red error text

### Delete Flow
1. Context menu -> Tap "Delete"
2. Delete confirmation dialog appears
3. For folders with contents: Warning text about deleting all contents
4. Tap "Delete" (red) -> API call `DELETE /api/v1/items/{id}`
5. Success -> Item removed from list immediately (optimistic UI)
6. Error -> Snackbar with error message

### Batch Operations Flow
1. Long-press to enter multi-select mode
2. Top bar changes to selection mode: "[N] selected" + action icons
3. Tap items to select/deselect
4. Batch delete: Tap delete icon -> Batch delete confirmation dialog
   - "Delete [N] files?" with count
   - Confirm -> `POST /api/v1/items/batch-delete-async` -> 202 + operationId
   - Monitor via SSE events (OPERATION_PROGRESS, OPERATION_COMPLETED, OPERATION_FAILED)
5. Batch move: Tap move icon -> Move Picker screen
   - Select destination folder -> Confirm
   - `POST /api/v1/items/batch-move-async` -> 202 + operationId
6. Exit multi-select: Tap back arrow in top bar

### Move Flow
1. Context menu -> Tap "Move"
2. Move Picker screen opens (full screen)
3. Browse folder tree -> Tap to expand/collapse
4. Current location highlighted
5. Tap "Move here" -> API call `PATCH /api/v1/items/{id}` with new parentId
6. Success -> Return to browser, item moved
7. Error -> Snackbar

### Search Flow
1. Tap search icon in Files Browser top bar
2. Search screen opens with auto-focused search field
3. Type query -> Results appear below (debounced, 300ms)
4. Tap result -> Navigate to that file's parent folder with file highlighted
5. Scope chips: "Searching in [current folder]" (default) vs "Search everywhere"
6. Clear field -> Return to default state

### Offline Behavior
- Banner appears at top: "You're offline -- showing cached files"
- FAB disabled (can't create folders offline)
- Context menu: Rename, Move, Copy, Delete disabled (greyed out)
- Only Download (for cached) and Share remain active
- Previously loaded file list remains visible from local cache

---

## Design Decisions

### D1: Bottom Nav Tab Count
Figma shows 5 tabs (Home, Files, Recents, Sync, Settings) but current code has 3 (Files, Recents, Settings). Home and Sync are future waves. **Decision:** Keep 3 tabs for Wave 2. The 5-tab nav will be introduced when Home and Sync features are built.

### D2: Storage Bar Placement
The spec requires storage visibility. Figma places it on the Home screen, not the Files Browser. **Decision:** Storage bar stays on Home screen (future wave). Files Browser has no inline storage bar.

### D3: Share/Export
Spec 2.3 requires share/export via context menu. Figma shows Share icon in context menu. **Decision:** Include Share action in context menu for Wave 2 (platform `Intent.ACTION_SEND` on Android, `UIActivityViewController` on iOS).

### D4: View Mode Persistence
Grid/list toggle is client-side only. **Decision:** Persist preference in local key-value store (not Room, not server). Default: list view.

### D5: Folder Name Validation
Figma shows error for duplicate folder names. **Decision:** Client validates against known siblings (from loaded list). Server also validates and returns 409 Conflict.

### D6: Context Menu vs Bottom Sheet
Figma shows a bottom sheet style context menu. **Decision:** Use Material3 `ModalBottomSheet` rather than `DropdownMenu`, matching the Figma pattern.

### D7: Copy and Download actions
Figma shows Copy and Download in the context menu. These are future features (not in spec 002 acceptance criteria). **Decision:** Include them in the bottom sheet but mark as disabled/greyed with a "Coming soon" hint, OR omit them entirely for Wave 2. Prefer omitting to avoid dead-end UI.

### D8: Search Scope Chips
Figma shows "Searching in [folder]" and "Search everywhere" chips. **Decision:** Initial search scope is current folder. "Search everywhere" is a toggle that changes the API query scope. Implement both for Wave 2 as the API supports it.

---

## Tablet / Landscape Considerations

Figma includes tablet and landscape designs:

### Tablet Portrait (node 8:2, lower section)
- Two-pane layout: Left side = folder tree, Right side = file list/grid
- Side rail navigation (vertical icon strip) replaces bottom bar
- Same file item rows, but more horizontal space
- **Implementation:** Use `ListDetailPaneScaffold` from Material3 Adaptive

### Tablet Landscape (node 8:2, bottom section)
- Same two-pane, but wider
- Grid view shows more columns
- **Implementation:** `GridCells.Adaptive(minSize = 160.dp)` handles this automatically

### Phone Landscape (node 8:2, middle section)
- Same as portrait but content reflows
- Bottom bar still present
- FAB still bottom-right

**Note for Wave 2:** Focus on phone portrait first. Tablet layouts are P2 and can be deferred using `ListDetailPaneScaffold` adaptive pattern.

---

## Shapes to Add to FoldioShapes.kt

```kotlin
@Immutable
data class FoldioShapes(
    val fieldShape: Shape = RoundedCornerShape(12.dp),
    val buttonShape: Shape = RoundedCornerShape(12.dp),
    val tabPill: Shape = RoundedCornerShape(9.dp),
    val bannerShape: Shape = RoundedCornerShape(12.dp),
    // New for file management:
    val dialogShape: Shape = RoundedCornerShape(24.dp),
    val cardShape: Shape = RoundedCornerShape(16.dp),
    val fabShape: Shape = RoundedCornerShape(16.dp),
    val thumbnailShape: Shape = RoundedCornerShape(8.dp),
    val contextMenuShape: Shape = RoundedCornerShape(
        topStart = 16.dp, topEnd = 16.dp,
        bottomStart = 0.dp, bottomEnd = 0.dp
    ),
)
```

---

## Spec-to-Screen Mapping

| Spec Criterion | Screen(s) | Status |
|---|---|---|
| Folder creation at root + nested | Create Folder Dialog | Designed |
| Rename file/folder | Rename Dialog + context menu | Designed |
| Move file/folder | Move Picker Screen + context menu | Designed |
| Delete file/folder + contents warning | Delete Dialog (single + batch) | Designed |
| Batch delete + batch move | Multi-Select Mode + batch dialogs | Designed |
| List/grid view toggle | List View + Grid View | Designed |
| Search by name | Search Screen (4 states) | Designed |
| Storage visibility | Home Screen (separate wave) | Noted, not in Files Browser |
| Recents surface | Recents Screen (populated + empty) | Designed |
| Share/export | Context menu Share action | Designed |
| Offline indicator | Offline Banner | Designed |
| Error/retry | Error State | Designed |
| Empty state | Empty State (folder + root) | Designed |
