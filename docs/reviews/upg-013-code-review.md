# Code Review: UPG-013 — Multiselect Move via Picker

**Branch:** `feature/files-upgrade-e-flow-1b-multiselect-move`
**Reviewer:** code-reviewer agent
**Date:** 2026-05-15

## Summary

**Verdict: PASS WITH ISSUES** — 1 CRITICAL (double-dispatch bug on the `savedStateHandle` round-trip), 2 MAJOR (missing goldens + `isConfirming` never reset after confirm), 3 MINOR. The core picker-event-then-redispatch architecture is sound; the FileBrowserVM owns the move RPC and there is no double-fire of `batchMove` under normal conditions. However, the two `LaunchedEffect(savedStateHandle)` blocks sharing the same key introduce a coroutine race that can fire the wrong handler on a recomposition, and the `isConfirming = true` flag is never cleared, leaving the "Move here" button permanently disabled if the picker stays on screen after navigation. Both require a fix before merge.

---

## Issues Found

### Critical (Must Fix)

**[CRIT-001]** `HomeNavGraph.kt:128-151` — Two `LaunchedEffect(savedStateHandle)` blocks share the **same key**. Compose cancels and relaunches a `LaunchedEffect` whenever its key changes. Because both blocks are keyed on the same `savedStateHandle` object reference (which does not change between recompositions), Compose treats them as the **same effect slot**. In practice, only the second block (`batchMoveTargetParentId`) will run; the first block (`moveDidSucceed`) will be silently dropped or, depending on the Compose version, both may execute but in an undefined order. The race can produce: (a) single-item MovePicker success never triggering `Refresh`, (b) batch-move confirm never dispatching `ConfirmBatchMove`, or (c) both effects competing on the same `savedStateHandle` reference in the same coroutine slot.

Fix: give each block a distinct key:
```kotlin
LaunchedEffect(savedStateHandle, "moveDidSucceed") { ... }
LaunchedEffect(savedStateHandle, "batchMoveTargetParentId") { ... }
```
Or, preferred, consolidate both reads into one `LaunchedEffect(savedStateHandle)` block that checks both keys in sequence.

**This is also a regression against the existing single-item MovePicker path (R-013-001)** — the first block that handled `moveDidSucceed` is now shadowed by the second.

---

### Major (Should Fix)

**[MAJOR-001]** `BatchMovePickerViewModel.kt:149-157` — `isConfirming` is set to `true` in `confirmMove()` but is **never reset to `false`**. Once the user taps "Move here", the channel send fires, navigation pops the picker, and the VM is destroyed — so the flag never needs clearing in the happy path. However, if the back-stack pop is delayed or fails (e.g. the NavHost is mid-recomposition), the button stays disabled and a second tap is silently swallowed. More importantly, the `BatchMovePickerEvent.MoveConfirmed` route does not include error handling: if `eventChannel.send` blocks (channel is full or suspended), `isConfirming` stays `true` forever with no recovery path. The existing `MovePickerViewModel` has the same pattern but calls `fileRepository.batchMove` directly and clears `isConfirming` in both `onSuccess` and `onFailure`; the batch picker has no equivalent.

Fix: since the picker does not own the move RPC, the simplest safe fix is to reset `isConfirming = false` immediately after the channel send, guarding against both the delay case and any future error surfacing:
```kotlin
_state.update { it.copy(isConfirming = true, error = null) }
viewModelScope.launch {
    eventChannel.send(BatchMovePickerEvent.MoveConfirmed(targetParentId = targetId))
    _state.update { it.copy(isConfirming = false) }
}
```

**[MAJOR-002]** `BatchMovePickerScreenTest.kt`, `FileBrowserTopBarTest.kt` — **No golden/screenshot test files were shipped**. The spec requires three goldens (UPG-013-025, UPG-013-026, UPG-013-027): `FileBrowserTopBar` in selection mode with Move+Delete, `BatchMovePickerScreen` with 3 items selected (plural title), and `BatchMovePickerScreen` with 1 item (singular title). The commit message says "goldens (2 new)" but no PNG assets or `@PreviewTest` annotated functions exist in `commonTest/` or anywhere in the tree. The DS component preview discipline (`DS Component Previews Mandatory` memory) requires goldens in the same PR. A PR without goldens cannot enter the Phase 6 audit gate.

