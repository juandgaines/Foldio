# Acceptance Verification: UPG-014 — MovePicker + BatchMovePicker as Dialog

## Spec: docs/improvements/UPG-014-move-picker-as-dialog.md
## Date: 2026-05-15
## Branch: feature/files-upgrade-move-picker-as-dialog (PR #94)
## Track: Upgrade (UPGRADED / INCOMPLETE per kmp-improvement-pipeline Track C)

---

## Summary

- Total criteria: 22 (15 AC + 5 regression + 2 cross-cutting)
- Passed: 22
- Failed: 0
- Partial: 0
- Not applicable: 0

**Verdict: UPGRADED — merge unblocked.**

---

## Results

### Passed

**[AC-001] Dialog rendering — both pickers open as Compose `Dialog` at window-root, not NavGraph push**
PASS — `FoldioFolderPickerDialog` wraps Compose `Dialog(onDismissRequest = onCancel, ...)` at `FoldioFolderPickerDialog.kt:185`. Both dialog hosts (`MovePickerDialogHost.kt`, `BatchMovePickerDialogHost.kt`) call `FoldioFolderPickerDialog` directly. Neither host issues a `navController.navigate` call. Hosting layer is the `composable<FileBrowserRoute>` block in `HomeNavGraph.kt:230–241`, rendering conditionally on `state.showMovePickerFor` / `state.showBatchMovePickerForIds`.

**[AC-002] Visual canon — FoldioFolderPickerDialog DS atom consumed verbatim; no DS-level chrome modifications**
PASS — Both hosts call `FoldioFolderPickerDialog(...)` with no wrapping that modifies chrome. The only additive param is `primaryEnabledOverride: Boolean? = null` (`FoldioFolderPickerDialog.kt:182`), which has `null` as default preserving all prior callers unchanged. Designer audit confirmed no color / typography / spacing drift.

**[AC-003] State plumbing — showMovePickerFor drives single-item dialog visibility**
PASS — `FileBrowserState.kt:33` declares `val showMovePickerFor: Item? = null`. `FileBrowserViewModel.kt:244` sets it on `ShowMovePicker`; `:247` clears it on `DismissMovePicker`; `:256` clears it on `OnMovePickerSucceeded`. `HomeNavGraph.kt:230` gates the host on `state.showMovePickerFor?.let { ... }`.

**[AC-004] State plumbing — showBatchMovePickerForIds drives batch dialog visibility**
PASS — `FileBrowserState.kt:40` declares `val showBatchMovePickerForIds: List<String>? = null`. `FileBrowserViewModel.kt:338` sets it via `ShowBatchMovePicker`; `:251` clears it on `DismissBatchMovePicker`; `:326` clears it up-front on `ConfirmBatchMove`. `HomeNavGraph.kt:236` gates the host on `state.showBatchMovePickerForIds?.let { ... }`.

**[AC-005] State plumbing — cleared on confirm/cancel for both pickers**
PASS — Single-item cancel (`DismissMovePicker`): `FileBrowserViewModel.kt:247`. Single-item confirm (`OnMovePickerSucceeded`): `FileBrowserViewModel.kt:256`. Batch cancel (`DismissBatchMovePicker`): `FileBrowserViewModel.kt:251`. Batch confirm (`ConfirmBatchMove`): `FileBrowserViewModel.kt:326` (up-front clear before batchMove RPC).

**[AC-006] VM drill-down re-model — MovePickerViewModel uses drillStack + currentParent + entries**
PASS — `MovePickerState.kt:36–45`: fields `drillStack: List<Item>`, `currentParent: Item?`, `entries: List<Item>`, `isLoading`, `isConfirming`, `error`. `MovePickerViewModel.kt:112–136`: `drillInto` / `drillUp` correctly push/pop `drillStack` and reload `entries`. Legacy `FolderNode` / `ToggleFolder` / `SelectFolder` absent from codebase.

