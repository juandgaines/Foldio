# File Versioning — Figma screenshots (NOT YET MATERIALIZED)

The designer agent that landed `../versioning.md` on 2026-05-28 **could not write the PNG
bytes to disk** — the agent has no shell access and cannot run `curl` (see project memory
`feedback_no_shell_curl_blocker`).

The Figma screenshot capture URLs are listed in `../versioning.md` §10 ("Provenance"). A
shell-capable follow-up step must run the documented `curl` commands to materialize:

```
version-row-1819-11221.png
version-actions-sheet-1819-11261.png
version-cell-1535-8723.png
item-actions-sheet-1150-2627-existing.png
```

into this directory. Until that happens, Phase 3 (CODE) agents should follow the Figma
deep-links inline (also in §10) or re-fetch via MCP at the time of work.

> **The URLs in §10 are short-lived (Figma serves them for ~7 days).** If they have expired
> by the time of capture, §10 documents the exact `mcp__figma__get_screenshot` calls to
> regenerate fresh URLs.

The Phase 6 visual audit (`kmp-visual-comparison` skill, Phase 1 CAPTURE) refetches Figma
screenshots into `/tmp/visual-comparison/versioning/` at audit time anyway, so the absence of
PNGs here does not block the audit itself — it only inconveniences Phase 3 devs reading the
design cache locally.
