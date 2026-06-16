---
name: figma-mcp-tools-can-be-unregistered
description: Figma MCP tools may be entirely absent in a session even though .mcp.json declares the server and its instructions load — hard blocker for any live re-fetch
metadata:
  type: feedback
---

The remote Figma MCP server (`https://mcp.figma.com/mcp`, `type: "url"` in `.mcp.json`) can be configured AND inject its static server-instructions into context while its actual callable tools are NOT registered. Every tool call (`mcp__figma__get_screenshot`, `get_metadata`, `get_variable_defs`, `get_design_context`, bare names) returns `Error: No such tool available`.

**Why:** Remote Figma MCP needs an OAuth handshake per session. When it's not completed, the tool list comes back empty but the instructions block still loads — so it LOOKS available but isn't. (Observed 2026-06-15 on a Settings/Storage/Offline/Change-Password redesign dispatch.)

**How to apply:**
- A DESIGN or AUDIT dispatch that requires live Figma fetch is HARD-BLOCKED if the tools don't resolve. Do not fabricate spacing/hex/icon/copy for nodes you can't see — a wrong cache is worse than none.
- Diagnose fast: try one Figma tool; if it returns "No such tool available", it's this. Don't keep retrying prefixes endlessly.
- Remediation to request from team-lead/user: (1) `/mcp` → figma → authenticate (OAuth in browser), then re-dispatch; OR (2) someone with working Figma tools captures screenshots+metadata JSON to `docs/design-cache/screenshots/` and I write markdown from artifacts; OR (3) user exports frame PNGs via Figma desktop plugin (lower dp/hex precision than metadata).
- Related: [[feedback_no_shell_curl_blocker]] — I also can't curl asset URLs to disk; bytes must land via a tool with filesystem access.
