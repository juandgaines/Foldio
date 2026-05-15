# UPG-010 — Files E-flow-1: Drag + Multi-select + Delete
## Phase 1 DELTA Document

**Track:** Upgrade — additive flows on shipped Files feature (Wave 2 + R3 base)
**Phase:** E flow-integration PR-1
**Date:** 2026-05-14
**Author:** spec-analyzer agent
**Design cache:** `docs/design-cache/files-browsing.md` (58-state matrix, FRESH 2026-05-14)
**Primary spec:** `docs/spec-sections/002-file-folder-management-spec.md`
**Baseline ACs:** `docs/acceptance-criteria/AC-002-file-management.md`
**Upgrade rule:** Rule 11 — existing AC tests must keep passing unchanged. Rule 9 — no new DEV-NNN regression entries.

> **Undo-delete deferred.** Backend has no soft-delete/restore endpoint. Implementing client-side undo for a destructive server operation would race with SSE and produce inconsistent state. All "Undo" ACs removed from E-flow-1 scope. Post-delete snackbar uses `Kind=Success` (all deleted) or `Kind=Error` + Retry (total failure). Filed as a follow-up that requires a backend soft-delete/restore contract first.

> **GAP decisions locked (2026-05-14):**
> - GAP-010-001 → Option A: single-item drag is a transient `SingleItemDrag` state, independent of selection mode. Three-state drag machine: `Idle`, `SingleItemDrag(itemId)`, `MultiSelectDrag(selectedIds)`.
> - GAP-010-002 → Undo dropped from E-flow-1 scope.
> - GAP-010-004 → E-flow-1 uses `Kind=Error` + Retry for sync-tier failures; `Kind=BulkPartial` reserved for async batch path (out of E-flow-1 scope).

---

## Scope

Wire these Figma-enumerated states into the existing Files presentation + data layers using already-merged DS atoms:

| Figma State | Node | Scope |
|---|---|---|
| 4 — Multi-select (list row) | `1139:1954` | Selection axis on `FoldioFileItemRow` |
| 21 — Grid · Selection mode | `1160:3452` | Selection axis on `FoldioGridCard` |
| 29 — Flow · Select | `1166:4096` | Multi-select mode entry UX (list + grid) |
| 30 — Flow · Delete confirm | `1166:4189` | Single-source-of-truth `FoldioDialog` for N-item delete |
| 31 — Flow · Post-delete snackbar | `1166:4289` | Post-delete `FoldioSnackbar (Kind=Success)` — no Undo action (deferred) |
| 35 — Drag · Pickup | `1167:4549` | `FoldioDragOverlay` chip launch + row Drag=Pickup |
| 36 — Drag · Valid target hover | `1167:4648` | Drop-target highlight (Drag=DropValid) |
| 37 — Drag · Invalid target | `1167:4740` | Drop-target highlight (Drag=DropInvalid) |
| 38 — Drag · Dropped · snackbar | `1167:4832` | Post-drop `FoldioSnackbar (Kind=Move)` success |
| 39 — Multi-file Delete confirm | `1173:4818` | Multi-item body count in `FoldioDialog` |
| 40 — Bulk failure outcome | `1173:4930` | `FoldioSnackbar (Kind=Error)` with Retry — sync tier only; `Kind=BulkPartial` reserved for async |

**DS atoms already on `main` — do NOT rebuild:**
- `FoldioFileItemRow` Selection / Drag / ContextMenu axes — PR #81
- `FoldioGridCard` 4 variants (Default, Selected, Drag, ContextMenu) — PR #81
- `FoldioDragOverlay` floating chip — PR #84
- `FoldioSnackbar` BulkPartial content template — PR #85 (wired in a later async-batch upgrade, not here)
- `FoldioSortFilterSheet` + `FoldioItemActionsSheet` (Kind=File + Kind=Folder + multi-select) — PR #79

**API used (sync only, ≤100 items — per `feedback_batch_move_async`):**
- `POST /files/batch-delete` — 204 No Content, atomic (all-or-nothing, no per-item result)
- `POST /files/batch-move` — 204 No Content, atomic (all-or-nothing, no per-item result)
- Both already wired in `FileRepository` + `FileRepositoryImpl` (`batchDelete` / `batchMove`)

> **Sync-tier semantics:** Both sync batch endpoints return 204 on success or a single top-level 4xx/5xx error on failure — there is no per-item breakdown. `Kind=BulkPartial` (which requires per-item failure counts from `BatchOperationStatus.failedItems`) is therefore reserved exclusively for the async batch path (> 100 items, out of E-flow-1 scope). E-flow-1 failure path: show `Kind=Error` snackbar with Retry. See GAP-010-004 (RESOLVED).

---

## Section 1 — Additive Acceptance Criteria

