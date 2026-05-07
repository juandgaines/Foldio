# DS Components Trees

**Status (2026-05-07):** intentionally empty.

The `kmp-visual-comparison` skill compares **Figma trees vs android-cli layout JSON** for full screens. Both sides are full screen hierarchies; the diff catches structural drift between Figma's intended layout and the rendered Android view tree.

DS components don't fit this workflow:

1. They aren't full screens. android-cli captures the layout of a running screen; an isolated DS component has no equivalent live layout JSON to diff against.
2. They're verified visually instead. PR #34 introduces `@PreviewTest` + golden PNGs for every full DS component, and the **golden-vs-Figma image diff** is the canonical visual gate (see `dsm-003-2026-05-07-goldens-vs-figma-audit.md`). That's a stronger check for a component-shaped artifact than a tree diff would be.
3. The component inventory lives in `../ds-components-inventory.md` with per-component Figma node IDs + screenshot references. If you ever need a tree for a specific component, fetch on-demand via `mcp__figma__get_metadata(<componentNodeId>)` and save here ad hoc.

**TL;DR:** DS components → goldens vs Figma PNGs. Features (full screens) → trees vs android-cli + screenshots vs Figma.
