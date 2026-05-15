# UPG-013 — Multiselect Move via Picker
## Phase 1 DELTA Document

**Track:** Upgrade — additive feature on shipped Files feature (UPG-010 base)
**Phase:** E flow-integration
**Date:** 2026-05-15
**Author:** spec-analyzer agent
**Design cache:** `docs/design-cache/files-browsing.md` (58-state matrix, FRESH 2026-05-14)
**Primary spec:** `docs/spec-sections/002-file-folder-management-spec.md`
**Baseline ACs:** `docs/acceptance-criteria/AC-002-file-management.md`
**Upgrade rule:** Rule 11 — existing AC tests must keep passing unchanged. Rule 9 — no new DEV-NNN regression entries.
**GitHub issue:** #91

---

## Architectural Inspection Summary

Before reading further, the following facts were confirmed from source on `main` (2026-05-15):

### How MovePicker is currently invoked

`MovePickerRoute` is a **full screen route** registered in `HomeNavGraph`. It takes a single `val itemId: String`. The NavGraph composable instantiates `MovePickerViewModel` via Koin with `parametersOf(route.itemId)`. The VM calls `fileRepository.getItem(itemId)` to hydrate `itemToMove` (for OCC version pinning) and calls `fileRepository.moveItem(id, targetParentId, baseVersionId)` — a single-item PATCH — on confirm.

This means: **`MovePickerViewModel` is single-item only**. It does not know about `selectedIds`. The `ConfirmBatchMove(targetParentId)` action in `FileBrowserAction` is wired directly through `FileBrowserViewModel.batchMove(targetParentId)` — the FileBrowser VM already owns the selected-ids set and routes to `fileRepository.batchMove(ids, target)`. The picker has no awareness of this path.

### Is `state.showMovePickerFor: Item?` the only driver?

Yes. `FileBrowserState.showMovePickerFor` is set by `ShowMovePicker(item)` action but the screen does NOT use it to render an inline modal — it fires `FileBrowserEvent.NavigateToMovePicker(item.id)` which pushes `MovePickerRoute`. `showMovePickerFor` is state-only housekeeping. There is no modal or dialog variant of the picker.

### Does `MovePickerViewModel` have a `Set<String>` constructor variant?

No. The Koin registration is `viewModel { params -> MovePickerViewModel(itemId = params.get(), fileRepository = get()) }`. There is no batch overload.

### Consequence for this upgrade

The two paths — single-item Move (via context menu → MovePickerVM → `moveItem` PATCH) and batch Move (via `FileBrowserVM.batchMove` → `fileRepository.batchMove`) — must remain **independent**. Merging them into one VM would require significant VM surgery and violates Rule 11.

**The correct approach** (lowest coupling, no existing-test impact) is to add a **new `BatchMovePickerRoute(itemIds: List<String>)`** alongside the existing `MovePickerRoute`. This new route:

1. Accepts `List<String>` of selected IDs via the nav argument.
2. Instantiates a new **`BatchMovePickerViewModel(itemIds, fileRepository)`** that owns the folder tree (reusing the same `loadRootFolders` / `toggleInList` / `loadChildren` pattern) but calls `fileRepository.batchMove(ids, targetFolderId)` on confirm and emits a `BatchMoveSucceeded` event that the NavGraph routes back to `FileBrowserRoute` to trigger a refresh — following the same `savedStateHandle` pattern the single-item picker uses.
3. Renders a **modified `MovePickerScreen`** (or a new `BatchMovePickerScreen`) where the title is "Move N items" (plural) or "Move 1 item" (singular), all from `stringResource`.
4. The `FileBrowserTopBar` gains an `onBatchMove` callback and renders a `DriveFileMove` `IconButton` in the actions slot next to the existing Delete button.
5. On confirm, the Nav graph fires `FileBrowserAction`-compatible refresh via `savedStateHandle` and pops back, preserving the already-wired `ShowMoveSuccessSnackbar` / `ShowMoveErrorSnackbar` event paths.