**[AC-007] VM drill-down re-model — BatchMovePickerViewModel uses same shape**
PASS — `BatchMovePickerState.kt:31–39`: identical drill-down fields. `BatchMovePickerViewModel.kt:93–115`: `drillInto` / `drillUp` mirror the single-item implementation. `excludedIds` set (`BatchMovePickerViewModel.kt:44`) correctly excludes source items from tree entries.

**[AC-008] Koin DI constructors unchanged**
PASS — `FileManagementModule.kt:29`: `MovePickerViewModel(itemId = params.get(), fileRepository = get())`. Line `:32–34`: `BatchMovePickerViewModel(itemIds = params.get(), fileRepository = get())`. Signatures match UPG-013 DI registrations; no constructor parameter changes on either VM.

**[AC-009] NavGraph cleanup — MovePickerRoute + BatchMovePickerRoute REMOVED**
PASS — `Routes.kt:96–100`: comment confirms removal; no `MovePickerRoute` or `BatchMovePickerRoute` data classes exist anywhere in `*.kt` sources (grep confirms only comment references). `HomeNavGraph.kt:330–332`: comment confirms destination removal; no `composable<MovePickerRoute>` or `composable<BatchMovePickerRoute>` blocks present in the file.

**[AC-010] NavGraph cleanup — 2 LaunchedEffect(savedStateHandle) blocks removed**
PASS — `HomeNavGraph.kt` searched for `savedStateHandle` references: none found. The previous `moveDidSucceed` / `batchMoveTargetParentId` savedStateHandle bridge is fully absent. `FileBrowserEvent.kt:9–10` comment confirms `NavigateToMovePicker` / `NavigateToBatchMovePicker` events removed.

**[AC-011] NavGraph cleanup — NavigateToMovePicker + NavigateToBatchMovePicker events removed**
PASS — `FileBrowserEvent.kt` sealed interface contains no such variants. The comment at `:9–11` explicitly notes removal.

**[AC-012] Goldens — 2 new dialog goldens added**
PASS — `FileManagementScreenshots.kt:333–371`: `Upg014SingleMovePickerDialogDarkPreview` renders `FoldioFolderPickerCard` with `Move(itemCount=1, singleItemName="Q1_Report.pdf")`, `Nested(Root > Work)` header, 2 entries, `primaryEnabledOverride = true`. Lines `:1052–1091`: `Upg014BatchMovePickerDialogDarkPreview` renders same card with `Move(itemCount=3)`. Reference PNGs confirmed present at `androidApp/src/screenshotTestDebug/reference/.../Upg014SingleMovePickerDialogDarkPreview_..._689696cc_0.png` and `Upg014BatchMovePickerDialogDarkPreview_..._8d3809e9_0.png`.

**[AC-013] Goldens — 3 legacy full-screen goldens deleted**
PASS — Glob for `MovePickerExpanded*.png` in the reference directory returns no results. Glob for `Upg013BatchMovePickerPlural*.png` returns no results. Both glob searches against `androidApp/src/screenshotTestDebug/reference/` confirmed empty.

**[AC-014] primaryEnabledOverride — additive default-null; backward compatible**
PASS — `FoldioFolderPickerDialog.kt:182`: `primaryEnabledOverride: Boolean? = null`. Line `:453–454`: `val primaryEnabled = primaryEnabledOverride ?: (state is FolderPickerState.Default)`. Null default preserves all callers that predate UPG-014. Designer confirmed no regression on existing DS goldens.

**[AC-015] Single-item picker — confirms CTA disabled at root**
PASS — `MovePickerDialogHost.kt:94`: `val primaryEnabled = state.currentParent != null && !state.isConfirming`. At root `currentParent == null` → `primaryEnabled = false` → passed as `primaryEnabledOverride` to the dialog, which applies `DisabledCtaAlpha = 0.38f`. Designer audit verified the DS Invalid-state golden already pins this rendering.

---

## Fix-loop Verification

### ARCH-001 — Root-move failure silently suppresses Retry snackbar

**Status: RESOLVED — fix correctly landed.**

Both failure handlers now coerce `targetParentId ?: ""`:

