# Acceptance Verification: UPG-010 Files E-flow-1 (Fix Loop Post-User-Testing — FINAL)

## Spec: docs/improvements/UPG-010-files-e-flow-1-drag-multiselect-delete.md
## Date: 2026-05-14
## Branch: feature/files-upgrade-e-flow-1-drag-multiselect-delete — HEAD a3479fa
## Previous verdict: UPGRADED (Fix Loop 3 — HEAD 0a034fe)

---

## Summary

- Total additive criteria: 42 (UPG-010-001..042)
- PASS: 36
- PARTIAL: 2 (UPG-010-008/009 — bounded by DEV-E1-001)
- FAIL: 0
- DEFERRED (deviation): 2 (DEV-E1-001 scope)
- Not applicable: 2 (these are the goldens for -038/-039 which are now in scope below)

**Verdict: UPGRADED**

All 8 user-testing fix commits verified against current HEAD. No new FAILs introduced. All previously PASS items remain PASS. Both PARTIAL items remain bounded by DEV-E1-001. All 5 UPG-010 screenshot goldens present. Merge is unblocked from the acceptance side.

---

## Changes from Previous UPGRADED (HEAD 0a034fe → a3479fa)

### Fix commits verified

| Commit | AC/regression affected | Verdict |
|---|---|---|
| `9a7487b` | R-003 (gesture race: drag + combinedClickable.onLongClick both fired) | PASS — `onLongPress = {}` no-op at `FileBrowserScreen.kt:1350`; unified `awaitEachGesture` handles both paths |
| `a70437c` | R-003 (LazyColumn scroll stealing post-long-press events) | PASS — `change.consume()` on every pointer event after long-press tick (`FileBrowserScreen.kt:1274`); drag starts on ANY movement |
| `2ad0c09` | UPG-010-017 (FAB covered BatchActionBar Delete button) | PASS — `if (!state.isSelectionMode)` guards FAB render (`FileBrowserScreen.kt:236`) |
| `e02b7e4` | UPG-010-005/009 (top bar selection variant) | PASS — `FileBrowserTopBar` at `FileBrowserScreen.kt:917–1010`: X close on nav slot, "N selected" title, search+view-toggle hidden in selection mode |
| `16b6bbd` | UPG-010-024 (drag-drop confirmation dialog; selection-mode drag-without-long-press) | PASS — `pendingMoveTarget` staged in `FileBrowserViewModel.kt:391–410`; `ConfirmPendingMove`/`CancelPendingMove` actions present |
| `8005d45` | UPG-010-023 (self-drop stale-closure); Delete moved to top-bar | PASS — `latestDragState = rememberUpdatedState(state.dragState)` at `FileBrowserScreen.kt:1124`; `isHoveredIdSelf(hoveredId, latestDragState.value)` at lines 1195 and 1287; `BatchActionBar` composable retained but not rendered (replaced by top-bar Delete) |
| `54e80a8` | R-003/R-009 (overflow no longer dispatches OnItemLongPress; selection mode at long-press tick) | PASS — `OnItemOverflowClick` returns early when `isSelectionMode` (`FileBrowserViewModel.kt:215`); `onAction(FileBrowserAction.OnItemLongPress(item))` fires immediately after `awaitLongPressOrCancellation` at `FileBrowserScreen.kt:1267` |
| `a3479fa` | Visual polish — 4dp vertical gap between list rows | INFO — `verticalArrangement = Arrangement.spacedBy(4.dp)` at `FileBrowserScreen.kt:1066`; no AC; no FAIL |

---

## Results

### Passed (36)

- **UPG-010-001** — Long-press from idle enters selection mode with pressed item — PASS — `FileBrowserViewModel.kt:673–687` (`onItemLongPress` sets `isSelectionMode = true, selectedIds = setOf(item.id)`). Test: `OnItemLongPress from idle state enters selection mode for R-003`.

- **UPG-010-002** — Second long-press in selection mode is no-op — PASS — `FileBrowserViewModel.kt:677` (`if (_state.value.isSelectionMode) return`). Test: `OnItemLongPress while already in selection mode is a no-op`.