**Alternative considered and rejected:** Extending `MovePickerRoute(itemId)` with an optional `itemIds: List<String>` param and branching inside the existing VM. Rejected because KotlinX serialization does not support `@Serializable data class` with `List<String>` as a typed route arg without a custom serializer, and more importantly the VM's single-item OCC `moveItem` PATCH path would need a two-branch `when` that blurs the single-responsibility boundary — touching existing VM logic violates Rule 11's spirit.

**GAP-013-001 (LOW):** `BatchMovePickerRoute` needs `List<String>` as a navigation route argument. KotlinX serialization supports `List<String>` in typed routes via the `@Serializable` data class — verified against Compose Navigation 2.8+ typed-route API. However, if the current project targets an older Nav artifact that doesn't support `List<String>` route args, a JSON-encoded string fallback is needed. `presentation-dev` should confirm the Navigation artifact version before implementation. This is a low-severity risk — both solutions are mechanically straightforward; the fallback adds ~10 LOC.

---

## Scope

Wire a Move `IconButton` into `FileBrowserTopBar`'s actions slot in selection mode; on tap, navigate to a new `BatchMovePickerRoute` that reuses the folder-tree UI from `MovePickerScreen` (title varies by count) and on confirm calls `fileRepository.batchMove` via a thin `BatchMovePickerViewModel`; on success signal `FileBrowserViewModel` to refresh and show the existing `ShowMoveSuccessSnackbar`.

**What does NOT change:**
- `MovePickerRoute`, `MovePickerViewModel`, `MovePickerState`, `MovePickerAction`, `MovePickerEvent` — untouched.
- `FileBrowserViewModel.batchMove` — already wired; `ConfirmBatchMove` action already dispatches to it. The new `BatchMovePickerViewModel` calls `fileRepository.batchMove` directly (same repo method), it does not go through the FileBrowserVM action channel.
- All existing tests for single-item Move, drag-to-move, and selection-mode lifecycle.

---

## Section 1 — Additive Acceptance Criteria

### 1.1 Top bar Move button in selection mode

- [ ] **UPG-013-001:** `FileBrowserTopBar` gains an `onBatchMove: () -> Unit` and `onBatchMoveEnabled: Boolean` parameter alongside the existing `onBatchDelete` + `isOffline` parameters. — `FileBrowserScreen.kt:FileBrowserTopBar`

- [ ] **UPG-013-002:** When `isSelectionMode == true`, `FileBrowserTopBar` renders a Move `IconButton` using `Icons.AutoMirrored.Filled.DriveFileMove` in the `actions {}` slot, positioned **before** (to the left of) the existing Delete `IconButton`. — `FileBrowserScreen.kt:FileBrowserTopBar`; `stringResource(Res.string.files_batch_move)` for `contentDescription`.

- [ ] **UPG-013-003:** The Move `IconButton` is `enabled = !isOffline && selectedIds.isNotEmpty()` — exactly the same gate as the Delete button. Offline state: icon renders at `MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)` (disabled tint) rather than full `onSurface`. — `FileBrowserScreen.kt:FileBrowserTopBar`; CLAUDE.md offline cross-cutting requirement.

- [ ] **UPG-013-004:** `FileBrowserScreen` passes `onBatchMove = { onAction(FileBrowserAction.ShowBatchMovePicker) }` and `onBatchMoveEnabled = !state.isOffline && state.selectedIds.isNotEmpty()` to `FileBrowserTopBar` at its call-site. — `FileBrowserScreen.kt` `FileBrowserTopBar(...)` call.

- [ ] **UPG-013-005:** A new sealed action `data object ShowBatchMovePicker : FileBrowserAction` is added to `FileBrowserAction.kt`. — `FileBrowserAction.kt`.

