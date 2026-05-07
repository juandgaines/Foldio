# Home — Cache Regeneration Blocked (2026-05-07 dispatch)

**Status:** still BLOCKED for the Home feature. Files browsing partially captured (see `files-browsing.md` provenance table).

## What this dispatch attempted

- `mcp__figma__get_screenshot(755:3)` succeeded — feature-strip PNG URL captured (see Provenance below).
- `mcp__figma__get_metadata(755:3)` exceeded the 25K-token Read cap; MCP host saved the response to
  `/Users/juandroiddev/.claude/projects/-Users-juandroiddev-Documents-pl-coding-mentorship-Foldio/a99ff60b-cf9f-4a4b-a944-3a06db621332/tool-results/mcp-figma-get_metadata-1778168157433.txt` (74,763 chars on a single JSON line).
- `mcp__figma__get_design_context(755:3, excludeScreenshot=true)` also exceeded the cap; saved to
  `/Users/juandroiddev/.claude/projects/-Users-juandroiddev-Documents-pl-coding-mentorship-Foldio/a99ff60b-cf9f-4a4b-a944-3a06db621332/tool-results/mcp-figma-get_design_context-1778168201546.txt` (74,827 chars).

## Why grep/jq from the dispatch's tool surface couldn't unblock it

The agent's tool list in this dispatch did **not** include `Bash`. It included only `Read`, `Write`, `Edit`, `Grep`, `Glob`, plus the Figma MCP tools. The two oversize files are stored as a single JSON line each, so:

- `Read` rejects them (>25K tokens for a single-line slice).
- `Grep` (ripgrep) confirms patterns exist but emits `[Omitted long matching line]` instead of the matched substring — there is no way to print a sub-region or surrounding context of a single megabyte line through the Grep tool's API.
- `head_limit` does not slice lines; it caps line count.

The matching probes that **did** confirm content (so a Bash-equipped follow-up dispatch knows what to look for):

| Search | Result | Indicates |
|---|---|---|
| `Recents` | matches | At least one Recents-named frame inside `755:3` |
| `Phone ` | matches | Phone-orientation child frames exist |
| `Tablet` | matches | Tablet-orientation child frames exist |
| `Empty` | matches | An empty-state child frame exists |
| `Default` | no match | No frame named `... Default` in this dump |
| `Loading` | no match | No frame named `... Loading` in this dump |
| `Sync` | no match | No frame named `... Sync` in this dump |

So the structure inside `755:3` is **not** the same `screen · N · Variant` naming used by Files browsing (`1139:1595`). It is more likely organized as `Phone — Home`, `Phone — Recents`, `Phone — Empty`, `Tablet — Home`, etc. The `screen ·` prefix that worked for Files browsing **does not** appear in the Home dump (probed in the previous dispatch).

## What unblocks this in the next dispatch

Any **one** of these:

1. **Bash + jq.** Run on the saved metadata JSON file:
   ```bash
   FILE=/Users/juandroiddev/.claude/projects/-Users-juandroiddev-Documents-pl-coding-mentorship-Foldio/a99ff60b-cf9f-4a4b-a944-3a06db621332/tool-results/mcp-figma-get_metadata-1778168157433.txt
   jq -r '.[] | select(.type == "text") | .text' "$FILE" \
     | grep -oE '<frame id="[0-9]+:[0-9]+" name="[^"]+" x="[0-9]+"' \
     | sort -u
   ```
   That yields the top-level frame IDs + names. Pass those into a follow-up dispatch.
2. **Manual node IDs from a human reviewer.** Open the Figma file in the desktop app, hover the top-level frames inside `755:3`, copy each node ID from the URL bar.
3. **A `get_metadata` call with `depth=1`.** The Figma MCP tool does not currently expose a depth parameter, but if/when it does, calling it on `755:3` with depth=1 would produce a small enough response to fit in context.

## What was captured (provenance)

| Asset | URL / path |
|---|---|
| Home feature-strip PNG (`755:3`) | https://www.figma.com/api/mcp/asset/25a2c184-bf6d-4f74-b4be-1e04fc17e636 (expires ~2026-05-14) |
| `get_metadata(755:3)` raw dump | `/Users/juandroiddev/.claude/projects/-Users-juandroiddev-Documents-pl-coding-mentorship-Foldio/a99ff60b-cf9f-4a4b-a944-3a06db621332/tool-results/mcp-figma-get_metadata-1778168157433.txt` |
| `get_design_context(755:3)` raw dump | `/Users/juandroiddev/.claude/projects/-Users-juandroiddev-Documents-pl-coding-mentorship-Foldio/a99ff60b-cf9f-4a4b-a944-3a06db621332/tool-results/mcp-figma-get_design_context-1778168201546.txt` |

Once child frame IDs are known, the next dispatch should run, per child screen:
- `mcp__figma__get_screenshot(<id>)` → save URL.
- `mcp__figma__get_metadata(<id>)` → save raw response to `docs/design-cache/home-trees/<filename>.json` (mirror the layout used by `files-browsing-trees/`).
- `curl` the screenshot to `docs/design-cache/home-screenshots/<filename>.png`.

Then rewrite `home.md` with the same shape as `files-browsing.md` (per-screen layout breakdown, DS components by name + node ID, deep links, drift flags, dark-only).

## Sibling agent note

This agent was scoped to Home + Files browsing only. The four unresolved screens for Files browsing (Move Picker · screen 6, plus screens 9–11 adaptive) were also not enumerable in this dispatch — same reason: `get_metadata(1139:1595)` exceeds the read budget and grep cannot print sub-line matches. Those screens are still flagged as "needs human input" in `files-browsing.md` under "Unresolved nodes".
