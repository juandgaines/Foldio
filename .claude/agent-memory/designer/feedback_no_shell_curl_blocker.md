---
name: No shell, no curl — PNGs cannot be saved to disk by designer agent
description: Figma MCP returns short-lived URLs only; without Bash/curl the designer cannot land actual PNG bytes on disk. Document URLs in Provenance and require shell follow-up.
type: feedback
---

The designer agent has Read/Write/Edit/Grep/Glob and `mcp__figma__*` — no Bash.
`mcp__figma__get_screenshot` returns a short-lived URL like
`https://www.figma.com/api/mcp/asset/<uuid>`; bytes can only be fetched via curl/wget.

**Why:** 2026-05-07 sync + edge-cases capture pass requested PNGs on disk. Could capture URLs
and save tree-JSON XML via Write, but PNGs themselves required a follow-up shell run. The
agent documented every URL in a Provenance table with explicit `curl -o` commands so a
subsequent shell session can land the bytes.

**How to apply:** When asked to "save PNGs to disk" the designer agent must:
1. Call `mcp__figma__get_screenshot` for every node ID, capture the URL.
2. Save tree JSONs via `mcp__figma__get_metadata` + Write (raw XML to `<feature>-trees/<filename>.json`).
3. Write a Provenance table in the cache markdown listing filename → node ID → URL → tree JSON.
4. Document the limitation: PNGs require a shell follow-up. Do not pretend the PNGs are on disk.
5. Note the URLs are short-lived and must be re-fetched if the follow-up is delayed.

Related: `feedback_figma_readonly.md` (Figma is read-only). This is a stricter sibling: even
read-only deliverables that need disk artifacts (PNGs) need shell.
