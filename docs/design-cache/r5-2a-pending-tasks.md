# R5.2a — Pending Designer Tasks

**Filed:** 2026-05-19 during R5.2a Phase 2 DESIGN
**Owner:** designer agent (next iteration) / `juandavidgaines@gmail.com` for Figma edit access

These tasks are **not blocking R5.2a merge**. They are gating items for **R5.2b** (background upload progress UI) and DS polish.

---

## Task 1 — In-app progress snackbar variant

**Status:** BLOCKED — DS lacks an in-app progress snackbar.

**What's needed:** A new snackbar variant (or a sibling DS atom alongside `FoldioSnackbar`) that combines a leading icon + body text + `FoldioProgressBar` + optional `Cancel` action. Used in-app while a file is uploading so the user sees real-time progress without leaving the app.

**What exists today (not a substitute):**
- `push-notification / Kind=Progress` (`1556:8770`) — this is a mock of the **OS push notification** that appears in the system tray, NOT an in-app component. It composes `Foldio` brand header + cloud-upload icon + "Uploading files / 3 files · 67% complete" + `FoldioProgressBar` + `Cancel` button. The composition pattern is reusable for the in-app version but the chrome (brand header, "Now" timestamp, rounded background `#1A1A1F`) must be stripped.
- `FoldioSnackbar` — terminal-state only (success / error / info), no progress slot.
- `FoldioProgressBar` — atom exists at `1546:8770`. Composes as `200dp × 6dp`, primary fill on `#2A2A32` track.

**Proposed design (for designer to validate in Figma):**

1. New Figma variant `820:192` (`snackbar`) → add `Kind=Progress` alongside the 6 existing kinds.
2. Layout (per push-notification reference):
   - 360 dp wide, height grows from 48 dp to ~80 dp to accommodate progress bar
   - Container: `#222228` surfaceVariant, 12 dp radius, 4 dp shadow (matches existing snackbar)
   - Row 1: leading `cloud_upload` icon (primary tint) + body text "Uploading <name> · 67%"
   - Row 2: `FoldioProgressBar` spanning the width minus 16 dp horizontal padding
   - Trailing action: `Cancel` button (Ghost XS variant) right-aligned
3. State during upload: dwell indefinite (don't auto-dismiss). On completion: replace with `Kind=Success` snackbar. On failure: replace with `Kind=Error` snackbar + Retry.

**Why deferred to R5.2b:** R5.2a is foreground happy-path only — the user stays on the screen during upload. A terminal success/error snackbar is sufficient. R5.2b adds background uploads via WorkManager / BGTaskScheduler where users need persistent progress visibility.

**Linked spec:** `docs/spec-sections/003-upload-download-spec.md` — see "Foreground vs background upload UX" section.

---

## Task 2 — Snackbar icon glyph normalisation

**Status:** MINOR DS drift — non-blocking.

**What's needed:** `FoldioSnackbar` kind→icon mapping uses Material **Icons** (`Check`, `ErrorOutline`), but Figma uses Material **Symbols** (`check_circle`, `cancel`). The semantic is identical (green check, red X-style) but the glyphs differ visually.

| Kind | Code (today) | Figma (target) |
|---|---|---|
| SUCCESS | `Icons.Default.Check` | Material Symbols `check_circle` (filled) |
| RECONNECT | `Icons.Default.Refresh` | Material Symbols `refresh` ✓ match |
| ERROR | `Icons.Default.ErrorOutline` | Material Symbols `cancel` (filled X) |
| INFO | `Icons.Default.Info` | Material Symbols `info` ✓ match |
| MOVE | `Icons.Default.DriveFileMove` | Material Symbols `drive_file_move` ✓ match |
| BULK_PARTIAL | `Icons.Default.Warning` | Material Symbols `warning` ✓ match |

**Resolution options:**
- (a) Swap to `Icons.Filled.CheckCircle` + `Icons.Filled.Cancel` from Material Icons (no Symbols dependency needed).
- (b) Add the Material Symbols font as a Compose resource (heavier — only worth it if other components need it).

**Recommendation:** Option (a). Single-line change in `FoldioSnackbar.kt:109,111`. Phase 6 audit on R5.2a will flag this as MINOR but should not block merge.
