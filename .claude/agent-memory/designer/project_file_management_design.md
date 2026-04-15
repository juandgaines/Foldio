---
name: File Management Design Cache Written
description: Wave 2 file management design cache written at docs/design-cache/file-management.md covering all 15 screens, 9 new DS components, both themes
type: project
---

Comprehensive design cache written for Wave 2 File Management on 2026-04-13.

**Why:** Dev agents need this cache to implement file browser, search, recents, dialogs, and context menus without calling Figma MCP.

**How to apply:** When implementing any file management screen, read `docs/design-cache/file-management.md` for exact measurements, colors, spacing, typography, and component specs. The cache covers:
- 15 screens/states: list view, grid view, empty, error, multi-select, breadcrumb, create folder dialog, rename dialog, delete dialog, move picker, search (4 states), recents, context menu, offline banner
- 9 new DS components: FileItemRow, FileTypeIcon, FoldioFab, FoldioDialog, FoldioBottomSheet, FoldioBreadcrumb, FoldioSearchBar, enhanced FoldioEmptyState, SectionHeader
- 4 new shape tokens: dialogShape(24dp), cardShape(16dp), fabShape(16dp), thumbnailShape(8dp), contextMenuShape(16dp top)
- Figma node IDs: dark 8:2/9:2/10:2/12:2, light 312:2/299:2/313:2/315:2
- All interaction flows: browse, create, rename, delete, batch ops, move, search, offline
