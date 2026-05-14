---
name: folder-tree-by-level-model
description: Folder-tree-drawer DS atom is by-level drill-down, NOT indented tree. Current 139-LOC impl targets a retired Figma node.
metadata:
  type: project
---

The DS `folder-tree-drawer` (formerly `1114:1579`, retired) was replaced with a new `FolderTreeDrawer` master at `2305:14279` (showcase) on or before 2026-05-13. Variants are `Mode=ByLevel` × `State=Root | Nested | Loading | Invalid`:

- Root (`2305:14223`) — "Folders" header label + create-folder icon-button; 5 sibling folder rows
- Nested (`2305:14248`) — Breadcrumb in header + create-folder icon-button; 3 folder rows
- Loading (`2313:14260`) — same header + 4 skeleton rows (Medium/Long/Short/Medium)
- Invalid (`2315:14262`) — same header + 1 disabled (`lock` icon, `opacity=0.4`) row above enabled rows

**Why:** the design lead moved from indented tree to by-level drill-down so a single 280dp panel works as both phone-modal (inside FolderPicker) and tablet persistent rail.

**How to apply:**
- Current `composeApp/.../FoldioFolderTreeDrawer.kt` (139 LOC, indented LazyColumn with depth*16dp insets + expand/collapse chevrons + trailing Check on selected) is **wrong model**. Its `FolderTreeNode(id, name, depth, isExpanded, hasChildren)` data type and `onToggleExpand` callback both disappear in the rewrite.
- The existing screenshot golden `FoldioFolderTreeDrawerPreview_Folder tree drawer_3cfdecb3_0.png` shows `Documents > 2026 > Q1 / Q2` — that's the retired design; the golden must be deleted (or, equivalently, will diverge once the preview body changes) in Phase B3.
- Tablet two-pane rail is NOT a separate Figma variant — node `2305:14279` is the showcase container, not a tablet-only frame. The master `State=Root` IS the tablet rail at 280dp width.
- The `FolderPicker` (`2019:13338`, 5 mode×state variants) is now a DS atom and should land as `FoldioFolderPickerDialog` in `core/designsystem/components/`.

See [[folder-tree-figma-gaps]] for the gaps still owed by the design lead.