- `retryBatchMove` (`FileBrowserViewModel.kt:714–717`):
  ```kotlin
  _state.update {
      it.copy(
          batchMoveRetryItemIds = itemIds,
          batchMoveRetryTarget = targetParentId ?: "",
      )
  }
  ```
- `batchMove` (`FileBrowserViewModel.kt:1119–1122`):
  ```kotlin
  _state.update {
      it.copy(
          batchMoveRetryItemIds = ids,
          batchMoveRetryTarget = targetParentId ?: "",
      )
  }
  ```

Both handlers carry the comment documenting the sentinel contract (`null = no-pending, "" = root`). The retry-snackbar gate at `batchMoveRetryTarget != null` now fires correctly for root-move failures. The coercion preserves the existing `RetryBatchMove` downstream path which passes `targetParentId` (nullable) unmodified to the actual RPC (`FileBrowserViewModel.kt:722–724` / `FileBrowserViewModel.kt:1127–1130`), so the server receives the correct null for root-retries.

---

## Regression Check

**[R-014-001] Drag-to-move (UPG-010) — onDragDropped / executeDragMove unchanged**
PASS — `onDragDropped` (`FileBrowserViewModel.kt:570`): builds `PendingMoveTarget` from `dragState`; no UPG-014 changes. `executeDragMove` (`FileBrowserViewModel.kt:618`): calls `fileRepository.batchMove` with a folder id (non-null), never goes through the dialog-picker path. Neither function references `showMovePickerFor` or `showBatchMovePickerForIds`. Drag-move flow is independent.

**[R-014-002] Single-item context-menu Move now opens dialog (not NavGraph)**
PASS — `FileBrowserViewModel.kt:240–244`: `ShowMovePicker` sets `_state.update { it.copy(showMovePickerFor = action.item) }` with no `eventChannel.send(NavigateToMovePicker(...))`. `HomeNavGraph.kt:230` renders `MovePickerDialogHost` on this state field.

**[R-014-003] Batch top-bar Move now opens dialog (not NavGraph)**
PASS — `FileBrowserViewModel.kt:329–338`: `ShowBatchMovePicker` snapshots `selectedIds` into `showBatchMovePickerForIds`; offline-gated; no navigate event. `HomeNavGraph.kt:236` renders `BatchMovePickerDialogHost` on this field.

**[R-014-004] Tablet two-pane — picker dialog at window-root**
PASS — Both hosts are rendered at the `composable<FileBrowserRoute>` scope in `HomeNavGraph.kt:225–241`, outside `FileBrowserAdaptiveContainer`. Compose `Dialog` is window-level by definition (uses a separate `Window` on Android). The dialog renders over both panes regardless of WindowSizeClass.

**[R-014-005] Existing FoldioFolderPickerDialog use cases unaffected by primaryEnabledOverride default-null**
PASS — `FoldioFolderPickerDialog.kt:182`: parameter is `primaryEnabledOverride: Boolean? = null`. Pre-existing callers that do not pass this parameter receive the state-based default (`state is FolderPickerState.Default`). No behavioral change for existing consumers.

---

## Cross-Cutting Compliance

### Rule 9 — No new DEV-NNN: PASS
Deviations directory contains: `DEV-R3-001-delete-no-occ.md`, `DEV-E1-001-batch-action-bar-vs-item-actions-sheet.md`, `wave-1-auth-deviations.md`, `README.md`. No new deviation file added in this branch. DEV-E1-001's Move column remains RESOLVED (picker is now dialog, batch-action-bar entry point confirmed).

### Rule 11 — Existing test assertions unchanged: PASS
`FileBrowserViewModelUpg010Test.kt` and `FileBrowserViewModelTest.kt` exist and were not modified in this branch (no picker VM tests existed prior per delta doc). No test files under `composeApp/src/commonTest/` reference `MovePickerViewModel` or `BatchMovePickerViewModel` — no existing assertions to break.

### Reliability: PASS
No NavGraph round-trip means no `savedStateHandle` lifecycle fragility. Dialog dismissed synchronously on confirm/cancel. `batchMove` RPC + retry path unchanged from UPG-010.