- [ ] **UPG-013-006:** `FileBrowserViewModel.onAction` handles `ShowBatchMovePicker` by emitting a new event `FileBrowserEvent.NavigateToBatchMovePicker(itemIds = state.selectedIds.toList())`. The VM does **not** clear `isSelectionMode` or `selectedIds` at this point — they are preserved so a picker-cancel returns the user to the same selection state (UPG-013-016). — `FileBrowserViewModel.kt`.

- [ ] **UPG-013-007:** A new sealed event `data class NavigateToBatchMovePicker(val itemIds: List<String>) : FileBrowserEvent` is added to `FileBrowserEvent.kt`. — `FileBrowserEvent.kt`.

### 1.2 New BatchMovePicker route and NavGraph wiring

- [ ] **UPG-013-008:** A new `@Serializable data class BatchMovePickerRoute(val itemIds: List<String>)` is added to `Routes.kt`. — `Routes.kt`.

- [ ] **UPG-013-009:** `HomeNavGraph.homeNavGraph` handles `FileBrowserEvent.NavigateToBatchMovePicker` by calling `navController.navigate(BatchMovePickerRoute(event.itemIds))`. — `HomeNavGraph.kt`; inside the `ObserveAsEvents(viewModel.events)` block for `FileBrowserRoute`.

- [ ] **UPG-013-010:** A `composable<BatchMovePickerRoute>` destination is added to `HomeNavGraph`. It instantiates `BatchMovePickerViewModel` via Koin with `parametersOf(route.itemIds)`. — `HomeNavGraph.kt`.

- [ ] **UPG-013-011:** On `BatchMovePickerEvent.MoveSucceeded`, the NavGraph sets `navController.previousBackStackEntry?.savedStateHandle?.set("moveDidSucceed", true)` and calls `navController.popBackStack()` — reusing the existing FileBrowser `LaunchedEffect(savedStateHandle)` refresh path already in place for the single-item picker. — `HomeNavGraph.kt`; existing `LaunchedEffect(savedStateHandle)` at `FileBrowserRoute`.

- [ ] **UPG-013-012:** On `BatchMovePickerEvent.NavigateBack` (cancel), the NavGraph calls `navController.popBackStack()` only — **no** `savedStateHandle` write. `isSelectionMode` and `selectedIds` are preserved in `FileBrowserViewModel` state because no action was dispatched to clear them. — `HomeNavGraph.kt`.

### 1.3 BatchMovePickerViewModel

- [ ] **UPG-013-013:** A new `BatchMovePickerViewModel(itemIds: List<String>, fileRepository: FileRepository)` class is created under `filemanagement/presentation/move/`. It holds `BatchMovePickerState` (folder tree + selection + loading + error + confirming) and mirrors the tree-loading, toggle, and child-loading patterns from `MovePickerViewModel` without modification to that class. — new file `BatchMovePickerViewModel.kt`.

- [ ] **UPG-013-014:** On `BatchMovePickerAction.ConfirmMove`, `BatchMovePickerViewModel` calls `fileRepository.batchMove(itemIds, selectedFolderId)`. On success it emits `BatchMovePickerEvent.MoveSucceeded`. On failure it sets `state.error` (inline banner, picker stays open) and does not emit an event. — `BatchMovePickerViewModel.kt`; mirrors `MovePickerViewModel.confirmMove` error-recovery pattern (AC-002-094 regression guard).

- [ ] **UPG-013-015:** `BatchMovePickerViewModel` is registered in `fileManagementModule` as `viewModel { params -> BatchMovePickerViewModel(itemIds = params.get(), fileRepository = get()) }`. — `FileManagementModule.kt`.

- [ ] **UPG-013-016:** `BatchMovePickerState` does **not** carry a `showCurrentLocation` concept (it is meaningless for a multi-item selection — items may have different parents). The "Current location" subtitle (`move_picker_current_location`) is suppressed for all rows. — `BatchMovePickerScreen.kt`.

