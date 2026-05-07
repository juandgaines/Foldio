# Home Trees

**Status (2026-05-07):** BLOCKED — see `../home-blocked.md`.

The Figma Home section root (`755:3`) returns >74k chars on `mcp__figma__get_metadata`, exceeding the 25K-token Read cap. The designer agent could not enumerate sub-screen node IDs to capture trees per-screen.

**Same blocker as `../home-screenshots/`** — both directories are empty for the same reason. Once a shell-aided enumeration pass cracks `755:3` (jq the saved JSON dump locally and pull child IDs out), trees and screenshots can both be captured in the same dispatch.

**To unblock:**
1. `mcp__figma__get_metadata("755:3")` saves an oversized JSON to a temp file.
2. `jq '.. | objects | select(.type=="FRAME") | {id, name}'` on that temp file enumerates Home's sub-screens.
3. For each enumerated screen ID, fetch screenshot + metadata individually (small, no token issue).
4. Land both directories' contents in one commit.

That's a separate dispatch — not blocking DSM-003.