### 1.1 Multi-select mode entry and management

- [ ] UPG-010-001: A long-press on any `FoldioFileItemRow` or `FoldioGridCard` in the default (non-selection, non-drag) state invokes `FileBrowserAction.EnterSelectionMode(item)`, transitions `FileBrowserState.isSelectionMode` to `true`, and adds the pressed item's ID to `selectedIds`. — `files-browsing.md` state 29; `FileBrowserViewModel.onItemLongPress`

- [ ] UPG-010-002: Once `isSelectionMode == true`, subsequent long-presses on rows are no-ops (the existing `onItemLongPress` guard `if (state.isSelectionMode) return` must remain in place). — `FileBrowserViewModel.onItemLongPress`

- [ ] UPG-010-003: While `isSelectionMode == true`, a single tap on any row invokes `FileBrowserAction.ToggleItemSelected(item)` — adding the item's ID if absent, removing it if present — rather than navigating or opening the context menu. — `files-browsing.md` state 29; `FileBrowserViewModel.onItemClick`

- [ ] UPG-010-004: Removing the last selected item via `ToggleItemSelected` auto-exits selection mode (`isSelectionMode = false`, `selectedIds = emptySet()`) without an explicit "Exit" tap. — `FileBrowserViewModel.ToggleItemSelected`

- [ ] UPG-010-005: Tapping the close/cancel control in `app-bar/browse (Variant=Selection)` invokes `FileBrowserAction.ExitSelectionMode`, sets `isSelectionMode = false` and `selectedIds = emptySet()`. Navigating up (back) or to root while in selection mode also clears selection state as a side effect. — `files-browsing.md` state 4 / 21; GAP-010-003 resolved

- [ ] UPG-010-006: `FoldioFileItemRow` renders with `Selection=On/Checked` for items whose ID is in `selectedIds`, and `Selection=On/Unchecked` for items not yet selected while `isSelectionMode == true`. — DS atom PR #81; `files-browsing.md` state 4 / 29

- [ ] UPG-010-007: `FoldioGridCard` renders with its selected variant (checkbox overlay) for items in `selectedIds` while `isSelectionMode == true`, and with its unselected-in-selection-mode variant otherwise. — DS atom PR #81; `files-browsing.md` state 21

