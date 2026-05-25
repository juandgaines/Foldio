# DEV-W5a-2-002 — Transfer row is a bespoke composable, not FileItemRow

| Field | Value |
|---|---|
| Feature | W5a-2 (Sync active transfers feed) |
| Severity | Architecture note / non-blocking |
| Status | Accepted (code-reviewer Phase 6) |
| Affected ACs | AC-W5a-2-005 (per-row layout) |

## Deviation
The "Transferring" section rows are rendered by a purpose-made composable in `SyncScreen.kt` rather than the shared `FileItemRow` (DS `file-list-item · v2`, 1375:8169).

## Why
`FileItemRow` has no progress-bar slot and its API forces `onOverflowClick` / `onLongPress` / selection / drag callbacks that are explicitly out of scope for W5a-2 (read-only transfer rows; cancel/overflow are OOS-005, deferred). Bending `FileItemRow` to fit would mean passing no-op callbacks and layering a progress bar it doesn't model — more coupling than a small dedicated row. The code-reviewer (Phase 6, `docs/reviews/w5a-2-transfers-feed-review.md`) assessed the bespoke row as acceptable, not a DS-reuse violation.

## Proper fix (only if it recurs)
If W5a-3 (failed rows) and later surfaces also need a progress+metadata row, promote the bespoke row to a reusable DS component (e.g. `FoldioTransferRow`) with a progress slot, rather than duplicating it per screen. Not warranted for a single consumer.

## Related
- TAB-001 (tablet two-column layout, Figma Row 4.1/4.2) is **not** a W5a-2 deviation — it's deferred adaptive work tracked for W5a-4 (adaptive polish) / W6 (device compatibility). Acceptance marked it PARTIAL accordingly.
