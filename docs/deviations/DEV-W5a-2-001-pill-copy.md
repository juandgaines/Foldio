# DEV-W5a-2-001 — Ongoing-operations pill copy differs from Figma

| Field | Value |
|---|---|
| Feature | W5a-2 (Sync active transfers feed) |
| Severity | Cosmetic / non-blocking |
| Status | Accepted (designer Phase 6) — follow-up tracked |
| Affected ACs | AC-W5a-2-018 (pill summary copy) |

## Deviation
`FoldioOperationsPill` (DS component, Figma `ongoing-operations-pill` 1357:8177) renders its ACTIVE state as **"N in progress"**. The Figma Sync design (Row 1.3, node `1444:8111`) shows the pill reading **"Syncing N of M items"**.

## Why current behavior is acceptable
W5a-2 consumes `FoldioOperationsPill` **as-is** rather than forking its label inside `SyncScreen`. The component is flagged `drift = yes` in the design-cache inventory, so the copy mismatch is a DS-component-level issue, not a screen-level one. The pill correctly receives `activeCount` / `doneCount` / `totalCount` / `failedCount`; only the in-progress label string differs. The designer (Phase 6 audit, `docs/design-cache/w5a-2-transfers-audit.md`) explicitly resolved this as acceptable DS-as-is consumption.

## Proper fix (separate DS PR — presentation-dev)
Update the DS string `ds_operations_pill_in_progress` to `"Syncing %1$d of %2$d items"` in `FoldioOperationsPill`, fixing it for **all** consumers (Sync tab, plus the future W5a-5 global pill and any Home usage) in one place. Do NOT special-case the copy in `SyncScreen`.
