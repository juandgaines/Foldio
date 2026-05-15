# Code Review: UPG-014 — MovePicker + BatchMovePicker as Dialog

**Branch:** `feature/files-upgrade-move-picker-as-dialog`
**Verdict:** PASS WITH ISSUES — fix-loop required for 1 CRITICAL
**Counts:** 1 CRITICAL · 1 WARNING · 4 NOTES

## Critical

**ARCH-001** — `FileBrowserViewModel.kt:1115` + `:715` — Root-move failure silently suppresses Retry snackbar.

`batchMoveRetryTarget: String?` uses `null` to mean "no pending retry" and `""` to mean "root". `BatchMovePickerEvent.MoveConfirmed.targetParentId` is null when the user picks root. That null flowed via `ConfirmBatchMove(null)` → `batchMove(null)` → on failure: `batchMoveRetryTarget = null`. Retry-snackbar gate (`batchMoveRetryTarget != null`) never fires for root-move failures.

Pre-existing sentinel collision; previously unreachable (UPG-013 full-screen route passed non-null id from savedStateHandle). UPG-014 is the first path that makes a root move possible via the picker.

**Fix:** Coerce `targetParentId ?: ""` in both failure handlers (`batchMove` line 1115 and `retryBatchMove` line 715).

## Warning

**WARN-001** — `MovePickerDialogHost.kt:56-62` — `MovePickerEvent.ShowError` is silently dropped.

The `when` branch's comment claims `state.error` "already drives any user-visible recovery cue" but no UI code surfaces `state.error`. CIRCULAR_MOVE and VERSION_CONFLICT errors swallow with no visual indication of failure.

**Tracked as documented follow-up.** Operation itself is reliable; only inline feedback is missing.

## Notes

- **NOTE-001:** Dialog hosts placed in NavGraph composable scope rather than nested in `FileBrowserScreen`. Deliberate; not an issue.
- **NOTE-002:** `BatchMovePickerDialogHost.kt:43` key is `itemIds.joinToString(",")`. Stable + correct.
- **NOTE-003:** `MovePickerViewModel.kt:54-59` has belt-and-suspenders `started: Boolean` guard. Acceptable.
- **NOTE-004:** `FileBrowserViewModel.kt:1005-1008` stale comment referencing the removed `moveDidSucceed` savedStateHandle signal. Should clean up.

## Checklist

Layer purity ✓ · DI wiring ✓ · MVVM structure ✓ · Result/UiText ✓ · No nested Scaffolds ✓ · Rule 1 ✓ · Rule 9 ✓ · Rule 11 ✓ · key() + koinViewModel disposal ✓ · primaryEnabledOverride default null preserves callers ✓ · **Root-move retry sentinel — FAIL (ARCH-001)**