---

### Minor (Consider)

**[MINOR-001]** `BatchMovePickerScreen.kt:82` — Hardcoded `contentDescription = "Go back"` in the navigation icon `IconButton`. Spec AC UPG-013-021 requires all user-visible strings via `stringResource`. Accessibility strings for `contentDescription` count. Add a string resource key (e.g., `navigate_back_content_description`) under the `<!-- General / navigation -->` section of `strings.xml`.

**[MINOR-002]** `BatchMovePickerScreen.kt:194, 196` — `contentDescription = if (node.isExpanded) "Collapse" else "Expand"` — same issue as MINOR-001: hardcoded English strings in `contentDescription`. Add `move_picker_collapse_folder` / `move_picker_expand_folder` string keys.

**[MINOR-003]** `BatchMovePickerViewModel.kt:77` — `loadRootFolders` fetches with `limit = 100`. This matches the existing `MovePickerViewModel` pattern (parity, not a regression). However, if the user has >100 root-level folders, the tree will silently truncate. This is a pre-existing limitation of `MovePickerViewModel` and does not need to be solved in this PR, but should be tracked as a known GAP.

---

## Checklist Results

### A. Architecture compliance

- [x] Layer purity: all new files under `filemanagement/presentation/picker/`. No domain or data imports.
- [x] Public API stability (Rule 11): `FileBrowserTopBar` gained additive `onBatchMove: () -> Unit = {}` with a no-op default. Existing callers compile unchanged.
- [x] DEV-E1-001 deviation file updated: Status set to `RESOLVED (Move column)` with correct resolution notes. AC table rows updated per spec.
- [x] `MovePickerRoute`, `MovePickerViewModel`, `MovePickerState`, `MovePickerAction`, `MovePickerEvent` — untouched.

### B. Picker-event-then-redispatch: single source of truth for `batchMove`

- [x] `BatchMovePickerViewModel` does **not** call `fileRepository.batchMove`. It emits `BatchMovePickerEvent.MoveConfirmed(targetParentId)` only.
- [x] NavGraph receives `MoveConfirmed`, writes `batchMoveTargetParentId` to `savedStateHandle`, pops back.
- [FAIL] **[CRIT-001]** The `LaunchedEffect(savedStateHandle)` block intended to consume `batchMoveTargetParentId` is keyed identically to the pre-existing `moveDidSucceed` block — double-keying in Compose means only the second effect slot executes. Under Compose's rule that two `LaunchedEffect` calls with the same key in the same composable share the same coroutine slot (the second wins), the `moveDidSucceed` handler is dropped. This **does not cause double-fire of `batchMove`** — it causes a different failure: single-item move success no longer triggers `Refresh`. The `ConfirmBatchMove` dispatch itself fires correctly because it's in the surviving (second) block, but `moveDidSucceed = true` from `MovePickerRoute` is silently consumed/ignored without dispatching `Refresh`.
- [x] `FileBrowserViewModel.batchMove` at line 1076 is unchanged. `ConfirmBatchMove` routes to it correctly.
- [x] No double-dispatch of `batchMove`: the picker writes a savedStateHandle key, pops, and the FileBrowserVM reads it once (then removes it). No second trigger path exists.

### C. Pattern correctness