### 1.4 BatchMovePickerScreen UI

- [ ] **UPG-013-017:** A new `BatchMovePickerScreen` composable (or the existing `MovePickerScreen` extended with a `mode` parameter) renders the same folder tree, "Move here" button, and inline error banner as `MovePickerScreen`. — `BatchMovePickerScreen.kt` (preferred: separate file to avoid branching in the existing screen and violating Rule 11).

- [ ] **UPG-013-018:** The top app bar title reads `stringResource(Res.string.move_picker_title_plural, itemIds.size)` when `itemIds.size > 1` (e.g. "Move 3 items") and `stringResource(Res.string.move_picker_title_singular)` when `itemIds.size == 1` (e.g. "Move 1 item"). Both strings are new entries in `strings.xml` under the `<!-- File management: move picker -->` section. — `BatchMovePickerScreen.kt`; `strings.xml`.

- [ ] **UPG-013-019:** The "Move here" button is enabled only when `state.selectedFolderId != null && !state.isConfirming`. `state.isConfirming` disables the button and shows a loading indicator on the button (same `FoldioPrimaryButton(isLoading = state.isConfirming)` pattern as `MovePickerScreen`). — `BatchMovePickerScreen.kt`.

- [ ] **UPG-013-020:** `BatchMovePickerScreen` shows an inline error banner (same `Text(text = error.asString(), color = error, ...)` pattern at `Modifier.padding(16.dp)`) when `state.error != null`. The banner stays visible without closing the picker so the user can select a different target. — `BatchMovePickerScreen.kt`; AC-002-094 regression guard pattern.

- [ ] **UPG-013-021:** All user-visible strings in `BatchMovePickerScreen` are served through `stringResource` — no hardcoded English copy in composable code. — `BatchMovePickerScreen.kt`.

### 1.5 Post-confirm feedback

- [ ] **UPG-013-022:** After `BatchMovePickerEvent.MoveSucceeded`, the NavGraph pops back to `FileBrowserRoute` and sets `moveDidSucceed = true` on the previous entry's `savedStateHandle`. The existing `LaunchedEffect(savedStateHandle)` in `FileBrowserRoute` picks this up and dispatches `FileBrowserAction.Refresh`, triggering a RemoteMediator REFRESH + storage-usage update. — `HomeNavGraph.kt`; existing `LaunchedEffect` already in place.

- [ ] **UPG-013-023:** On a successful batch-move via the picker, the FileBrowser does NOT emit `ShowMoveSuccessSnackbar` (that event is fired only by the drag-drop path in `FileBrowserViewModel.batchMove`). The confirmation is implicit — the item list refreshes and the items are no longer in the current folder. [AMBIGUOUS — if a success snackbar is desired for picker-initiated batch move, a new `BatchMovePickerEvent.MoveSucceeded(folderName: String)` variant is needed, with `folderName` captured from `state.selectedFolderName`. Filed as a low-severity design choice for `presentation-dev` to resolve with the designer. Default to no snackbar for now, matching the single-item picker behaviour.]

- [ ] **UPG-013-024:** Selection mode is cleared (`isSelectionMode = false`, `selectedIds = emptySet()`) when `FileBrowserAction.Refresh` is dispatched post-move. [AMBIGUOUS — the current `Refresh` action in `FileBrowserViewModel` does not clear selection state; clearing it is the correct UX here (the user is done selecting). `presentation-dev` should add `isSelectionMode = false, selectedIds = emptySet()` to the `Refresh` handler OR emit a separate `ExitSelectionMode` action before navigating. Resolution: add the clear to the `NavigateToBatchMovePicker` handler in the VM so selection exits on the way OUT, not on the way back.]

### 1.6 Golden / screenshot tests

- [ ] **UPG-013-025:** A `@PreviewTest` golden for `FileBrowserTopBar` in selection mode with the Move icon renders both Move and Delete buttons in the actions slot. The golden file is added to the existing `FileBrowserTopBar` golden suite. — `FileBrowserScreenTest.kt` or a new `FileBrowserTopBarTest.kt`.

