# Home — Design Cache

**Date:** 2026-05-07
**Figma file key:** `p3GmbWG5ZFgHFM4BzXHzCw`
**Feature root node:** `755:3`
**Deep link:** https://www.figma.com/design/p3GmbWG5ZFgHFM4BzXHzCw/Foldio?node-id=755-3
**Spec (closest match by `CLAUDE.md` table):**
[`docs/spec-sections/002-file-folder-management-spec.md`](../spec-sections/002-file-folder-management-spec.md)
(Home is the entry surface for file/folder browsing; cross-references
`013-performance-spec.md` and `008-offline-access-spec.md` for empty-state
handling and offline access.)

> **Dark mode only — light deferred.** This iteration ships dark theme only.
> Existing `ColorScheme.extended.*` tokens are canonical; do **not** propose
> `Theme=Light` variants. Memory: `feedback_dark_only_this_iteration.md`.

> **DS source of truth.** When a screen references a component by name,
> match it against
> [`ds-components-inventory.md`](./ds-components-inventory.md). The DS
> node wins on disagreement.

---

## Status: BLOCKED (enumeration failure) — re-confirmed 2026-05-07

**This cache could not be regenerated in the current dispatch.** Both
`mcp__figma__get_metadata` and `mcp__figma__get_design_context` against
node `755:3` returned payloads larger than the agent's context budget
(74,763 chars and 74,827 chars respectively, both saved by the MCP host
to single-line JSON files that exceed the 25,000-token Read limit).
Without shell access the agent could not stream-process those files to
extract the screen-frame index.

**A second 2026-05-07 dispatch re-confirmed the block** — see
[`home-blocked.md`](./home-blocked.md) for the latest investigation,
including ripgrep evidence that the inside of `755:3` does **not** use the
`screen · N · Variant` naming pattern that worked for Files browsing
(`1139:1595`). The Home subtree appears to be organized as `Phone — Home`,
`Phone — Recents`, `Tablet — …` etc., but the actual frame node IDs were
not extractable through Read/Write/Edit/Grep/Glob alone.

The MCP error explicitly instructed the agent:

> *"The design was too large to fit into context with
> get_design_context. Instead you have received a sparse metadata
> response, you MUST call get_design_context on the IDs of the
> sublayers to get the full code. Split up the calls to ensure the
> sublayers do not also exceed the context limit."*

The agent **does not have the sublayer IDs** because the metadata
response that should carry them is itself larger than the read budget.
The standard approach (calling `get_metadata` on the parent and then
recursing) failed at the parent step.

### What the agent did capture

- **Feature-strip screenshot** (`1:705`-equivalent for Home):
  `mcp__figma__get_screenshot` on `755:3` returned a 121 × 1024 PNG
  *(asset URL:
  `https://www.figma.com/api/mcp/asset/0b4dcd4c-8baa-42d3-89cb-65e755ed5ed0`,
  expires ~7 days from 2026-05-07)*. The narrow width (121 px) suggests
  the Home page is laid out as a vertical column of phone frames rather
  than the horizontal row used by the auth feature.
- **Variable definitions** for `755:3`: empty map (no published Figma
  variables on this feature), same as auth.
- **Probe attempts on adjacent IDs** (`755:4`, `755:5`, `755:7`,
  `755:50`, `755:100`, `755:200`, `755:500`, `755:1000`, `756:3`,
  `800:2`): all returned `invalid node ID`. The Home feature does not
  use the simple sequential numbering the auth feature does.

### What is needed to unblock

Any one of the following will let a follow-up dispatch produce this cache:

1. **Shell-aided enumeration.** The dumped metadata JSON is at
   `/Users/juandroiddev/.claude/projects/-Users-juandroiddev-Documents-pl-coding-mentorship-Foldio/<session>/tool-results/mcp-figma-get_metadata-*.txt`
   — `jq -r '.[3].text' file.txt | grep -oE 'frame id="[^"]+" name="[^"]+"' | head -40`
   would reveal the top-level frames. The current Designer agent has no
   shell access (`Bash` is not in its tool list).
2. **A list of Home sub-section node IDs** from a human reviewer (open
   Figma, hover the top-level frames inside `755:3`, copy node IDs
   from the URL bar). Likely there are 3–6 sub-section containers
   (Home / Recents / Empty / Offline / etc.) at IDs we can probe one
   at a time the same way the auth dispatch handled `1:709`,
   `1:804`, `1:1056`.
3. **A Figma export of `755:3` as PNGs** (one per screen) plus a
   text list of frame names. A reviewer could attach those as a
   one-shot input.

Once any of those land, the next Designer dispatch should re-run on
`755:3` only — auth and the other batch-1/2/3 features do not need to
be redone.

---

## Provenance

| Asset | Source |
|---|---|
| Home feature strip PNG (`755:3`) | `https://www.figma.com/api/mcp/asset/0b4dcd4c-8baa-42d3-89cb-65e755ed5ed0` |
| `get_metadata` raw dump | `/Users/juandroiddev/.claude/projects/-Users-juandroiddev-Documents-pl-coding-mentorship-Foldio/<session>/tool-results/mcp-figma-get_metadata-1778165764396.txt` |
| `get_design_context` raw dump | `/Users/juandroiddev/.claude/projects/-Users-juandroiddev-Documents-pl-coding-mentorship-Foldio/<session>/tool-results/mcp-figma-get_design_context-1778165813059.txt` |

---

## What this cache will contain when unblocked

For consistency with `auth.md`, the regenerated Home cache should
include:

- A section per Home sub-area (Home tab landing, Recents tab, Offline
  tab if it has one, plus any modal / sheet states)
- For each screen: layout breakdown referencing DS components by name
  (e.g. `app-bar / brand` (`925:203`), `nav` Style=BottomBar
  SyncDot=None / Syncing / Failed (`1052:763`), `file-list-item · v2`
  Sync=Synced/etc. (`1375:8169`), `empty-state`
  Scenario=NoRecent/UpToDate (`813:324`),
  `ongoing-operations-pill` State=Active / HasFailures
  (`1357:8177`), `sync-badge` (`1001:472`),
  `pagination-footer` (`1154:2592`),
  `pull-to-refresh` (`1155:2596`),
  `skeleton` Kind=ListRow (`1165:3766`))
- Variable bindings (token-level) — same observed dark token set
  documented in `auth.md` (file's variables map is empty, so the same
  observed-token table applies)
- States/edge cases drawn (loading, empty, error, offline, sync-up-to-date)
- Inline screenshot references (`![](./home-screenshots/<screen>.png)`)
- **Cross-spec link** — `002-file-folder-management-spec.md` is the
  primary; also touches `008-offline-access-spec.md`,
  `013-performance-spec.md`, `006-multi-device-sync-spec.md` for the
  sync-pill + sync-dot integration
- **Drift flags** referencing the DS inventory's `nav` (Drawer + Rail
  not implemented), `file-list-item · v2` (Drag / Stale / ContextMenu
  drift), `sync-badge` (12 states vs current ≤7), `skeleton`
  (likely net-new), `ongoing-operations-pill` (HasFailures may not
  exist) — see DS inventory "Cross-cutting drift summary" lines
  750–774 for the full list
