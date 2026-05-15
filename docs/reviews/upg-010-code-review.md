# Code Review: UPG-010 Files E-flow-1 (Drag + Multi-select + Delete)

**Branch:** `feature/files-upgrade-e-flow-1-drag-multiselect-delete`
**HEAD:** `7a33936`
**Reviewer:** code-reviewer agent
**Review date:** 2026-05-14

## Verdict: PASS WITH ISSUES

The presentation layer is well-structured and the five-file MVVM contract is intact. Architecture boundaries are respected, the test file is correctly additive (zero modifications to existing tests), and the deviations folder has no new entries. Two CRITICAL issues require a fix-loop: a stale-closure bug that causes drag-drops to always cancel (the core UX feature is broken at runtime), and an empty `targetFolderName` that causes the move-success snackbar to render broken copy. One MAJOR finding (offline gating on BatchActionBar) was already acknowledged in the data-layer audit as F4; it is tracked as debt but the `isOffline` VM gate for drag is present. Eight additional findings round out the report.

---

## Issues Found

### Critical (Must Fix)

**[CRIT-001]** `FileBrowserScreen.kt:1003,1026-1040` — **Stale closure in `pointerInput` onDragEnd reads initial dragState, always cancels drop**

`pointerInput(itemId, isOffline)` captures `dragState` from the composition scope at line 971. Since neither `itemId` nor `isOffline` changes during a drag, the `pointerInput` block is never restarted. The `onDragEnd` lambda at line 1026 reads `dragState.hoveredTargetId` from this stale snapshot — which has `hoveredTargetId == null` (the initial value). Every drop therefore falls into the `else` branch (line 1057: `DragCancelled`) regardless of which folder the user released over. The drag UI technically animates correctly (chip follows pointer, rows highlight), but no drop ever completes.

**Fix:** Remove the `dragState` reads from inside the `pointerInput` block entirely. Instead, track the last pointer position in a screen-local `mutableStateOf<Offset>` (updated in `onDrag`) and resolve `hoveredId` from the `rowBoundsByItemId` registry directly in `onDragEnd`, the same way `onDrag` resolves it in `resolveHoveredTarget()`. This avoids stale state and eliminates the need to pipe `dragState` into the gesture recognizer.

```kotlin
// In onDragEnd:
val lastPointerInRoot = lastPointerPositionRef.value  // screen-local mutableState
val hoveredId = resolveHoveredTarget(lastPointerInRoot, rowBoundsByItemId)
val isSelfDrop = isHoveredIdSelf(hoveredId, dragState)  // dragState read is still ok here
                                                          // because isHoveredIdSelf only
                                                          // needs the current drag IDs,
                                                          // which DO recompose via dragState
                                                          // parameter to FileItemRowWithDrag
```

Note: `dragState` as a **parameter** to `FileItemRowWithDrag` (line 971) does update on recomposition when the VM state changes — it's only the value captured inside the `pointerInput` block that is stale. So `isHoveredIdSelf(hoveredId, dragState)` at line 1040 is also stale. The pointer-based resolution for `hoveredId` is the correct fix; the `isSelfDrop` check can then use the row-registry ID set instead.

**[CRIT-002]** `FileBrowserScreen.kt:1054` / `HomeNavGraph.kt:185-190` — **Empty `targetFolderName` produces broken snackbar copy "Moved to  " on successful drag-drop**

`onDragEnd` dispatches `DragDropped(targetFolderId = hoveredId, targetFolderName = "")` (line 1054). The comment says "resolved in screen event observer" but `HomeNavGraph.kt:185-190` does not resolve it — it calls `getString(Res.string.files_batch_move_success, event.folderName)` directly with the empty string. The user sees "Moved to " with no folder name.

The fix is straightforward: look up the folder name from the `rowBoundsByItemId`-mapped item list at drop time, or — simpler — look it up from the `LazyPagingItems` snapshot using the same `itemNameForId()` function that already exists for the drag chip (line 472). Pass the resolved name to `DragDropped.targetFolderName`.

```kotlin
// In onDragEnd, after resolving hoveredId:
val folderName = hoveredId?.let { itemNameForId(items, it) } ?: ""
onAction(FileBrowserAction.DragDropped(
    targetFolderId = hoveredId,
    targetFolderName = folderName,
))
```

However note: `itemNameForId` scans `LazyPagingItems` which is defined in the outer `FileBrowserScreen` scope, not inside `FileItemRowWithDrag`. The easiest fix is to thread a `onDragDropped: (targetFolderId: String, targetFolderName: String) -> Unit` callback that does the name lookup at the parent level, or pass `items` into `FileItemRowWithDrag`. Either is acceptable.

---

### Warning (Should Fix)

**[WARN-001]** `FileBrowserScreen.kt:679-692` — **BatchActionBar Delete and Move buttons have no `enabled = !isOffline` guard**

