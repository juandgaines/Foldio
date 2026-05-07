# Files Browsing — Screenshot Directory

**Date:** 2026-05-07

This directory should hold one PNG per screen referenced in
`../files-browsing.md`. Screenshots were not persisted in the dispatch that
authored the design cache because the agent had no shell to download
short-lived `mcp__figma__get_screenshot` URLs.

## How to populate

For each screen entry in `../files-browsing.md`, run:

```
mcp__figma__get_screenshot(
  fileKey = "p3GmbWG5ZFgHFM4BzXHzCw",
  nodeId  = "<screen node id>",
)
```

Then `curl` the returned URL to the matching filename:

| File | Figma node |
|---|---|
| `01-list-view.png` | `1139:1601` |
| `02-grid-view.png` | `1139:1727` |
| `03-context-menu.png` | `1139:1847` |
| `04-multi-select.png` | `1139:1954` |
| `05-empty-state.png` | `1139:2064` |
| `06-move-picker.png` | (unresolved — see "Unresolved nodes" in cache) |
| `07-rename-dialog.png` | `1140:2125` |
| `08-breadcrumb-dropdown.png` | `1140:2225` |

Tablet/landscape screens (9–11) require resolving the Row 2 strip frame ID
first — see the cache's "Unresolved nodes" section.

URLs returned by `get_screenshot` are short-lived; persist them locally
within the same session. Re-run on demand if URLs expire.