- [ ] **UPG-013-026:** A `@PreviewTest` golden for `BatchMovePickerScreen` with `itemIds.size == 3` (title "Move 3 items", one folder selected, Move-here button enabled) is shipped in the same PR. — `BatchMovePickerScreenTest.kt`.

- [ ] **UPG-013-027:** A `@PreviewTest` golden for `BatchMovePickerScreen` with `itemIds.size == 1` (title "Move 1 item") is shipped in the same PR. — `BatchMovePickerScreenTest.kt`.

---

## Section 2 — Regression Risk List

- [ ] **R-013-001:** Single-item Move via context menu (FileContextMenu → `ShowMovePicker(item)` → `NavigateToMovePicker(item.id)` → `MovePickerRoute`) still works end-to-end. `MovePickerViewModel`, `MovePickerScreen`, and `MovePickerRoute` are untouched by this PR. Verify by running the existing `MovePickerViewModel` unit tests and a manual smoke test. — Regression area: UPG-010 R-002 / AC-002-030.

- [ ] **R-013-002:** Drag-to-move (single item and multi-select) still works. `DragDropped` → `ConfirmPendingMove` → `FileBrowserViewModel.batchMove` path is untouched. `BatchMovePickerViewModel.batchMove` is a new separate call path. — Regression area: UPG-010 E-flow-1 drag machine.

- [ ] **R-013-003:** Tapping the back arrow (GoBack) in `BatchMovePickerScreen` while a selection is in flight preserves `isSelectionMode == true` and `selectedIds` unchanged on return to `FileBrowserScreen`. Verify by: enter selection mode → select 2 items → tap Move → open BatchMovePicker → tap back → confirm top-bar still shows "2 selected" and both checkboxes are checked. — `HomeNavGraph.kt` cancel path (UPG-013-012).

- [ ] **R-013-004:** In tablet two-pane mode (`FileBrowserAdaptiveContainer`), tapping Move in the top bar during selection mode navigates to `BatchMovePickerRoute` full-screen (the picker is not a sheet/dialog, so the two-pane layout is simply replaced by the picker full-screen as is the existing behaviour for `MovePickerRoute`). No crash or blank screen on tablet. — `HomeNavGraph.kt`; `FileBrowserAdaptiveContainer`.

- [ ] **R-013-005:** The existing `FileBrowserTopBar` golden (delete-only actions slot in selection mode) is updated to include the Move icon. All callers of `FileBrowserTopBar` that do NOT pass `onBatchMove` must compile — `onBatchMove` should have a sensible no-op default `= {}` and `onBatchMoveEnabled = false` to avoid breaking screenshot-preview callers that do not pass the new params. — `FileBrowserScreen.kt`.

- [ ] **R-013-006:** `FileBrowserViewModel.onAction` for the existing `ConfirmBatchMove(targetParentId)` (used by drag-drop confirm and retry-snackbar) is unchanged. The new `ShowBatchMovePicker` action does not interact with `ConfirmBatchMove`. — `FileBrowserViewModel.kt`.

---

## Section 3 — Agent Scope for Phase 3

| Agent | Work |
|---|---|
| **presentation-dev** | ALL implementation: (1) add `onBatchMove` + `onBatchMoveEnabled` params to `FileBrowserTopBar` with defaults; (2) wire `ShowBatchMovePicker` action + `NavigateToBatchMovePicker` event in FileBrowserScreen call-site; (3) create `FileBrowserAction.ShowBatchMovePicker`, `FileBrowserEvent.NavigateToBatchMovePicker`; (4) create `BatchMovePickerRoute` in `Routes.kt`; (5) create `BatchMovePickerScreen.kt`, `BatchMovePickerState.kt`, `BatchMovePickerAction.kt`, `BatchMovePickerEvent.kt`, `BatchMovePickerViewModel.kt`; (6) wire `composable<BatchMovePickerRoute>` in `HomeNavGraph.kt`; (7) add Koin registration; (8) add 3 new string resources; (9) ship goldens. |
| **shared-dev** | Idle. `FileBrowserViewModel.batchMove` and `fileRepository.batchMove` already exist. No domain or data layer change needed. |
| **android-dev** | Idle. No `actual` implementations required. |
| **ios-dev** | Idle. No `actual` implementations required. |