Per AC-002-082 and UPG-010-017, batch actions must be disabled while offline. The `BatchActionBar` renders `IconButton(onClick = onDelete)` and `IconButton(onClick = onMove)` without an `enabled` parameter. A user who selects items and then loses connectivity can still tap Delete: the VM's `batchDelete()` will run, Ktor will fail fast with `NO_INTERNET`, and an error snackbar appears. This is technically blocked at the network layer but inconsistent with the offline-gate UX pattern (sort/filter chips are disabled, FAB is disabled, etc.). This was already flagged as F4 in the data-layer audit with a recommended fix.

Note: The `isOffline` state IS wired into `BatchActionBar`'s call site at line 301 — but `BatchActionBar` itself doesn't accept it as a parameter. Add `isOffline: Boolean` as a parameter and set `enabled = !isOffline` on both `IconButton` instances.

**[WARN-002]** `FileBrowserScreen.kt:659-693` — **BatchActionBar `onMove` dispatches `ConfirmBatchMove(state.currentFolder?.id)` — moves to current folder**

The Move `IconButton` at line 679 fires `ConfirmBatchMove(state.currentFolder?.id)` which moves selected items to the folder they're already in (no-op). This is F5 from the data-layer audit. The batch move path should open the `MovePicker` to let the user choose a destination folder, matching the single-item UX. This is a pre-existing gap acknowledged in the audit; flagging as Warning for tracking.

**[WARN-003]** `FileBrowserScreen.kt:1003` — **`pointerInput` key set `(itemId, isOffline)` does not include `dragState`**

Even after fixing CRIT-001 by removing the `dragState` reads from inside the block, the gesture recognizer's cancel path at `onDragCancel` and the start path at `onDragStart` will still work correctly because they dispatch actions rather than reading stale state. However, the drag recognizer is active on ALL rows, even on rows of items that are themselves the drag source (during `SingleItemDrag`, the source row has `detectDragGesturesAfterLongPress` active and could start a second drag on itself). Consider adding `dragState != DragState.Idle` as a guard at the top of the `onDragStart` callback: `if (dragState !is DragState.Idle) return@detectDragGesturesAfterLongPress`. The VM already guards this at line 333 (`if (snapshot.dragState !is DragState.Idle) return`) so the VM is safe, but the gesture recognizer will still trigger the OS long-press haptic on a row that has a drag in flight.

**[WARN-004]** `FileManagementScreenshots.kt:460-472` — **Golden for UPG-010-040 uses raw `FoldioDialogKind.DESTRUCTIVE` but production `BatchDeleteConfirmationDialog` calls `isDestructive = true`**

The golden preview at line 462 passes `kind = FoldioDialogKind.DESTRUCTIVE` directly. The production composable `BatchDeleteConfirmationDialog` at `FileBrowserScreen.kt:415` calls `FoldioDialog(isDestructive = true)`. If `FoldioDialog` maps `isDestructive = true` → `kind = DESTRUCTIVE` internally, these are equivalent and the golden is valid. If there is any behavioral difference in the internal mapping, the golden does not accurately represent the production rendering. No fix needed if the mapping is 1:1, but worth verifying.

**[WARN-005]** `FileManagementScreenshots.kt:420-445` — **UPG-010-039 golden uses `FoldioGridCard` DS atom, but production `FileGridContent` uses inline `FileGridCard`**

The golden for grid selection mode (UPG-010-039, line 428-445) renders `FoldioGridCard` from `core/designsystem/components/`. The production `FileGridContent` (line 1175-1184) renders the private `FileGridCard` composable (line 1218-1263), which is a hand-rolled `Column`+`combinedClickable` that does not use the DS atom. The two implementations may diverge visually. The golden does not accurately represent the production rendering of the selected grid state. The correct fix is to replace the inline `FileGridCard` with `FoldioGridCard` in `FileGridContent`, OR keep the inline implementation and update the golden to preview the inline version.

---

### Note (Consider)

**[NOTE-001]** `FileBrowserScreen.kt:1033,1156-1157` — **`findItemAcrossRegistry` is dead code**

The function `findItemAcrossRegistry` (line 1156-1157) always returns `null` and is only assigned at line 1033 (`val targetItem = ...`) but `targetItem` is never used. This is unreachable and misleading code. Remove it.

**[NOTE-002]** `FileBrowserScreen.kt:462-468` — **Unnecessary `with(density) { 0.dp }` padding in `DragOverlay`**

`FoldioDragOverlay` is given `.padding(start = with(density) { 0.dp })` solely to "touch density to avoid unused-import warnings" (comment at line 467). This is a code smell — suppress the import warning with `@Suppress("UnusedImport")` on the import or remove the import properly. Keeping a no-op padding that reads as meaningful is confusing.

**[NOTE-003]** `FileBrowserViewModel.kt:782-808` — **GAP-010-004 code comment on `batchDelete` success path is overly verbose**

The comment at line 783-784 (and its three duplicates across `batchDelete`, `executeDragMove`, `retryBatchDelete`, `retryBatchMove`) is useful — the spec requires it. However, the failure-path comment at line 800 is redundant with the nearby event name (`ShowDeleteErrorSnackbar`). Minor.

**[NOTE-004]** `FileBrowserViewModelUpg010Test.kt:844-945` — **`Upg010FakeFileRepository` is `private` — consider `internal` if future test files need it**

