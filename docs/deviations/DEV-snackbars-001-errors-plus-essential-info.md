# Deviation — Unified snackbar policy: errors + essential info (drop redundant success)

**Status:** Active (since 2026-06-16)
**Supersedes (partial):** UPG-010-015 (post-delete success snackbar), AC-R5-2a (upload-success snackbar)
**Related:** UPG-010-026 (move-success snackbar — **retained**), Figma `Strip / Toasts` (1520:8746)
**Filed by:** Unified operation-snackbars + upload-storm fix

## Context

Across Files, Home, and Recents the per-row file operations (delete, move, copy,
upload, available-offline) emitted inconsistent snackbars, and multi-file uploads
produced a **snackbar storm**: `observeUploadTerminalEvents()` fired a per-file
terminal snackbar for every file — including batch members already represented by the
global ops pill — and `SnackbarHostState.showSnackbar()` suspends for each snackbar's
full duration, so a burst serialized back-to-back over the FAB and made "add file"
feel unresponsive.

## Decision

Adopt a single snackbar policy on all three surfaces: **show snackbars only for errors
and for information the UI doesn't otherwise convey.** Concretely:

- **Dropped (redundant — result is already visible):**
  - Delete success ("Item deleted" / "N items deleted") — the row disappears on its own.
  - Copy success ("Pasted") — the copied row appears via Room upsert.
  - Upload success ("File uploaded") — the row appears; batches also show the ops pill.
- **Retained:**
  - All errors, with Retry where applicable (delete/move/upload failures, generic op errors, SAF download failed).
  - Essential info not visible on screen: clipboard "ready to paste", async "Copying…", single-file "Uploading…", "Downloading … for offline".
  - **Move success "Moved to X"** (UPG-010-026) — the destination folder isn't on screen, so it carries information the list doesn't. This is the one kept "success".

Additionally, batch (multi-file) uploads emit **no per-file snackbars** — batch progress
and failures are owned by the global ops pill (`GlobalBatchUploadSheetHost`) + per-Worker
notifications. Single-file uploads keep one in-flight + error snackbar. Snackbar dispatch
is now **latest-wins** (a new snackbar cancels the in-flight one) so a burst can never
serialize and block the UI.

## Rationale

1. **Self-evident success.** A success snackbar duplicates the visible state change (row
   appears/disappears). The redundancy isn't free — stacked success snackbars were the
   primary cause of the FAB-blocking storm.
2. **Errors and async-accepts are different.** Errors are actionable (Retry) and async
   acknowledgements ("Copying…", "Uploading…", "Moved to X") describe something the list
   can't show yet — those stay.
3. **One source of truth for batches.** The ops pill already aggregates batch progress;
   per-file snackbars on top of it were noise.

## Acceptance criteria — what carries over and what drops

### Carries over
- UPG-010-026 move-success snackbar (now on Files single-item move + Home + Recents too).
- UPG-010-016/029/031 error snackbars + Retry (delete/move), and the batch delete/move
  in-flight snackbars (UPG-010 optimistic UX), now rendered with correct
  `FoldioSnackbarKind` (SUCCESS/MOVE/ERROR/INFO) per Figma instead of the INFO fallback.
- AC-R5-2a upload-started + upload-failed snackbars (single-file).

### Drops
- UPG-010-015 post-delete **success** snackbar (delete now silent — row disappears).
- AC-R5-2a upload-**success** snackbar.
- Issue #149 file-copy **success** snackbar ("Pasted").

## Revisit if
A future design adds an explicit "confirmation needed" requirement for a destructive op,
or analytics show users miss that a delete/upload succeeded. Re-introduction should still
respect the latest-wins / no-batch-per-file-snackbar constraints to avoid regressing the
storm.