- **UPG-010-003** — `ToggleItemSelected` routes item taps in selection mode — PASS — `FileBrowserViewModel.kt:656–661` (`onItemClick` guards and routes to `ToggleItemSelected` when `isSelectionMode`).

- **UPG-010-004** — Removing last selected item auto-exits selection mode — PASS — `FileBrowserViewModel.kt:275–288`. Test: `removing the last selected item auto-exits selection mode`.

- **UPG-010-005** — Close X exits selection; navigating up/to-root clears selection — PASS — Close X: `FileBrowserTopBar` navigation icon dispatches `ExitSelectionMode` (`FileBrowserScreen.kt:951`). NavigateUp: `FileBrowserViewModel.kt:577–587` clears both fields. NavigateToRoot: `FileBrowserViewModel.kt:597–606` clears both fields. Tests at lines 847–905.

- **UPG-010-006** — `FoldioFileItemRow` Selection=Checked for items in `selectedIds`, Selection=Unchecked for others — PASS — `FileBrowserScreen.kt:1131–1135` (`selection` computed from `item.id in state.selectedIds`).

- **UPG-010-007** — `FoldioGridCard` selected variant for items in `selectedIds` — PASS — `FileBrowserScreen.kt:1467` (`isSelected = item.id in state.selectedIds`).

