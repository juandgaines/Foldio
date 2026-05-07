---
name: Large Figma sections — get_metadata exceeds tool-output token limit
description: Figma sections containing 16+ phones (~74K char XML) blow past the inline tool-output limit; saved file is unreadable without shell/jq. Walk children sequentially or accept partial enumeration.
type: feedback
---

`mcp__figma__get_metadata(nodeId=<section>)` for large sections like Sync Tab v2 (`1444:8111`,
16+ phones + tablet/desktop + proof strip) returns ~74,538 characters and is auto-saved to
`/Users/.claude/projects/.../tool-results/mcp-figma-get_metadata-<id>.txt`. Read tool errors
("file content X tokens exceeds maximum 25000") because the entire output is on one JSON line.
Grep refuses to print the long match line. No jq without shell.

**Why:** 2026-05-07 sync section enumeration. Cache claimed 16+1 phones. Could only enumerate
phones A–E (`1444:8115/8208/8291/8385/8483`) by sequential ID probing. Phones F–P used IDs
in unknown ranges (likely `1530:`+ based on a captured `sync-badge · external (Error)` ref
at `1530:8733`).

**How to apply:** For sections this size the agent should:
1. Try `get_metadata` on the section first — accept it may fail.
2. Probe sequential IDs from any known anchor — frames usually walk +83-100 IDs apart per phone.
3. If sequential probing breaks (gaps ≥ 50 invalid IDs), document partial enumeration in a
   Provenance table and stop — do not fabricate IDs.
4. Note in cache that the full section overview screenshot is the visual fallback while
   per-phone IDs are pending shell-aided enumeration.

The next agent with shell access should: read the saved tool-results file via jq with
`. | fromjson | .[1].text` (or similar) and walk all `frame id="…"` matches.