The fake is isolated to the test file per Rule 11 (don't widen visibility on existing fakes). This is correct. The private visibility decision is intentional and correct — flagging as a note for documentation, not a change request.

---

## Regression Risk Spot-checks

### R-001 Single-item delete path
`deleteItem` at `FileBrowserViewModel.kt:725-744` is byte-identical to the pre-branch path. `ConfirmDelete` at line 213 routes through `deleteItem()`, not `batchDelete()`. **PASS.**

### R-003 Long-press → selection mode
`onItemLongPress` at line 619-633 is unchanged and still guarded by `if (_state.value.isSelectionMode) return` at line 623. `detectDragGesturesAfterLongPress` (line 1006) correctly defers long-press to `combinedClickable.onLongClick` when pointer movement stays within drag slop. **PASS** on the VM side; **must re-verify** after CRIT-001 fix (the gesture refactor may affect this path).

### R-006 Offline gate in DragStarted handler
`onDragStarted` at line 332 checks `if (snapshot.isOffline) return` before creating any drag state. **PASS.**

### R-008 Batch async path unaffected
`batchDelete` at line 778-828 and `batchMove` at line 831-886 preserve the `if (ids.size <= BATCH_SYNC_THRESHOLD) ... else ...` routing with the `else` branch (async path) byte-identical to the pre-branch code. **PASS.**

---

## Prior Audit Findings Status

| Finding | Status in E-flow-1 |
|---|---|
| F1 (MAJOR — routing in VM not repo) | Acknowledged debt; not fixed. Referenced in VM comments. |
| F2 (MAJOR — retry bypasses threshold check) | Acknowledged debt; not fixed. Retry paths call sync endpoints directly. |
| F4 (MINOR — BatchActionBar offline gating) | Not fixed. Elevated to WARN-001 in this review. |
| F5 (MINOR — Move button is no-op) | Not fixed. Elevated to WARN-002 in this review. |

---

## Architecture Compliance Checklist

| Check | Result |
|---|---|
| Domain layer has no platform imports | PASS |
| Data layer does not leak DTOs to domain | PASS (data layer untouched) |
| Presentation depends on domain interfaces | PASS |
| No cross-feature imports | PASS |
| DI module bindings use `bind Interface::class` | PASS (no new DI bindings needed) |
| Screen has all 5 MVVM files | PASS (State, Action, Event, ViewModel, Screen) |
| ViewModel uses `StateFlow<State>` | PASS |
| One-time events via `Channel + receiveAsFlow()` | PASS |
| Actions are sealed interface | PASS — all new actions are `data class` or `data object` |
| Screen composable stateless (receives State, dispatches Actions) | PASS |
| Error uses project `Result<D,E>` not `kotlin.Result` | PASS |
| Network calls via `safeCall`/`platformSafeCall` | PASS (via existing batch endpoints) |
| Errors mapped to `DataError` sealed types | PASS |
| UI converts errors via `UiText` | PASS |
| No `runBlocking` in production code | PASS |
| `viewModelScope` for ViewModel coroutines | PASS |
| No hardcoded `Dispatchers.*` | PASS |
| No unstructured concurrency | PASS |
| No credentials / secrets in source | PASS |
| No new DEV-NNN entries | PASS (deviations folder clean) |
| Existing tests unmodified (Rule 11) | PASS — only `FileBrowserViewModelUpg010Test.kt` added |
| Phase 3 scope limited to presentation + test | PASS — no edits to data/, domain/, androidMain/, iosMain/ |
| LazyColumn with stable keys | PASS (`items.itemKey { it.id }`) |
| `DragState` lives in presentation layer | PASS — declared in `FileBrowserState.kt` |
| Public API stability (FileRepository, FilesApiService signatures unchanged) | PASS |
| All `FileBrowserEvent` types have nav-graph consumers | PASS — all 4 new event types wired in `HomeNavGraph.kt:154-213` |
| `detectDragGesturesAfterLongPress` used (not `detectDragGestures`) | PASS — line 1006 |
| `MutableStateFlow.update {}` pure | PASS — no suspend work inside update lambdas |
| DS components stateless (`FoldioDragOverlay`, `FoldioSnackbar`, etc.) | PASS — screen-local `dragChipOffset` never pushed to DS components |
| `DragState.Idle` chip offset held screen-local | PASS — `dragChipOffset` at line 189 |
| 5 @PreviewTest goldens recorded | PASS — PNGs exist in `screenshotTestDebug/reference/` |

---

## Fix Loop Required?

**YES** — CRIT-001 and CRIT-002 must be fixed before merge. CRIT-001 makes drag-drop non-functional at runtime (drops always cancel); CRIT-002 produces visually broken snackbar copy on every successful drag-move.

WARN-001 (offline gating on BatchActionBar) should be addressed in the same fix-loop given its direct relationship to the UPG-010 offline AC (UPG-010-017). WARN-005 (golden vs. production divergence for grid selection) should also be resolved.

WARN-002, NOTE-001, NOTE-002 may be tracked as follow-up debt alongside F1/F2 from the prior audit.