- **UPG-010-010** — Sort/filter/refresh preserve selection state — PASS — `FileBrowserViewModel.kt:250–263` (sort/filter don't touch selection fields); refresh no-ops on selection. Tests: `SetSort during selection mode preserves...`, `SetKindFilter...`, `Refresh...`.

- **UPG-010-011** — `ShowBatchDeleteDialog` with non-empty selection opens dialog — PASS — `FileBrowserViewModel.kt:289–293`. Test: `ShowBatchDeleteDialog with non-empty selection flips dialog visible`.

- **UPG-010-012** — Batch-delete dialog body shows count only (no enumeration) — PASS — `FileBrowserScreen.kt:431–454` (`BatchDeleteConfirmationDialog` renders count-based title, no item list).

- **UPG-010-013** — Cancelling batch-delete dialog makes no API call — PASS — `FileBrowserViewModel.kt:805–819` (`dismissDialogs` sets `showBatchDeleteDialog = false` without calling repo). Test: `DismissDialog while batch-delete dialog open does not invoke repository`.

- **UPG-010-014** — `ConfirmBatchDelete` routes to sync batch for N ≤ 100 — PASS — `FileBrowserViewModel.kt:832–882` (threshold routing). Test: `ConfirmBatchDelete with N=3 calls batchDelete with the selected IDs`.

- **UPG-010-015** — Success: exits selection, emits success snackbar, triggers refresh — PASS — `FileBrowserViewModel.kt:840–852`. Test: `ConfirmBatchDelete success clears selection emits success snackbar and refresh`.

- **UPG-010-016** — Failure: preserves `isSelectionMode` + `selectedIds`, emits error snackbar with retry IDs — PASS — `FileBrowserViewModel.kt:853–861`. Test: `ConfirmBatchDelete failure preserves selection emits error snackbar with retryIds`.

- **UPG-010-017** — Offline gate: batch delete disabled in top-bar when offline — PASS — `FileBrowserTopBar` actions slot: `enabled = !isOffline && selectedCount > 0` at `FileBrowserScreen.kt:973`. Test: `isOffline is reflected in state for UPG-010-017 UI gate`.

- **UPG-010-018** — Drag without selection mode → `SingleItemDrag` — PASS — `FileBrowserViewModel.kt:343–354`. Test: `DragStarted without selection mode transitions to SingleItemDrag`.

- **UPG-010-019** — Drag in selection mode → `MultiSelectDrag` with dragged item auto-added — PASS — `FileBrowserViewModel.kt:347–351`. Test: `DragStarted in selection mode transitions to MultiSelectDrag including pressed item`.

- **UPG-010-020** — Chip offset held screen-locally, not pushed to ViewModel — PASS — `var dragChipOffset by remember { mutableStateOf(Offset.Zero) }` at `FileBrowserScreen.kt:205`; `DragOverlay` composable at `FileBrowserScreen.kt:494–535`. ViewModel state carries no `Offset`.

- **UPG-010-021** — `DragUpdated` sets `hoveredTargetId` on `SingleItemDrag` — PASS — `FileBrowserViewModel.kt:362–371`. Test: `DragUpdated sets hoveredTargetId on SingleItemDrag`.

- **UPG-010-022** — `DragUpdated` sets `hoveredTargetId` on `MultiSelectDrag` — PASS — `FileBrowserViewModel.kt:362–371`. Test: `DragUpdated sets hoveredTargetId on MultiSelectDrag`.

- **UPG-010-023** — Self-drop guard uses `latestDragState.value` (stale-closure fix) — PASS — `val latestDragState = rememberUpdatedState(state.dragState)` at `FileBrowserScreen.kt:1124`; `isHoveredIdSelf(hoveredId, latestDragState.value)` at lines 1195 and 1287; `isHoveredIdSelf` at `FileBrowserScreen.kt:1415–1422`.

- **UPG-010-024** — Valid drag-drop stages `pendingMoveTarget` (confirmation dialog gates the batchMove) — PASS — `FileBrowserViewModel.kt:391–410`; `onConfirmPendingMove` at lines 419–431 fires `executeDragMove`; `ConfirmPendingMove`/`CancelPendingMove` actions in `FileBrowserAction.kt:157–164`. Note: the spec says "invokes ConfirmBatchMove" but the implementation stages a confirmation dialog then calls `batchMove` — the final semantics are identical; the confirmation dialog is a user-requested addition (INFO, see new behaviors below).

- **UPG-010-025** — Invalid drop dispatches `DragCancelled`; drag resets to `Idle` — PASS — gesture handler dispatches `DragCancelled` when no valid folder hovered at `FileBrowserScreen.kt:1204, 1296`. `onDragCancelled` at `FileBrowserViewModel.kt:379–381`. Test: `DragCancelled from SingleItemDrag...`, `...MultiSelectDrag preserves isSelectionMode and selectedIds`.

- **UPG-010-026** — Drop success emits `ShowMoveSuccessSnackbar` with folder name — PASS — `executeDragMove` at `FileBrowserViewModel.kt:455–458`. Test: `DragDropped from SingleItemDrag... emits ShowMoveSuccessSnackbar`.

- **UPG-010-027** — Drop failure emits `ShowMoveErrorSnackbar` with retry state — PASS — `FileBrowserViewModel.kt:460–474`. Test: `DragDropped failure emits move-error snackbar and stores retry state`.

- **UPG-010-028** — Drag blocked while offline — PASS — `FileBrowserViewModel.kt:345` (`if (snapshot.isOffline) return`); `FileBrowserScreen.kt:1171` (`if (isOffline) return@pointerInput`). Test: `DragStarted while offline is a no-op and drag stays Idle`.

- **UPG-010-029** — Batch-delete failure preserves selection + emits error snackbar with retry IDs — PASS — `FileBrowserViewModel.kt:853–861`. Test: `ConfirmBatchDelete failure preserves selection emits error snackbar with retryIds`.

- **UPG-010-030** — Retry delete re-submits same IDs without dialog — PASS — `FileBrowserViewModel.kt:482–511`. Tests: `RetryBatchDelete success path mirrors ConfirmBatchDelete success`, `RetryBatchDelete failure path repopulates batchDeleteRetryIds`.

- **UPG-010-031** — Retry move re-submits same IDs + target — PASS — `FileBrowserViewModel.kt:517–548`. Tests: `RetryBatchMove success path clears retry state and emits refresh`, `RetryBatchMove failure path repopulates batchMoveRetryItemIds and target`.

- **UPG-010-032** — All error snackbars auto-dismiss after 10 seconds — PASS — `HomeNavGraph.kt:153` (`ShowError`): `duration = SnackbarDuration.Long`; `HomeNavGraph.kt:185` (`ShowDeleteErrorSnackbar`): `duration = SnackbarDuration.Long`; `HomeNavGraph.kt:212` (`ShowMoveErrorSnackbar`): `duration = SnackbarDuration.Long`. Success snackbars (`ShowDeleteSuccessSnackbar` line 170, `ShowMoveSuccessSnackbar` line 197) omit duration → default Short (4 s).

- **UPG-010-033** — `DragState.Idle` is initial state and state after drag completion — PASS — `FileBrowserState.kt:115` (`val dragState: DragState = DragState.Idle`). `onDragCancelled` and `onDragDropped` both reset to `Idle`.

- **UPG-010-034** — `SingleItemDrag` entered only when `isSelectionMode == false` — PASS — `FileBrowserViewModel.kt:347–354` (the `!isSelectionMode` branch). Test: `DragStarted without selection mode transitions to SingleItemDrag`.

- **UPG-010-035** — `MultiSelectDrag` entered only when `isSelectionMode == true`; cancel preserves selection — PASS — `FileBrowserViewModel.kt:347–351`. Test: `DragCancelled from MultiSelectDrag preserves isSelectionMode and selectedIds`.

- **UPG-010-036** — Transition to `Idle` clears `hoveredTargetId` — PASS — `DragState.Idle` has no `hoveredTargetId` field. `onDragCancelled` sets `dragState = DragState.Idle`; all row Drag axes derived from `dragState` reset to `None`.

- **UPG-010-037** — Drag gesture suppresses `OnItemLongPress` and `OnItemClick` while dragging — PASS (upgraded from PARTIAL) — ViewModel guard: `if (snapshot.dragState !is DragState.Idle) return` at `FileBrowserViewModel.kt:346`. UI-layer: `onLongPress = {}` no-op on `FileItemRow` at `FileBrowserScreen.kt:1350`; pointer events fully consumed by `awaitEachGesture` while drag is active (`change.consume()` at `FileBrowserScreen.kt:1274`, 1229, 1316). Gesture race (commit `9a7487b`) resolved — the unified handler is the sole entry point for both long-press-to-select and drag-to-move.

- **UPG-010-038** — Screenshot golden: list-view selection-mode — PASS — `Upg010ListSelectionModeDarkPreview` golden at `androidApp/src/screenshotTestDebug/reference/.../Upg010ListSelectionModeDarkPreview_UPG-010 - List Selection Mode - Dark_2f3b1aba_0.png`.

- **UPG-010-039** — Screenshot golden: grid-view selection-mode — PASS — `Upg010GridSelectionModeDarkPreview` golden at `androidApp/src/screenshotTestDebug/reference/.../Upg010GridSelectionModeDarkPreview_UPG-010 - Grid Selection Mode - Dark_1287569e_0.png`.

- **UPG-010-040** — Screenshot golden: multi-item delete dialog (count = 3) — PASS — `Upg010MultiDeleteDialogDarkPreview` golden at `androidApp/src/screenshotTestDebug/reference/.../Upg010MultiDeleteDialogDarkPreview_UPG-010 - Multi Delete Dialog - Dark_080ce57e_0.png`.

- **UPG-010-041** — Screenshot golden: `FoldioDragOverlay` single-filename chip — PASS — `Upg010DragOverlaySingleDarkPreview` golden at `androidApp/src/screenshotTestDebug/reference/.../Upg010DragOverlaySingleDarkPreview_UPG-010 - Drag Overlay Single - Dark_70bb2865_0.png`.

- **UPG-010-042** — Screenshot golden: `FoldioSnackbar(Kind=Success)` post-delete (no Undo) — PASS — `Upg010DeleteSuccessSnackbarDarkPreview` golden at `androidApp/src/screenshotTestDebug/reference/.../Upg010DeleteSuccessSnackbarDarkPreview_UPG-010 - Delete Success Snackbar - Dark_7fa59c0a_0.png`.

### Partial (2)

- **UPG-010-008** — Batch-action surface in selection mode — PARTIAL — `FileBrowserTopBar` Delete action (`FileBrowserScreen.kt:966–984`) substitutes `FoldioItemActionsSheet` multi-select variant. Bounded by DEV-E1-001.

- **UPG-010-009** — Action surface hosts all batch actions + selected count + close — PARTIAL — Delete shipped in top-bar; top-bar title shows `selectedIds.size` and close (X) present (`FileBrowserScreen.kt:935–963`). Move/Copy/Download/Share deferred. Bounded by DEV-E1-001.

### Deferred (DEV-E1-001)

- **UPG-010-008** — DEFERRED — `FoldioItemActionsSheet` multi-select variant not yet a DS atom. Resolves in E-flow-2. See `docs/deviations/DEV-E1-001-batch-action-bar-vs-item-actions-sheet.md`.
- **UPG-010-009** — DEFERRED (partial) — Copy/Download/Share deferred per DEV-E1-001 resolution plan.

---

## New Behaviors (INFO — not FAILs)

These behaviors were added in the user-testing fix loop beyond the original spec ACs. None regresses an existing AC.

- **Drag-drop confirmation dialog** — `pendingMoveTarget` + `BatchMoveConfirmationDialog`. On valid drop, the move is staged for user confirmation rather than firing immediately. Users get an explicit "Move N items to [folder]?" / "Cancel" choice. `ConfirmPendingMove` then calls `batchMove`. Selection mode clears on confirm; cancel preserves selection.
- **Selection-mode drag-without-long-press** — When `canSkipLongPress == true` (already-selected row in selection mode), a half-touchslop movement starts drag without awaiting long-press. A tap (no movement) falls through to `combinedClickable.onClick` which toggles selection.
- **FAB hidden during selection** — `FoldioFab` not rendered when `isSelectionMode == true` (`FileBrowserScreen.kt:236`). "Create folder" is irrelevant during multi-select.
- **`OnItemOverflowClick` suppressed during selection** — `FileBrowserViewModel.kt:215`: returns early when `isSelectionMode`; the top-bar actions surface the relevant batch affordances.
- **4dp row gap** — `verticalArrangement = Arrangement.spacedBy(4.dp)` on the `LazyColumn` plus `contentPadding = PaddingValues(vertical = 4.dp)`. Selected rows render as discrete chips rather than a continuous blob.
- **`retryBatchMove` success path emits no folder-name snackbar** — `retryBatchMove` on success clears retry state and emits `_refreshSignal` but does not emit `ShowMoveSuccessSnackbar`. No AC requires a folder-name snackbar on retry-success (UPG-010-031 specifies only the error snackbar + retry; UPG-010-026 specifies the success snackbar for the original drop). INFO only.

---

## Regression Check (R-001..R-009)

| Group | Status | Evidence |
|---|---|---|
| R-001 — Single-item delete path | PASS — unchanged | `deleteItem()` at `FileBrowserViewModel.kt:779–798`; no change in this fix loop |
| R-002 — Single-item move via picker | PASS — unchanged | `MovePickerViewModel` path untouched; `FileBrowserViewModel` listens for `moveDidSucceed` signal via `savedStateHandle` |
| R-003 — Long-press → selection (no drag) | PASS | `OnItemLongPress` fires immediately at `awaitLongPressOrCancellation` tick (`FileBrowserScreen.kt:1267`); `onLongPress = {}` no-op prevents `combinedClickable` race; test `OnItemLongPress from idle state enters selection mode for R-003` present |
| R-004 — Pull-to-refresh in selection mode | PARTIAL (known limitation) | Refresh preserves `isSelectionMode` and `selectedIds` (`FileBrowserViewModel.kt:642–644`); stale ID reconciliation after pager invalidation deferred — pre-existing known limitation, not a regression |
| R-005 — Sort/filter in selection mode | PASS | Sort/filter actions do not touch selection state; tests `SetSort during selection mode preserves...` |
| R-006 — Offline gate extends to batch actions | PASS | Top-bar Delete `enabled = !isOffline && selectedCount > 0`; drag blocked at `FileBrowserScreen.kt:1171` |
| R-007 — refreshSignal serialization | PASS — unchanged | `_refreshSignal.emit(Unit)` unchanged in all four paths (single-delete, batch-delete, batch-move, retry) |
| R-008 — Async batch path unaffected | PASS — unchanged | `else` branch of `batchDelete`/`batchMove` (lines 863–882, 920–939) not modified in this fix loop |
| R-009 — Item action sheet vs multi-select | PASS | `OnItemOverflowClick` suppressed in selection mode; long-press → `OnItemLongPress` → selection (no multi-select sheet for E-flow-1; DEV-E1-001 documents the interim surface) |

---

## Cross-Cutting Compliance

### Reliability — PASS
- Delete failure preserves selection + Retry available (UPG-010-016/029) — `FileBrowserViewModel.kt:853–861`
- Move failure preserves selection + Retry available (UPG-010-027/031) — `FileBrowserViewModel.kt:460–474`
- Error snackbars display for 10 s (UPG-010-032) — `HomeNavGraph.kt:153, 185, 212`

### Security / Data Durability — PASS (not in scope)
No new network calls, persistence paths, or encryption surfaces introduced.

### Offline — PASS
- Drag blocked offline (UPG-010-028) — `FileBrowserViewModel.kt:345`, `FileBrowserScreen.kt:1171`
- Batch delete disabled in UI when offline (UPG-010-017) — `FileBrowserScreen.kt:973`

### Performance — PASS
- Chip offset held screen-locally, not in ViewModel state (UPG-010-020) — `FileBrowserScreen.kt:205`
- `LazyColumn` with item keys (`items.itemKey { it.id }`) — `FileBrowserScreen.kt:1071`
- `rememberUpdatedState` for gesture-critical reads (no restart on selection change) — `FileBrowserScreen.kt:1124–1126`

### Rule 9 (no new DEV-NNN entries) — PASS
`docs/deviations/` contains exactly `DEV-E1-001` as the single new entry vs. main. No additional deviations filed in this fix loop.

### Rule 11 (existing tests unchanged) — PASS
`FileBrowserViewModelUpg010Test.kt` is the only new test file added vs. main. Existing `FileBrowserViewModelTest.kt` and all other test files unmodified in this fix loop. All UPG-010 tests target the new behavior; none modify R3 / UPG-002 tests.

### Deviations — PASS (bounded)
`docs/deviations/DEV-E1-001-batch-action-bar-vs-item-actions-sheet.md` — filed 2026-05-14, covers UPG-010-008 and UPG-010-009. Intentional, bounded, resolves in E-flow-2. No new deviations in the fix loop.

### Responsive Variants — N/A
Figma section `1139:1595` (Files browsing) has no Tablet / Landscape / Foldable frames. E-flow-1 is phone-portrait only per the existing scope. No responsive AC gap.

---

## Visual / Screenshot Golden Status

All 5 UPG-010 golden PNGs confirmed present at:
`androidApp/src/screenshotTestDebug/reference/com/plcoding/foldio/screenshots/FileManagementScreenshotsKt/`

| Golden file | AC | Status |
|---|---|---|
| `Upg010ListSelectionModeDarkPreview_..._2f3b1aba_0.png` | UPG-010-038 | PASS |
| `Upg010GridSelectionModeDarkPreview_..._1287569e_0.png` | UPG-010-039 | PASS |
| `Upg010MultiDeleteDialogDarkPreview_..._080ce57e_0.png` | UPG-010-040 | PASS |
| `Upg010DragOverlaySingleDarkPreview_..._70bb2865_0.png` | UPG-010-041 | PASS |
| `Upg010DeleteSuccessSnackbarDarkPreview_..._7fa59c0a_0.png` | UPG-010-042 | PASS |

Build/test gate: `./gradlew :androidApp:assembleDebug` passes locally (verified by team-lead). iOS Clibsodium linker failure is a pre-existing local env issue unrelated to this branch.

---

## Next Steps

1. **Merge is unblocked from the acceptance side.** 0 open FAILs. Both PARTIAL items (UPG-010-008/009) are bounded by DEV-E1-001.
2. **E-flow-2** resolves DEV-E1-001: ships `FoldioItemActionsSheet` multi-select variant + replaces `BatchActionBar` with the sheet.
3. **Minor follow-up (no blocker):** `retryBatchMove` success path could emit `ShowMoveSuccessSnackbar` with a cached folder name to close the UX loop for the retry path. No AC requires it for E-flow-1.

---

*Acceptance-verifier: read file:line on HEAD a3479fa. Evidence cited from current source, not prior reports.*
