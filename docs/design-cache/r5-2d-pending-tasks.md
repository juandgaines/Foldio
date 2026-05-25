# R5.2d — Pending Designer Tasks

**Filed:** 2026-05-21 during R5.2d Phase 2 DESIGN
**Owner:** designer agent (next iteration) / `juandavidgaines@gmail.com` for Figma edit access

These tasks are **not blocking R5.2d merge**. They are quality gates for the Figma source-of-truth and Phase 6 three-way audit confidence.

---

## Task 1 — Draw `batch-upload-sheet` component in Figma

**Status:** BLOCKED — Figma does not currently ship a multi-row upload progress sheet design.

**What exists today (and why it doesn't substitute):**
- `1167:4275` `Phone · 32 · Flow · Upload starting` shows upload activity via per-row sync badges inside `file-list-item · v2`. This is browse-context activity, NOT a foreground modal monitoring surface.
- `1180:5665` `Phone · 48 · Download · In flight (queued + in-progress)` shows the queued-vs-progress visual language on rows (`DownloadQueued` and `Downloading` sync badges) — reusable language but row-level, not sheet-level.
- `1357:8177` `ongoing-operations-pill` is the aggregate "N in progress" pill (320×44) that lives on screen and drills into the operations queue. Not a sheet either.
- `820:192` `snackbar` (6 kinds, terminal-state only) — used for R5.2a single-file terminal events; no progress-bearing variant.
- `1556:8770` `push-notification · Kind=Progress` is the OS push notification mock — NOT an in-app component.

**Proposed design (for designer to validate in Figma):**

1. New Figma component `batch-upload-sheet` under DS section `813:158`, sibling to `sort-filter-sheet` and `item-actions-sheet`.
2. 4 state variants:
   - `State=AllQueued` — header "Uploading / 0 of 3 uploaded · 0 in progress" + 3 rows each with clock icon + "Waiting…" status, no progress bar.
   - `State=MidProgress` — header "Uploading / 1 of 3 uploaded · 1 in progress" + row 0 Done (green check + "Uploaded"), row 1 Uploading (primary progress bar 50% + "50% · 1.4 MB / 2.8 MB"), row 2 Queued.
   - `State=MixedFailure` — header "Uploading / 1 of 3 uploaded · 1 in progress" + row 0 Done, row 1 Failed (critical-kind red progress bar at last-known fraction + "Failed — Storage quota exceeded" + Retry button), row 2 Uploading.
   - `State=AllDone` — header "Uploaded / 3 of 3 uploaded · 0 in progress" + 3 rows Done. Cancel All button **absent**; only Dismiss remains.
3. Layout per `docs/design-cache/r5-2d-batch-upload.md` §2 (container = ModalBottomSheet with `surfaceVariant` `#222228` background + 16 dp top-rounded corners; rows = 72 dp min-height + 40 dp FileTypeIcon + name + status sub-line + trailing Cancel/Retry; full-width progress bar between name and status line).
4. Use existing tokens: `surfaceVariant`, `onSurface`, `onSurfaceVariant`, `primary`, `error`, `extended.success`. No new tokens.

**Why deferred:** The atom composition is unambiguous from existing DS primitives (`FoldioProgressBar`, `FileTypeIcon`, `FoldioGhostButton`, `FoldioDivider`, `ModalBottomSheet`). Implementation can proceed and ship goldens. Phase 6 audit for R5.2d runs golden-only for the sheet (no Figma↔golden leg) and is marked **REDUCED CONFIDENCE** until Figma lands the component.

**Resolution path:** Add the Figma component, re-run Phase 6 against R5.2d HEAD to produce the three-way diff. If goldens already match the design intent (likely — the composition is mechanical), the audit passes with no code change. If Figma diverges (e.g., chooses different padding or removes the per-row progress bar in favor of a single aggregate bar), file a DS-polish PR.

---

## Task 2 — `FoldioGhostButton` destructive variant — visual confirmation

**Status:** MINOR — pre-existing component, just needs Phase 6 visual confirmation.

**What's needed:** Confirm `FoldioGhostButton(isDestructive = true)` renders with `error` red text. The existing `FoldioButtons.kt` implements this, and the destructive ghost is used in dialogs (e.g. confirmation), but R5.2d is the first **sheet-header-level** consumer. Phase 6 audit should screenshot the sheet's Cancel All button and verify the red tint reads correctly against the `surfaceVariant` `#222228` background.

**Resolution path:** Phase 6 audit visual inspection; no Figma update required unless a contrast issue is found (in which case bump opacity or swap to `extended.errorContainer` text).

---

## Task 3 — Inherited from R5.2a: in-app **progress snackbar** variant

Not directly used by R5.2d (because batch uploads use the sheet, not a snackbar). Still relevant for the single-file path when batch == 1 — currently R5.2a uses terminal-only snackbars. If R5.3 or W5b wants an in-progress snackbar for single-file uploads, the design is still needed.

**Filed in:** `docs/design-cache/r5-2a-pending-tasks.md` Task 1. Not duplicated here. Status unchanged.

---

## Task 4 — Inherited from R5.2a: snackbar icon glyph normalisation

`Icons.Default.Check` → `Icons.Filled.CheckCircle`, `Icons.Default.ErrorOutline` → `Icons.Filled.Cancel`. R5.2d uses the same swap pattern inside `BatchUploadProgressSheet` per row status icons — implementation should use `Icons.Filled.CheckCircle` and `Icons.Filled.Cancel` from day one to avoid the same MINOR drift.

**Filed in:** `docs/design-cache/r5-2a-pending-tasks.md` Task 2. Status unchanged.