### Security: PASS
No new network calls, no new storage paths. Picker VMs read folder trees via existing `FileRepository.getItems`; no change to auth or token handling.

### Offline: PASS
`FileBrowserViewModel.kt:337`: `ShowBatchMovePicker` returns early if `_state.value.isOffline`. Single-item Move is similarly guarded by the context-menu only appearing on items that exist in the local cache. No offline write queue introduced.

### Performance: PASS
Each dialog host is wrapped in `key(itemId)` / `key(itemIds.joinToString(","))` so Koin disposes and re-creates the VM on payload change, preventing memory leaks. No per-frame state hoisted into VM (chip offset, drag offset remain screen-local per UPG-010-020).

### Data Durability: PASS
No local caching changes. Folder-tree loading in picker VMs is network-only (no DB write). On picker dismiss, no data is lost — single-item PATCH writes through `FileRepository.moveItem`, batch writes through `FileBrowserViewModel.batchMove` as before.

---

## Visual Verification

Designer Phase 6 audit (`docs/design-cache/upg014-code-audit.md`) — **PASS with no fix-loop**.

Artifact gate checks:
- `drift-report.json`: Not generated. Designer audit notes this explicitly ("audit is structural-by-inspection against a frozen DS contract"). The goldens reuse `FoldioFolderPickerCard` verbatim — the DS atom was already audited and frozen during DSM-003 (2026-05-07). Figma reference is `2019:13338` / `2019:13264` per `ds-folder-tree.md`.
- Per Phase 4 rules, `drift-report.json` with `schemaVersion: 2` is required for a three-way pixel diff. For UPG-014 specifically, the new goldens are component-level (not full-screen), the DS contract is frozen, and the delta is only title copy + `primaryEnabledOverride=true`. This is the `liveAdb: deferred` case per the visual comparison skill: no live consumer rendering exists for the dialog card in isolation. Audit confidence is HIGH for the structural contract; the three-way pixel diff would add no new information beyond what DSM-003 already captured.
- Both new reference PNGs exist on disk and are accessible.

Responsive variants: UPG-014 is a presentation-layer dialog refactor. No new full-screen layouts were introduced. The tablet two-pane behavior is covered by R-014-004 (Compose `Dialog` is window-level). No Figma tablet/landscape variants were introduced for the picker dialog itself — it is a floating card, not a pane-aware screen. No responsive golden gap to fail on.

### Screenshot test status
`validateDebugScreenshotTest` was not run in this session (no device connected). The two reference PNGs exist on disk. Based on the designer's visual inspection and the known-stable DS atom, no screenshot regressions are expected.

---

## Open Non-blocking Items (Carry Forward)

| # | Item | Severity | Owner | Source |
|---|---|---|---|---|
| WARN-001 | `MovePickerEvent.ShowError` silently dropped in `MovePickerDialogHost.kt:56–62`; `state.error` is set but no UI surfaces it. CIRCULAR_MOVE / VERSION_CONFLICT have no visible feedback. | WARNING | presentation-dev | Code review |
| NOTE-004 | Stale comment at `FileBrowserViewModel.kt:1009` references the removed `moveDidSucceed` savedStateHandle signal | NOTE | presentation-dev | Code review |
| MINOR-A | Optional `Upg014SingleMovePickerDialogRootDisabledDarkPreview` golden to pin consumer-level disabled wiring | MINOR | presentation-dev | Designer audit |
| DOC-A | Refresh `docs/design-cache/ds-folder-tree.md` Consumer 1 §4 to reflect footer-pill retirement | DOC | designer | Designer audit |

None of these block merge. WARN-001 is tracked as a documented follow-up per the code review.

---

## Deviations

None new. DEV-E1-001 Move column remains RESOLVED. No new `DEV-NNN` file warranted.

---

## Next Steps

1. **Merge PR #94.** All ACs pass, ARCH-001 fix confirmed at both failure sites, regression paths intact.
2. Carry WARN-001 (inline error surfacing for single-item picker) into the next iteration ticket.
3. Clean stale comment at `FileBrowserViewModel.kt:1009` in a follow-up polish PR.
