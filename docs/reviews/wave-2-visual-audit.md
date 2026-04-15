# Visual Audit: Wave 2 — File Management

Compared Figma screenshots (fetched via MCP `get_screenshot`) against implementation code.

**Figma file:** `p3GmbWG5ZFgHFM4BzXHzCw`
**Date:** 2026-04-13

---

## File Browser (Figma 8:7, 312:2)

| Element | Figma | Code | Status |
|---|---|---|---|
| Title alignment | Centered | `CenterAlignedTopAppBar` | PASS (fixed) |
| Title text | "Files" / folder name | `titleLarge` | PASS |
| Top bar actions | Search + "..." overflow | Search + grid/list toggle | DEVIATION (grid toggle not in Figma but useful UX) |
| Top bar insets | Single status bar padding | `windowInsets = WindowInsets(0)` | PASS (fixed) |
| Bottom bar | Single | Root Scaffold only | PASS (fixed) |
| File item height | ~72dp | `FileItemRow` height 72dp | PASS |
| File type icons | Colored 40dp rounded rect | 40dp + `thumbnailShape` (8dp) | PASS |
| Icon-to-text gap | 12dp | `HorizontalSpacer(12.dp)` | PASS |
| Name typography | `titleSmall` (SemiBold 15sp) | `titleSmall` | PASS |
| Metadata typography | `bodyMedium` (14sp) | `bodyMedium` | PASS |
| Metadata format | "Mar 15, 2026 . 4.2 MB" | `formatFileMetadata` with middle dot | PASS |
| Sync status dot | 16dp colored circle | `SyncStatusIndicator` 16dp | PASS |
| Overflow icon | 3-dot vertical | `MoreVert` icon | PASS |
| FAB size | 56dp | 56dp | PASS |
| FAB shape | 16dp radius | `fabShape` (16dp) | PASS |
| FAB color | `primary` (#4F8EF7) | `primary` | PASS |
| FAB disabled | 0.4f alpha bg, 0.6f icon | Matches | PASS |
| Empty state | Folder icon + "No files yet" + "Create folder" button | Matches | PASS |
| Error state | Cloud-off icon + "Couldn't load files" + Retry | Matches | PASS |
| Offline banner | WifiOff icon + "You're offline" | Matches | PASS |
| Breadcrumb | "Root > Work > ..." horizontal scroll | `FoldioBreadcrumb` | PASS |

## Search (Figma 9:2)

| Element | Figma | Code | Status |
|---|---|---|---|
| Back arrow | Left side | `ArrowBack` in nav icon | PASS |
| Search field | Filled, blue focus border | `TextField` with border | PASS |
| Scope chips | "Searching in Projects" + "Search everywhere" | Not implemented | DEFERRED (Wave 2 scope) |
| Result row: icon | Colored file type icon | `FileTypeIcon` | PASS |
| Result row: name | `titleSmall` | `titleSmall` | PASS |
| Result row: subtitle | Folder path "Work / Projects / Q4" | Date/size (no parent path from API) | DEVIATION (data limitation) |
| Result row: chevron | ">" arrow right side | `KeyboardArrowRight` 20dp | PASS |
| No results state | Sad face + message | `FoldioEmptyState` | PASS |
| Top bar insets | Single status bar | `windowInsets = WindowInsets(0)` | PASS (fixed) |

## Recents (Figma 10:2)

| Element | Figma | Code | Status |
|---|---|---|---|
| Title alignment | Centered | `CenterAlignedTopAppBar` | PASS (fixed) |
| Section headers | "TODAY", "YESTERDAY", etc. | `SectionHeader` with `labelMedium` | PASS |
| Item subtitle | "/folder . relative time" | `formatRelativeTime` only (no folder path) | DEVIATION (data limitation) |
| Empty state | Clock icon + "No recent files yet" | `Schedule` icon + message | PASS |
| Top bar insets | Single status bar | `windowInsets = WindowInsets(0)` | PASS (fixed) |

## Dialogs (Figma 12:2)

| Element | Figma | Code | Status |
|---|---|---|---|
| Delete dialog | Title + body + Cancel/Delete | `FoldioDialog` isDestructive | PASS |
| New Folder dialog | Input + inline error | `FoldioDialog` + `FoldioTextField` | PASS |
| Dialog shape | 24dp radius | `dialogShape` (24dp) | PASS |
| Rename dialog | Input prefilled + inline error | `FoldioDialog` + `FoldioTextField` | PASS |

## Move Picker (Figma 312:2 subset)

| Element | Figma | Code | Status |
|---|---|---|---|
| Title "Move to" | Left-aligned with back arrow | `TopAppBar` with nav icon | PASS |
| Folder tree | Expand/collapse with indent | `FolderRow` with depth indent | PASS |
| Selected highlight | `primaryContainer` bg | `primaryContainer` on selected | PASS |
| Top bar insets | Single status bar | `windowInsets = WindowInsets(0)` | PASS (fixed) |

---

## Issues Fixed in This Audit

1. **Double bottom bar** — Root Scaffold + screen Scaffold both rendered `FoldioBottomBar`. Removed from screen level.
2. **Title alignment** — Changed `TopAppBar` to `CenterAlignedTopAppBar` on FileBrowser and Recents.
3. **Double status bar padding** — Added `windowInsets = WindowInsets(0)` to all inner TopAppBars since root Scaffold handles system insets.

## Known Deviations (Not Bugs)

1. **Grid/list toggle** — Not in Figma design, but useful UX addition. Figma shows "..." overflow.
2. **Search result subtitle** — Figma shows folder path ("Work / Projects / Q4"), implementation shows date/size. API doesn't return parent folder path in search results.
3. **Recents item subtitle** — Figma shows "/folder . relative time", implementation shows relative time only. Same data limitation.
4. **Bottom nav tabs** — Figma shows 5 (Home, Files, Recents, Sync, Settings), implementation has 3 (Files, Recents, Settings). Acceptable for Wave 2.
