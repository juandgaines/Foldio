---
name: r5-2d-batch-upload
description: R5.2d design cache locked 2026-05-21 — single-tap FAB always opens multi-file picker; BatchUploadProgressSheet invented atom (no Figma source); flagged REDUCED CONFIDENCE for Phase 6.
metadata:
  type: project
---

R5.2d (multi-file batch upload) Phase 2 DESIGN landed at `docs/design-cache/r5-2d-batch-upload.md` on 2026-05-21.

**FAB UX decision (AC-R5-2d-041 LOCKED):** single-tap FAB → `rememberMultiFilePickerLauncher` always. Rejected long-press chips because (a) `FoldioExpandableFab` chips are labeled "New folder / Upload file" (action-class, not cardinality), (b) long-press is poor a11y and clashes with row long-press = selection mode, (c) batch == 1 degenerates to R5.2a snackbar naturally (AC-R5-2d-045). One-line swap of launcher in `FileBrowserScreen` floatingActionButton slot.

**`BatchUploadProgressSheet` is an INVENTED atom.** Figma does NOT ship a batch-upload sheet — its upload language is inline per-row sync badges (`Uploading`/`UploadQueued` on file-list-item v2 per frame 1167:4275) + optional `FoldioOperationsPill` aggregate. Composed sheet from existing primitives: `ModalBottomSheet` container (matches `FoldioVersionActionsSheet` pattern, NOT `FoldioBottomSheet` which is action-list-shaped) + `FileTypeIcon` 40dp + `FoldioProgressBarFullWidth` (DEFAULT/CRITICAL) + `FoldioGhostButton` per-row Cancel/Retry. Status icons use Material **Filled** variants (CheckCircle/Cancel/Schedule) per the same R5.2a glyph-normalisation pending task.

**Phase 6 audit is REDUCED CONFIDENCE for sheet states.** Sheet has no Figma counterpart → golden-only diff for 4 sheet states (queued / mid-progress / mixed-failure / all-done). FAB state gets full three-way against Figma 1167:4275. Pending task filed at `docs/design-cache/r5-2d-pending-tasks.md` Task 1 to draw the Figma component.

**Single-file path preserved:** batch == 1 (user picks one file in multi-picker) → R5.2a `UploadStarted` snackbar, sheet.isVisible stays false. AC-R5-2d-045.

See also: [[r5-2a-upload-trigger]] for icon/snackbar conventions, [[design-system-cache]] for DS atom inventory, [[dark-only-this-iteration]] for theme scope.