---

## Section 4 — DEV-E1-001 Deviation Update

`docs/deviations/DEV-E1-001-batch-action-bar-vs-item-actions-sheet.md` currently shows:

- Status: **OPEN**, resolution target: "E-flow-2"
- UPG-010-008 verdict: PARTIAL (Move gated)
- UPG-010-009 verdict: PARTIAL (Delete-only surface, Move gated)

**On merge of this PR**, Phase 7 (acceptance-verifier) must:

1. Verify the Move `IconButton` is present and functional in selection mode.
2. Verify `BatchMovePickerRoute` opens on tap and dispatches `batchMove` on confirm.
3. Mark DEV-E1-001 `Status: RESOLVED` in the deviation file.
4. Update AC table rows for UPG-010-008 and UPG-010-009 from PARTIAL → RESOLVED (Move column only; Copy/Download/Share remain deferred).

The deviation file should be updated **in the same PR** as the UPG-013 implementation, not as a separate commit.

---

## Section 5 — GAPs

### GAP-013-001 (LOW — unblocking)
**Topic:** `List<String>` as a typed Compose Navigation route argument.

**Description:** `BatchMovePickerRoute(val itemIds: List<String>)` requires KotlinX serialization to encode `List<String>` as a nav argument. Compose Navigation 2.8+ typed-route API supports `List<String>` natively. If the project's Nav artifact is pre-2.8, a fallback is needed: encode the list as a comma-joined `String` param (`val itemIdsJson: String`) and decode in the composable with `itemIdsJson.split(",")`.

**Recommendation:** `presentation-dev` checks `libs.versions.toml` for the Navigation artifact version before implementation. If ≥ 2.8, use typed `List<String>` directly. If older, use the comma-join fallback — it is 2 LOC and introduces no state duplication.

**Severity:** LOW. Neither path requires VM or domain changes.

### GAP-013-002 (LOW — design decision)
**Topic:** Whether a success snackbar fires after picker-confirmed batch move.

**Description:** The single-item `MovePickerViewModel` emits `MovePickerEvent.MoveSucceeded` and the NavGraph pops back silently — no snackbar (the item disappears from the list). The drag-drop path fires `ShowMoveSuccessSnackbar(folderName)` via `FileBrowserViewModel`. If the picker-batch path should also show "Moved to [folder]", the `BatchMovePickerEvent.MoveSucceeded` must carry `folderName` (the name of the selected folder at confirm time), and `HomeNavGraph` must dispatch `FileBrowserAction.ShowBatchMoveSuccessSnackbar(folderName)` after popping — which requires a new FileBrowserAction variant or direct snackbar show in the nav graph.

**Recommendation:** Default to **no snackbar** (match single-item picker behaviour) for this PR. The refresh makes the move visible without verbal confirmation. A follow-up can add it if the designer requires parity with drag-drop. Flag as GAP in acceptance verification.

**Severity:** LOW. No correctness impact; UX consistency question only.

---

## Summary

| Metric | Count |
|---|---|
| Additive ACs (UPG-013-001..027) | 27 |
| Regression guards (R-013-001..006) | 6 |
| GAPs | 2 (both LOW, neither blocking) |
| Shared-dev work | None |
| Android-dev / iOS-dev work | None |
| Presentation-dev files to create | 5 new files + 4 modified |
| DEV-E1-001 status after this PR | RESOLVED (Move column) |
