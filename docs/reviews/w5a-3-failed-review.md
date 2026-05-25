# W5a-3 — Code Review (Phase 6)

> Branch `feature/w5a-failed-transfers`, commits `ab74515` (feat) + `42f0493` (review fixes). Reviewer: code-reviewer agent. **Verdict: PASS.**

## Findings (4-bucket classifier)

No criticals. Two warnings raised on the first pass, both fixed in `42f0493` and re-verified clean:

- **WARN-1 — Failed ordering by failure time.** `SyncFailedRow` lacked a failure timestamp; rows were ordered by first-progress-seen, not failure time. **Fixed:** added `SyncFailedRow.failedAtMillis`, stamped from `Entry.terminalAtMillis` on the `Failed` terminal, sorted ascending in `SyncActivityState.fromRows`. A retry→second-failure restamps and re-sorts to the end. Re-verified PASS.
- **WARN-2 — retry-enqueue failure silently lost the row.** `retryFailed()` optimistically dropped the row regardless of enqueue success, and swallowed the exception. **Fixed:** the row is dropped only after `enqueueUpload` succeeds; on failure the row is kept and a single `SyncEvent.ShowError(UiText)` is emitted (one snackbar for Retry all). New `SyncEvent.ShowError` variant; `SyncScreen` snackbar host + `HomeNavGraph` `ObserveAsEvents` handler wired per the FileBrowser/R5.2a pattern. `CancellationException` rethrown via `ensureActive()`. Re-verified PASS.

## Blessed
- `FoldioGhostButton` gained an optional `contentColor: Color = colorScheme.onSurface` (defaulted, backward-compatible, stateless) so "Clear all" renders red; spinner/disabled tints derive from it. PASS.

## Checks confirmed
onStart flow-operator + `hasLoadedInitialData` guard intact; aggregator CAS `update{}` discipline preserved; retry/clear only remove `Failed`-status rows (never evict active); Clear is UI-only (no DAO/server — DUR-001); no crypto/`MasterKeyVault` in the VM (SEC-W5a-3-003); `MutableStateFlow.update{}` pure; strings via stringResource (bare apostrophes).
