---
name: folder-tree-figma-gaps
description: Open Figma gaps in the 2026-05-13 folder-tree redesign — needs design-lead follow-up before Phase B3.
metadata:
  type: project
---

While capturing the revised `folder-tree-drawer` + `folder-picker` masters on 2026-05-13, four undrawn states surfaced. Each blocks a piece of Phase B2/B4 implementation; presentation-dev will need to invent something reasonable and the audit (Phase B5) must call it out.

1. **No `Selected` row variant** on FolderTreeDrawer. The tablet-rail consumer needs one (current folder's row should look different). Phase B2 ships `primary.copy(alpha=0.12f)` background + folder icon tinted `primary`, no trailing Check. Flag for design lead.
2. **"Create folder here" inline-edit affordance** is undrawn. The link is present, but tapping it has no defined visual. Borrow `FoldioRenameDialog` pattern (`1151:2608`) until a dedicated frame ships.
3. **Breadcrumb dropdown overflow** inside the picker header — when path is long, does the breadcrumb collapse into a `…` dropdown like the standalone breadcrumb `1110:1606`? Assume yes; reuse existing behavior.
4. **Panel-level error state** for tree fetch failure (network down, 500). Figma ships Loading + row-level Invalid, but no "retry" surface. Flag as follow-up frame.

**Why:** the redesign is mid-flight; design lead may not have drawn every state before the implementation work was scheduled.

**How to apply:** when reading screen-level cache entries that consume folder-tree, expect these four states to be undefined. Make the conservative call, document the assumption inline in the cache, and never let it block the audit — flag and move on.
