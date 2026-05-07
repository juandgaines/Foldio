---
name: 2026-05-07 design-cache regeneration
description: Multi-batch dispatch to regenerate feature-screen design caches against the revised Figma file; status of all batches
type: project
---

Figma file `p3GmbWG5ZFgHFM4BzXHzCw` was revised on 2026-05-07. The
`ds-components-inventory.md` + `ds-components-summary.md` + 47 component PNGs
in `docs/design-cache/ds-components-screenshots/` were regenerated first
(separate dispatch). Feature-screen caches are being regenerated in parallel
batches.

**Why:** the Figma revision invalidated every prior `docs/design-cache/*.md`
that referenced screen-level node IDs.

**How to apply:**
- Treat any pre-2026-05-07 feature-screen cache file as stale until re-derived.
- Batch 1 (auth + home): auth complete, home BLOCKED — see
  `docs/design-cache/home-blocked.md` and `home.md`.
- Batch with **Files browsing + Home (re-attempt)**: 7 of 11 files-browsing
  screens captured (screens 1, 2, 3, 4, 5, 7, 8). Tree JSONs saved to
  `docs/design-cache/files-browsing-trees/*.json`. Screenshot URLs captured;
  download script at `docs/design-cache/files-browsing-screenshots/_DOWNLOAD.sh`
  (PNG materialization needs Bash). Screens 6 (Move Picker) and 9–11
  (adaptive) **still unresolved** — `get_metadata(1139:1595)` exceeds the
  read budget; ripgrep confirms the four screens exist inside the dump but
  cannot print the IDs. Same blocker for Home: the dump for `755:3` cannot
  be sliced without Bash/jq.
- The Designer agent's tool surface in this session was Read/Write/Edit/
  Grep/Glob + Figma MCP — no Bash. Single-line JSON dumps over 25K tokens
  are effectively unreadable through that tool surface.

**Spec gap (still open from auth regen):** password-reset (forgot passphrase)
flow has no Figma frame in the 2026-05-07 revision. Spec criterion 1.3
unmet by design. Designer task; not dev drift.
