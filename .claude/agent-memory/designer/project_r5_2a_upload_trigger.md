---
name: r5-2a-upload-trigger-design
description: R5.2a upload-FAB + result-snackbar design cache verdict — reuse existing FoldioFab + FoldioSnackbar, no new DS atoms
metadata:
  type: project
---

R5.2a Phase 2 DESIGN (2026-05-19) — cache at `docs/design-cache/r5-2a-upload-trigger.md`.

**Verdict:** zero new DS atoms required.
- `FoldioFab` (813:229) already in DS + already wired in FileBrowserScreen.kt:274 with `!isSelectionMode` + `!isOffline` guards.
- `FoldioSnackbar` (820:163 + 820:177) covers Success + Error kinds pixel-accurately.
- FAB icon stays `Icons.Default.Add` per Figma `813:228` (NOT `Icons.Default.Upload` from prompt). Override only the contentDescription at the call site to announce "Upload file".

**Why:** Figma DS is source of truth per `feedback_figma_over_kdoc`. The prompt's `Icons.Default.Upload` suggestion contradicts the DS Figma — DS wins.

**How to apply:** R5.2a presentation-dev only needs 4 new string resources + a `UploadResultEvent` channel + an icon override at the FAB call site. No DS-package edits.

**Deferred items** (logged to `docs/design-cache/r5-2a-pending-tasks.md` + CLAUDE.md):
1. In-app progress snackbar variant for R5.2b — Figma only has OS push-notification mock (1556:8770) which is NOT an in-app component. Designer to add `snackbar/Kind=Progress` variant in Figma.
2. Snackbar icon glyph normalisation (`Check`→`CheckCircle`, `ErrorOutline`→`Cancel`) — MINOR drift, single-line fix, not blocking.

Linked: [[ds-components-inventory]], [[files-browsing-cache]]
