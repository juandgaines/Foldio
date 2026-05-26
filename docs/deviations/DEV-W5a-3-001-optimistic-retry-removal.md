# DEV-W5a-3-001 — Failed row removed optimistically on successful enqueue (not on running-progress)

| Field | Value |
|---|---|
| Feature | W5a-3 (Sync tab Failed transfers) |
| Severity | Behavioral choice / non-blocking |
| Status | Accepted (resolves an [AMBIGUOUS] AC) |
| Affected ACs | AC-W5a-3-019 |

## Deviation
AC-W5a-3-019 (flagged `[AMBIGUOUS]` in the checklist) describes two possible behaviors for a Retry tap: (a) keep the row in the Failed section until `UploadProgressObserver.observeRunning()` emits running progress for that `uploadId`, then move it to Transferring; or (b) remove it from Failed as soon as the retry is dispatched.

The implementation chose **(b)**: `SyncViewModel.retryFailed()` removes the row (`aggregator.retry(uploadId)`) immediately **after** `BackgroundUploadScheduler.enqueueUpload(uploadId)` succeeds. The Worker then repopulates a fresh Transferring row via `observeRunning()` when it actually starts.

## Why
- Simpler and more responsive: the user gets immediate feedback that the retry was accepted, rather than a row that lingers in "Failed" until the Worker happens to start.
- Robust on the failure path (the WARN-2 fix): if `enqueueUpload` throws, the row is **kept** and a `SyncEvent.ShowError` snackbar fires — so a failed-to-enqueue upload never silently vanishes.
- The aggregator KDoc documents the choice; the Worker's `observeRunning()` is the source of truth for the subsequent Transferring row.

## Trade-off accepted
Brief window where a retried upload shows in neither Failed nor Transferring (between enqueue success and the Worker's first running emission). Acceptable — it's sub-second in practice and the connectivity banner / pill still convey overall state.

## Reconciliation
None required. If product later wants the row to persist until running-confirmed, switch `retryFailed` to defer `aggregator.retry()` until the matching `observeRunning()` emission.
