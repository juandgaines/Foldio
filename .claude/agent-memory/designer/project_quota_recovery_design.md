---
name: quota-recovery-design
description: 2026-06-14 #299 quota-exceeded upload recovery design-cache — 3 new DS atoms + 1 progress-bar enum branch, 0 new color tokens, confirm dialogs + snackbars reuse existing DS
metadata:
  type: project
---

Quota-exceeded upload recovery (#299) design-cache authored from Figma `2652:14715`
(recovery flow) + `2652:14768` (error snackbar). Cache: `docs/design-cache/quota-recovery.md`.

**DS decisions:**
- **3 NEW atoms:** `FoldioStorageFullDialog` (cloud-off amber plate + amber quota bar + primary/ghost CTAs), `FoldioActiveUploadsSheet` (wraps ModalBottomSheet — `FoldioBottomSheet` is actions-list-only, can't host rich rows), `FoldioActiveUploadSessionRow` (44dp device tile + name/subtitle/progress stack + trailing ✕; shares `FoldioVersionRow` device-glyph pattern).
- **REUSE:** both confirm dialogs → `FoldioDialog(kind=DESTRUCTIVE, layout=HORIZONTAL, cancelButtonVariant=GHOST)`; both snackbars → `FoldioSnackbar(Visuals)` SUCCESS/ERROR.
- **1 enum branch needed:** `ProgressBarKind.WARNING` (amber, fill = `extended.warning`) for the quota bar. Token already exists — only the `when` branch is missing. Do NOT invent a color.
- **0 new color tokens** — every Figma hex maps to existing `colorScheme.*`/`extended.*`.

**Flagged Figma artefacts (don't replicate literally):**
- Error snackbar draws red `check_circle` (copy-paste artefact) → implement standard ERROR `ErrorOutline`/`colorScheme.error`.
- Mono captions (JetBrains Mono) → render Inter `labelSmall` (theme is Inter-only).
- Confirm-dialog `delete_forever` vs DS `DeleteOutline`, success `check_circle` vs DS `Check` → accepted glyph drift (ties into existing [[r5-2a-pending-tasks]] snackbar-glyph backlog).

CLAUDE.md Figma table updated with both nodes. Goldens block left null — presentation-dev records in Phase 3, filled for Phase-6 three-way audit.