- [ ] UPG-010-008: `FoldioItemActionsSheet` multi-select variant (PR #79) is presented when the user opens the context action bar in selection mode; it shows Delete, Move, Copy, Download, Share — these map to batch actions on `selectedIds`. — `files-browsing.md` state 30; `FoldioItemActionsSheet` multi-select

- [ ] UPG-010-009: The selection count displayed in the `app-bar/browse (Variant=Selection)` title and in `FoldioItemActionsSheet` always equals `selectedIds.size` at render time. — `files-browsing.md` state 4 / 21 / 29

- [ ] UPG-010-010: Sort, filter, and pull-to-refresh remain functional while `isSelectionMode == true`; a pull-to-refresh in selection mode reloads list data without resetting selection state unless the refreshed list no longer contains a selected item's ID (in which case that ID is silently dropped from `selectedIds`). — `files-browsing.md` cross-spec; AC-002-088 regression guard

### 1.2 Multi-file delete confirmation

- [ ] UPG-010-011: Tapping "Delete" in the multi-select action sheet with N ≥ 1 items selected opens `FoldioDialog (Kind=Destructive)` whose body reads "Delete N items?" (singular "item" when N = 1, plural "items" when N > 1). — `files-browsing.md` state 39; `FoldioDialog`

- [ ] UPG-010-012: The multi-item delete dialog body does NOT enumerate individual file names (space constraint); it shows the count only. — `files-browsing.md` state 39 screenshot

- [ ] UPG-010-013: Cancelling the multi-item delete dialog (`DismissDialog`) leaves `selectedIds` and `isSelectionMode` unchanged and makes no API call. — `files-browsing.md` state 39

- [ ] UPG-010-014: Confirming the multi-item delete dialog invokes `FileBrowserAction.ConfirmBatchDelete`; the VM calls `FileRepository.batchDelete(selectedIds.toList())` because E-flow-1 selections are always ≤ 100 items (the sync routing threshold). — `FileBrowserViewModel.batchDelete`; `FileRepository.BATCH_SYNC_THRESHOLD = 100`

- [ ] UPG-010-015: On a successful `batchDelete` (204 response), `isSelectionMode` is set to `false`, `selectedIds` is cleared, `refreshSignal` is emitted, and a `FoldioSnackbar (Kind=Success)` is shown with copy "N items deleted" (no Undo action — undo-delete deferred; see top-of-document note). — `FileBrowserViewModel.batchDelete`; `files-browsing.md` state 31

- [ ] UPG-010-016: On a failed `batchDelete` (any non-204 response), `isSelectionMode` and `selectedIds` are preserved, and a `FoldioSnackbar (Kind=Error)` is shown with copy "Could not delete N items" and a Retry action. Tapping Retry re-invokes `ConfirmBatchDelete` with the same `selectedIds`. — CLAUDE.md §Reliability; GAP-010-004 resolved

- [ ] UPG-010-017: While `isOffline == true`, the multi-select action bar items (Delete, Move, etc.) are visually disabled and invoke no action, consistent with the existing single-item offline gate (AC-002-082). — CLAUDE.md §Offline; `files-browsing.md` state 29

### 1.3 Drag-to-move gesture

- [ ] UPG-010-018: A drag gesture initiated on a `FoldioFileItemRow` while `dragState == Idle` and `isSelectionMode == false` transitions `dragState` to `SingleItemDrag(itemId = item.id)` and spawns a `FoldioDragOverlay` chip whose label is the item's display name (single filename — per Figma state 35 chip with filename, no multi-select bar visible). This does NOT enter selection mode. — `files-browsing.md` state 35; GAP-010-001 resolved (Option A); DS atom PR #84

- [ ] UPG-010-019: A drag gesture initiated on a `FoldioFileItemRow` while `dragState == Idle` and `isSelectionMode == true` transitions `dragState` to `MultiSelectDrag(selectedIds = state.selectedIds + item.id)` (the dragged row is auto-added if not already selected) and spawns a `FoldioDragOverlay` chip whose label is "N items" where N = the resulting `selectedIds` size. — `files-browsing.md` state 35 + 21; GAP-010-001 resolved; DS atom PR #84

- [ ] UPG-010-020: While a drag is in progress (`dragState` is `SingleItemDrag` or `MultiSelectDrag`), the `FoldioDragOverlay` chip position updates on every `onDrag` callback to track the pointer offset relative to the screen root. The chip offset is held in a `mutableStateOf<Offset>` local to the screen composable — it does NOT flow through `FileBrowserState` or `FileBrowserViewModel` so that per-frame updates do not trigger ViewModel state recomposition. — CLAUDE.md §Performance; UPG-010-022 design intent

- [ ] UPG-010-021: When the drag pointer hovers over a folder row that is not the dragged item itself, that row's DS axis transitions to `Drag=DropValid`; all other rows remain in their baseline state. `hoveredTargetId` in the active drag state tracks the currently-hovered folder's ID and is used to drive this per-row axis. — `files-browsing.md` state 36; DS atom PR #81

- [ ] UPG-010-022: When the drag pointer hovers over a file row (not a folder), that row's DS axis transitions to `Drag=DropInvalid`. A file cannot be a drop target. — `files-browsing.md` state 37; DS atom PR #81

- [ ] UPG-010-023: When the drag pointer hovers over the dragged item's own row (in `SingleItemDrag`) or any row whose ID is in `MultiSelectDrag.selectedIds`, that row shows `Drag=DropInvalid` (dropping onto a selected/source item is a no-op). — Edge case; `files-browsing.md` state 37 pattern

- [ ] UPG-010-024: Releasing the drag gesture over a valid folder target:
  - In `SingleItemDrag(itemId)`: invokes `FileBrowserAction.ConfirmBatchMove(targetParentId = targetFolder.id)` with `selectedIds` = `setOf(itemId)` (single-item sync batch move).
  - In `MultiSelectDrag(selectedIds)`: invokes `FileBrowserAction.ConfirmBatchMove(targetParentId = targetFolder.id)` with the full `selectedIds` set.
  In both cases `dragState` resets to `Idle` and `isSelectionMode` is cleared if it was active. — `files-browsing.md` state 38; `FileBrowserAction.ConfirmBatchMove`

- [ ] UPG-010-025: Releasing the drag gesture over an invalid target (file row, source row, empty space, or off-list) cancels the drag: `dragState` resets to `Idle`, all rows return to their baseline axis, the `FoldioDragOverlay` is hidden, and no API call is made. — `files-browsing.md` state 37; edge case

- [ ] UPG-010-026: On a successful `batchMove` following a drag-drop (204 response), a `FoldioSnackbar (Kind=Move)` is shown with copy "Moved to [folder name]". The moved items are removed from the current list via `refreshSignal` emission. — `files-browsing.md` state 38

- [ ] UPG-010-027: On a failed `batchMove` following a drag-drop (any non-204 response), a `FoldioSnackbar (Kind=Error)` with a Retry action is shown with copy "Could not move N items [Retry]"; tapping Retry re-invokes `ConfirmBatchMove` with the same `targetParentId` and original item IDs. — CLAUDE.md §Reliability; GAP-010-004 resolved

- [ ] UPG-010-028: The drag gesture is blocked (does not start, `dragState` stays `Idle`) while `isOffline == true`; no `FoldioDragOverlay` is spawned and no action is triggered. — CLAUDE.md §Offline

### 1.4 Sync-tier failure snackbar

> Note: `Kind=BulkPartial` is reserved for the async batch path (> 100 items) where `BatchOperationStatus.failedItems` provides per-item failure detail. The sync batch endpoints used by E-flow-1 return a single top-level error with no per-item breakdown; `Kind=Error` + Retry is the correct tier here. Add a code comment in the ViewModel batch-delete and batch-move failure handlers referencing this decision (GAP-010-004).

- [ ] UPG-010-029: When `batchDelete` returns a non-204 error, `isSelectionMode` and `selectedIds` are preserved (user can retry without re-selecting), and a `FoldioSnackbar (Kind=Error)` is shown with copy "Could not delete N items [Retry]" where N = `selectedIds.size` at the time of the call. — GAP-010-004 resolved; CLAUDE.md §Reliability

- [ ] UPG-010-030: Tapping Retry in the delete-error snackbar re-invokes `FileBrowserAction.ConfirmBatchDelete`; the VM re-submits the same batch with the still-populated `selectedIds`. — GAP-010-004 resolved

- [ ] UPG-010-031: When `batchMove` (triggered by drag-drop or action-sheet Move) returns a non-204 error, a `FoldioSnackbar (Kind=Error)` is shown with copy "Could not move N items [Retry]"; tapping Retry re-invokes `ConfirmBatchMove` with the same arguments. — GAP-010-004 resolved; CLAUDE.md §Reliability

- [ ] UPG-010-032: All error snackbars (delete-error, move-error) auto-dismiss after 10 seconds if not acted upon. After auto-dismiss the retry opportunity is lost; `selectedIds` remains populated in memory so the user may manually retry via the action sheet if still in selection mode. — `FoldioSnackbar` duration convention

### 1.5 Drag state machine — three states

> `DragState` is a sealed type with three variants: `Idle`, `SingleItemDrag(itemId: String, hoveredTargetId: String?)`, `MultiSelectDrag(selectedIds: Set<String>, hoveredTargetId: String?)`. `hoveredTargetId` in both active variants is the folder ID currently under the pointer (null when hovering non-target areas).

- [ ] UPG-010-033: `DragState.Idle` is the initial state and the state after any drag completion (successful drop, cancelled drop, or offline-blocked start). No `FoldioDragOverlay` is rendered when `dragState == Idle`. — State machine invariant

- [ ] UPG-010-034: `DragState.SingleItemDrag` is entered only when `isSelectionMode == false` at drag-start time. It carries exactly one `itemId`; the `FoldioDragOverlay` chip shows the dragged item's display name (not "1 item"). On valid drop, a single `batchMove(listOf(itemId), targetParentId)` is called. On cancel or offline-block, returns to `Idle` with no side effects on `isSelectionMode`. — GAP-010-001 resolved (Option A); `files-browsing.md` state 35 Figma chip

- [ ] UPG-010-035: `DragState.MultiSelectDrag` is entered only when `isSelectionMode == true` at drag-start time. `selectedIds` is the active `FileBrowserState.selectedIds` set plus the dragged row's ID if not already present. The `FoldioDragOverlay` chip shows "N items". On valid drop, `batchMove(selectedIds.toList(), targetParentId)` is called and selection mode is exited. On cancel, returns to `Idle` and `isSelectionMode` remains `true` with `selectedIds` unchanged. — GAP-010-001 resolved; `files-browsing.md` state 21 + 35

- [ ] UPG-010-036: Transitioning from `SingleItemDrag` or `MultiSelectDrag` back to `Idle` (for any reason) resets `hoveredTargetId` to null and removes `Drag=DropValid` / `Drag=DropInvalid` axis overrides from all rows, restoring their baseline rendering. — State machine invariant; DS atom PR #81

- [ ] UPG-010-037: While `dragState` is `SingleItemDrag` or `MultiSelectDrag`, the existing `OnItemLongPress` and `OnItemClick` handlers are suppressed — pointer events on rows are consumed exclusively by the drag gesture recognizer. — Gesture conflict avoidance; R-003 regression guard

### 1.6 Visual / DS atom wiring (golden targets)

- [ ] UPG-010-038: A `@PreviewTest` golden is recorded for `FileBrowserScreen` in list-view + selection-mode with 2 items selected, verifiable against `files-browsing-screenshots/04-multi-select.png` and `29-flow-select.png`. — `kmp-visual-comparison`; `files-browsing.md` state 4 / 29

- [ ] UPG-010-039: A `@PreviewTest` golden is recorded for `FileBrowserScreen` in grid-view + selection-mode with 1 item selected, verifiable against `files-browsing-screenshots/21-grid-selection-mode.png`. — `files-browsing.md` state 21

- [ ] UPG-010-040: A `@PreviewTest` golden is recorded for the multi-item delete `FoldioDialog` with count = 3, verifiable against `files-browsing-screenshots/39-multi-file-delete-confirm.png`. — `files-browsing.md` state 39

- [ ] UPG-010-041: A `@PreviewTest` golden is recorded for `FoldioDragOverlay` chip in the single-filename label variant (state 35 — shows item name, not "N items"), positioned over a list row in `Drag=Pickup` axis; verifiable against `files-browsing-screenshots/35-drag-pickup.png`. — DS atom PR #84; GAP-010-001 resolved; `files-browsing.md` state 35

- [ ] UPG-010-042: A `@PreviewTest` golden is recorded for the `FoldioSnackbar (Kind=Success)` post-delete variant with copy "3 items deleted", verifiable against `files-browsing-screenshots/31-flow-undo-snackbar.png` (action slot absent — Undo deferred). — `files-browsing.md` state 31

---

## Section 2 — Regression Risk List

Existing W2 / R3 ACs most likely to regress under this PR's changes. The developer agent MUST verify these pass on the post-implementation HEAD before marking the PR ready for review.

### R-001 — Single-item delete path (HIGH)
**AC:** AC-002-040, AC-002-041, AC-002-042, AC-002-044, AC-002-045
**Risk vector:** `batchDelete` and `deleteItem` now coexist in `FileBrowserViewModel`. A misrouted dispatch (e.g. `ConfirmBatchDelete` called with a 1-item set when the UI intended `ConfirmDelete` for a single-item context-menu delete) can shadow the single-item path. The single-item dialog body (showing item name + folder warning) must remain unchanged.
**Verify:** Trigger context-menu delete on a single file and single non-empty folder in isolation; confirm 204 path and 404-treated-as-success path (AC-002-044).

### R-002 — Single-item move path (HIGH)
**AC:** AC-002-030, AC-002-031, AC-002-035, AC-002-036, AC-002-037
**Risk vector:** The new drag-drop `ConfirmBatchMove` dispatch path must not interfere with the `MovePickerViewModel`-owned single-item move (PATCH `/files/{id}`). The drag-drop calls `batchMove`; the picker calls `moveItem` — these are distinct code paths but share the `refreshSignal` and `selectedItem` state fields.
**Verify:** Complete a move via the picker (context menu → Move); confirm no regression in OCC error handling (VERSION_CONFLICT, CIRCULAR_MOVE).

### R-003 — Long-press → selection mode (HIGH)
**AC:** AC-002-040 precondition; `FileBrowserViewModel.onItemLongPress`
**Risk vector:** With drag gesture detection added on the same row, a `detectDragGestures` recognizer competing with `combinedClickable` may consume the long-press before `onItemLongPress` fires, preventing selection-mode entry (long-press-without-drag scenario). The three-state drag machine (UPG-010-033..037) must release the gesture if the pointer does not move beyond the drag slop threshold, allowing `combinedClickable` to fire `onLongClick`.
**Verify:** Long-press without any drag motion (hold and release in place) still enters selection mode. Pointer-input priority order must be explicitly set (drag recognizer defers to `combinedClickable` when the long-press gesture does not exceed drag slop).

### R-004 — Pull-to-refresh in selection mode (MEDIUM)
**AC:** AC-002-088, AC-002-089, AC-002-090
**Risk vector:** `FileBrowserAction.Refresh` emits `refreshSignal`, resetting the `LazyPagingItems` cursor. If selection mode is active during a pull-to-refresh, `selectedIds` may reference item IDs that no longer exist in the refreshed page, causing dangling checked-row state.
**Verify:** Enter selection mode, select 2 items, trigger pull-to-refresh; confirm no checked rows appear for items absent from the refreshed list, and `selectedIds` is reconciled.

### R-005 — Sort and filter must work in selection mode (MEDIUM)
**AC:** AC-002-098 (jank-free scroll); `FileBrowserAction.SetSort`, `SetKindFilter`
**Risk vector:** Sort/filter changes rebuild the `PagingData` flow via `flatMapLatest`. `selectedIds` from the old sort order may not appear in the first loaded page of the new order, causing stale checkboxes until those items page in.
**Verify:** Enter selection mode, select 1 item, change sort order; confirm no visual artifact.

### R-006 — Offline write gates must extend to batch actions (MEDIUM)
**AC:** AC-002-081, AC-002-082
**Risk vector:** AC-002-082 documents that context menu actions are disabled offline. The new multi-select action sheet and drag gesture must respect the same `isOffline` gate (UPG-010-017, UPG-010-028).
**Verify:** Enable airplane mode, enter selection mode, attempt to open action sheet → all actions disabled. Attempt drag → no overlay spawned.

### R-007 — Optimistic UI for existing rename / move (LOW)
**AC:** AC-002-021, AC-002-037
**Risk vector:** `_refreshSignal.emit(Unit)` is now emitted from three paths: single delete, batch delete, batch move. A concurrent emission while a rename's optimistic update is in flight may flash the un-renamed name.
**Verify:** Rename an item while a batch delete success snackbar is visible; confirm the renamed item displays correctly after refresh.

### R-008 — Batch async path for > 100 items unaffected (LOW)
**AC:** UPG-002-027 through UPG-002-031 (R3 batch async ACs)
**Risk vector:** E-flow-1 always uses sync (≤ 100 items). The ViewModel routing logic (`if (ids.size <= BATCH_SYNC_THRESHOLD) ... else ...`) must not be altered; the async path's `activeBatchOperation` state machine must remain intact.
**Verify:** Code diff confirms no changes to the `else` branch of `batchDelete` / `batchMove` in the ViewModel.

### R-009 — Item action sheet variant dispatch (MEDIUM)
**AC:** AC-002-040 (delete), AC-002-030 (move) preconditions
**Risk vector:** PR #79 shipped `FoldioItemActionsSheet` with single-item (Kind=File, Kind=Folder) and multi-select variants. The screen dispatch logic must be guarded by `isSelectionMode` so a single-item long-press does not accidentally open the multi-select variant.
**Verify:** Long-press single file → single-item (Kind=File) sheet. Long-press while in selection mode with 3 items selected → multi-select sheet with count = 3.

---

## Section 3 — Agent Scope Declaration (Phase 3)

### shared-dev (commonMain)

**Owns:**
- `filemanagement/presentation/browser/FileBrowserState.kt` — additive fields:
  - `dragState: DragState = DragState.Idle` — sealed type with three variants:
    - `object Idle`
    - `data class SingleItemDrag(val itemId: String, val hoveredTargetId: String? = null)`
    - `data class MultiSelectDrag(val selectedIds: Set<String>, val hoveredTargetId: String? = null)`
  - `batchDeleteRetryIds: List<String> = emptyList()` — populated on delete failure for Retry path; cleared on success or user dismiss
  - `batchMoveRetryTarget: String? = null` — target folder ID for move-failure Retry path (sentinel: `""` = root, `null` = no pending retry)
- `filemanagement/presentation/browser/FileBrowserAction.kt` — additive:
  - `data class DragStarted(val item: Item)` — entry into `SingleItemDrag` or `MultiSelectDrag` based on `isSelectionMode`
  - `data class DragUpdated(val hoveredItemId: String?)` — updates `hoveredTargetId` in active drag variant; chip offset is screen-local, not in this action
  - `data object DragCancelled` — resets to `Idle`
  - `data class DragDropped(val targetFolderId: String, val targetFolderName: String)` — triggers batch move
  - `data object DismissErrorSnackbar` — clears retry state
  - `data class RetryBatchDelete(val itemIds: List<String>)` — re-invokes `batchDelete`
  - `data class RetryBatchMove(val itemIds: List<String>, val targetParentId: String?)` — re-invokes `batchMove`
- `filemanagement/presentation/browser/FileBrowserEvent.kt` — additive:
  - `data class ShowDeleteSuccessSnackbar(val deletedCount: Int)` — post-delete `Kind=Success`
  - `data class ShowDeleteErrorSnackbar(val failedCount: Int, val retryIds: List<String>)` — post-delete `Kind=Error` + Retry
  - `data class ShowMoveSuccessSnackbar(val folderName: String)` — post-drop `Kind=Move`
  - `data class ShowMoveErrorSnackbar(val failedCount: Int, val retryIds: List<String>, val targetParentId: String?)` — post-move `Kind=Error` + Retry

**Does NOT touch:**
- `FileRepository`, `FileRepositoryImpl`, `FilesApiService`, `FilesRemoteMediator`, `ItemDao` — sync batch endpoints fully implemented in R3; no data-layer changes needed
- Auth, sync, storage modules

### presentation-dev (commonMain — screen + ViewModel)

**Owns:**
- `filemanagement/presentation/browser/FileBrowserViewModel.kt` — additive handlers:
  - `DragStarted` — checks `isOffline` gate; if `isSelectionMode == false` → `SingleItemDrag(item.id)`; if `isSelectionMode == true` → `MultiSelectDrag(selectedIds + item.id)`
  - `DragUpdated` — updates `hoveredTargetId` on the active drag variant in `_state`
  - `DragCancelled` — sets `dragState = Idle`; if `dragState was MultiSelectDrag`, leaves `isSelectionMode` and `selectedIds` unchanged
  - `DragDropped` — extracts item IDs from active drag variant, calls `batchMove`, resets `dragState` to `Idle`, exits `isSelectionMode` if it was `MultiSelectDrag`
  - `RetryBatchDelete` — calls `batchDelete(itemIds)` directly, bypassing the dialog
  - `RetryBatchMove` — calls `batchMove(itemIds, targetParentId)` directly
  - `DismissErrorSnackbar` — clears `batchDeleteRetryIds` and `batchMoveRetryTarget`
  - Update `batchDelete` success path: emit `ShowDeleteSuccessSnackbar`, clear `selectedIds` + `isSelectionMode`
  - Update `batchDelete` failure path: populate `batchDeleteRetryIds = ids`, emit `ShowDeleteErrorSnackbar(failedCount = ids.size, retryIds = ids)`
  - Update `batchMove` success path: emit `ShowMoveSuccessSnackbar(folderName)`
  - Update `batchMove` failure path: populate `batchMoveRetryTarget`, emit `ShowMoveErrorSnackbar`
  - Add code comment on both failure handlers: `// GAP-010-004: sync batch endpoints return a single top-level error, no per-item breakdown. // Kind=BulkPartial reserved for async batch path (>100 items). Use Kind=Error + Retry here.`
- `filemanagement/presentation/browser/FileBrowserScreen.kt` — additive wiring:
  - Root `Box` wrapping screen body: overlay slot for `FoldioDragOverlay`; chip offset held as `var dragChipOffset by remember { mutableStateOf(Offset.Zero) }` — updated in `onDrag` lambda, never pushed to ViewModel
  - `pointerInput` drag gesture detector on each row (outer modifier, evaluated before `combinedClickable`; defers to `onLongClick` when pointer does not exceed drag slop threshold — see R-003)
  - Per-row Drag axis: `dragAxis = when { state.dragState is SingleItemDrag && item.id == dragState.itemId -> Pickup; state.dragState.hoveredTargetId == item.id && item.type == FOLDER -> DropValid; state.dragState.hoveredTargetId == item.id && item.type != FOLDER -> DropInvalid; else -> None }`
  - Per-row Selection axis: `isSelected = item.id in state.selectedIds`, `isSelectionMode = state.isSelectionMode`
  - Multi-select action sheet: render `FoldioItemActionsSheet` multi-select variant when `isSelectionMode == true`
  - `ObserveAsEvents(vm.events)` branches for all four new event types
  - `@PreviewTest` + goldens for states 4 (UPG-010-038), 21 (UPG-010-039), 39 (UPG-010-040), 35 (UPG-010-041), 31 (UPG-010-042)

**Does NOT touch:**
- `MovePickerViewModel`, `MovePickerScreen`, `SearchViewModel`, `RecentsViewModel`
- DI module (no new Koin bindings — all new state is ViewModel-internal)

### android-dev — IDLE for E-flow-1

No `expect/actual` declarations needed. Drag gesture uses `detectDragGestures` from `compose.foundation` (CMP shared). No WorkManager or Keystore touch.

### ios-dev — IDLE for E-flow-1

Same rationale as android-dev.

---

## Section 4 — API Check

### Batch endpoints used by E-flow-1

| Endpoint | Method | Status | Flavour | Max items |
|---|---|---|---|---|
| `/files/batch-delete` | POST | 204 | Sync (blocking, atomic) | 100 |
| `/files/batch-move` | POST | 204 | Sync (blocking, atomic) | 100 |

Both endpoints are already implemented in `FileRepositoryImpl` (`batchDelete` / `batchMove`) and `FilesApiService`. **No new API service code is required.**

### E-flow-1 routing decision (per `feedback_batch_move_async`)

Selections are display-bound to ≤ 100 items (single screen page). `FileRepository.BATCH_SYNC_THRESHOLD = 100`. E-flow-1 **always uses the sync path**. The ViewModel's existing routing `if (ids.size <= BATCH_SYNC_THRESHOLD)` handles this automatically — no code change to routing logic.

### Sync batch response semantics

`POST /files/batch-delete` and `POST /files/batch-move` return `204 No Content` with no body on success, or a single top-level 4xx/5xx error on failure. There is no per-item partial-failure response at the sync tier. Per-item failure detail (`BatchOperationStatus.failedItems`) is only available from the async polling endpoint (`GET /files/batch-delete-async/{operationId}`), which E-flow-1 does not use. E-flow-1 failure path: `Kind=Error` snackbar + Retry (GAP-010-004 resolved).

---

## Section 5 — Deviation Cross-Reference

### DEV-R3-001 — `DELETE /files/{id}` does not enforce OCC

**File:** `docs/deviations/DEV-R3-001-delete-no-occ.md`
**Status after E-flow-1:** No change. Batch delete uses `POST /files/batch-delete` (not `DELETE /files/{id}`), so DEV-R3-001 scope is unchanged. The single-item `deleteItem` path (AC-002-040) remains as documented.
**Risk:** None — E-flow-1 does not touch the single-item DELETE path.

### wave-1-auth-deviations

**File:** `docs/deviations/wave-1-auth-deviations.md`
**Status after E-flow-1:** Not touched. Auth layer is untouched.

### BulkPartial snackbar at sync tier (GAP-010-004 — RESOLVED, not a DEV-NNN)

The Figma state 40 label "Bulk partial · outcome" implies `Kind=BulkPartial` with per-item failure counts. The sync batch tier returns atomic 204-or-error with no per-item breakdown. Resolved by decision: use `Kind=Error` + Retry for E-flow-1 sync failures; `Kind=BulkPartial` is reserved for the async batch path (> 100 items). This is a scoped design decision, not a spec deviation — state 40's DS atom is not repurposed, it is deferred to the async upgrade.

---

## Section 6 — GAP-NNN List

### GAP-010-001 — Single-item drag vs. multi-select mode [RESOLVED — Option A]

**Decision (2026-05-14):** Single-item drag is a transient `SingleItemDrag` state independent of selection mode. Multi-item drag requires the user to first enter selection mode (long-press), then drag from any selected row. The state machine has three states: `Idle`, `SingleItemDrag(itemId)`, `MultiSelectDrag(selectedIds)`.

**Rationale:** Matches Material drag conventions; avoids surprise of long-press-drag silently entering selection mode; keeps single-item drag identical to existing single-item Move UX. Figma state 35 chip shows a single filename with no multi-select bar visible, confirming single-item drag does not enter selection mode.

**Encoded in:** UPG-010-018 / 019 (drag entry), UPG-010-033..037 (state machine), UPG-010-041 (golden shows filename chip).

---

### GAP-010-002 — Undo for batch delete: backend restore endpoint [RESOLVED — Undo dropped from E-flow-1]

**Decision (2026-05-14):** Backend has no soft-delete/restore endpoint. Client-side undo for a destructive server operation would race with SSE `ITEM_DELETED` events and produce inconsistent cache state. Undo-delete is dropped from E-flow-1 scope entirely.

**Post-delete snackbar:** `Kind=Success` with copy "N items deleted" — no Undo action slot.

**Follow-up:** Undo-delete requires a backend soft-delete/restore contract. When that lands, implement as a separate upgrade targeting `Kind=Move` snackbar (Figma state 31 action slot).

**Encoded in:** UPG-010-015 (success path), UPG-010-042 (golden — action slot absent); all former undo-buffer ACs removed.

---

### GAP-010-003 — Tapping outside action bar in selection mode [RESOLVED — Option A]

**Decision:** Tap-outside exits selection mode (`ExitSelectionMode`). Navigation up or to root while in selection mode also clears selection as a side effect. Baked into UPG-010-005. No further user input needed.

---

### GAP-010-004 — BulkPartial snackbar semantics at sync-batch tier [RESOLVED — Kind=Error for sync]

**Decision (2026-05-14):** E-flow-1 (sync tier, ≤ 100 items) uses `Kind=Error` + Retry for all batch failures. `Kind=BulkPartial` is reserved for the async batch path (> 100 items) where `BatchOperationStatus.failedItems` provides per-item failure detail. A code comment in the ViewModel failure handlers points to this decision.

**Encoded in:** UPG-010-029..032 (failure ACs), Section 3 (code comment instruction).

---

### GAP-010-005 — Drop on breadcrumb (parent folder): supported in this PR? [RESOLVED — Deferred]

**Decision:** Breadcrumb-as-drop-target deferred to a later PR. E-flow-1 only implements drop onto folder rows in the list. Baked into scope boundary; no user input needed.

---

## Summary

| Category | Count |
|---|---|
| Additive ACs (UPG-010-NNN) | 42 |
| Regression-risk groups | 9 (R-001..R-009, referencing AC-002-030, -037, -040..045, -081..082, -088..090, -098) |
| GAPs requiring user input before Phase 3 | 0 (all resolved) |
| GAPs resolved by decisions | 5 (GAP-010-001..005) |
| Platform actuals needed | 0 (android-dev + ios-dev idle) |
| New DEV-NNN entries | 0 (rule 9 observed) |
| New data-layer code | 0 (sync batch endpoints already shipped in R3) |
| DS atoms to build | 0 (all already on main in PRs #79, #81, #84, #85) |
| Drag state machine variants | 3 (`Idle`, `SingleItemDrag(itemId)`, `MultiSelectDrag(selectedIds)`) |