- [x] `FileBrowserAction.ShowBatchMovePicker` — `data object`, correct.
- [x] `FileBrowserEvent.NavigateToBatchMovePicker(itemIds: List<String>)` — `data class`, correct.
- [x] `BatchMovePickerAction` — sealed interface with `data class`/`data object` variants, correct.
- [x] `BatchMovePickerEvent` — sealed interface, correct.
- [x] `BatchMovePickerState` — `data class`, correct.
- [x] `BatchMovePickerViewModel` — uses `StateFlow<BatchMovePickerState>` + `Channel` + `receiveAsFlow()`, correct MVVM pattern.
- [x] `Channel` is `Channel<BatchMovePickerEvent>` (no buffer size specified = `Channel.RENDEZVOUS`), consistent with existing picker VMs.
- [x] `viewModelScope.launch` used for all coroutines. No `GlobalScope`, no `runBlocking`.
- [x] `BatchMovePickerScreen` stateless — receives `state` + `onAction`, no internal `remember { mutableStateOf(...) }`.
- [x] Icons: `Icons.AutoMirrored.Filled.DriveFileMove` used at `FileBrowserScreen.kt:1101`. Correct.
- [x] Enabled gate: `!isOffline && selectedCount > 0` at `FileBrowserScreen.kt:1098`. Matches spec.
- [FAIL] **[MINOR-001/002]** Hardcoded `contentDescription` strings (see above).

### D. Selection preservation

- [x] `ShowBatchMovePicker` handler (`FileBrowserViewModel.kt:308-324`) does NOT clear `isSelectionMode` or `selectedIds`. Selection state is snapshot-copied to the event, preserved in VM.
- [x] Cancel path (`BatchMovePickerEvent.NavigateBack`): NavGraph calls `navController.popBackStack()` only, no savedStateHandle write. FileBrowserVM state untouched. R-013-003 preserved.
- [x] Confirm path: `ConfirmBatchMove` routes to `batchMove()`, which clears `isSelectionMode = false, selectedIds = emptySet()` on success (`FileBrowserViewModel.kt:1087-1091`).

### E. Regression risk verification

- [PARTIAL] **R-013-001** — `MovePickerViewModel` and `MovePickerScreen` are untouched on this branch. However, **[CRIT-001]** means the `moveDidSucceed` `LaunchedEffect` block is now shadowed by the second block, breaking the single-item picker's `Refresh` signal path. The single-item picker move will succeed at the DB/network level but the FileBrowser will not dispatch `Refresh` afterward.
- [x] **R-013-002** — `onDragDropped` / `ConfirmPendingMove` / `batchMove` paths are unchanged. `BatchMovePickerViewModel` is a separate call path.
- [x] **R-013-003** — Cancel-preserves-selection is correct (NavGraph pops with no dispatch, VM state unchanged).
- [x] **R-013-004** — `BatchMovePickerRoute` is a full-screen route registered in `HomeNavGraph`. Tablet two-pane is handled by `FileBrowserAdaptiveContainer` upstream; the route itself replaces the whole screen regardless of layout.
- [x] **R-013-005** — `onBatchMove: () -> Unit = {}` default ensures all existing callers compile.
- [x] **R-013-006** — `ConfirmBatchMove` handler unchanged at `FileBrowserViewModel.kt:307`.

### F. Test discipline (Rule 11)

- [x] No modifications to existing test files in `commonTest/`.
- [FAIL] **[MAJOR-002]** No new `@PreviewTest` / golden files shipped. Three goldens required per spec (UPG-013-025, UPG-013-026, UPG-013-027). Commit message references "2 new" goldens but no such files exist in the tree.

---

## Fix-Loop Required: YES

### Required fixes before merge

1. **[CRIT-001]** Resolve the duplicate `LaunchedEffect(savedStateHandle)` key in `HomeNavGraph.kt:128` and `HomeNavGraph.kt:143`. Use distinct keys or consolidate into one block. This also repairs the R-013-001 regression for single-item picker Refresh.

2. **[MAJOR-001]** Reset `isConfirming = false` in `BatchMovePickerViewModel.confirmMove()` after `eventChannel.send(...)` completes, to prevent the button from being permanently disabled on delayed or failed navigation.

3. **[MAJOR-002]** Ship the three missing goldens (UPG-013-025: `FileBrowserTopBar` selection mode with Move+Delete; UPG-013-026: `BatchMovePickerScreen` plural title; UPG-013-027: `BatchMovePickerScreen` singular title) with `@PreviewTest` annotations in a dedicated test file.

### Optional (can be deferred)

4. **[MINOR-001/002]** Move hardcoded `contentDescription` strings in `BatchMovePickerScreen.kt` to `strings.xml`.
