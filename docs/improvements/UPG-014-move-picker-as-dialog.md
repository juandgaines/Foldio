# UPG-014 — MovePicker + BatchMovePicker as Dialog

## Phase 1 DELTA Document

**Track:** Upgrade — UX polish on UPG-013 shipped path
**Date:** 2026-05-15
**GitHub issue:** #93
**Design cache:** `docs/design-cache/ds-folder-tree.md` (Consumer 1 — folder picker dialog, Figma `2019:13338`)
**Predecessor:** UPG-013 (#91 / PR #92) — multi-select Move via picker (full-screen variant)
**Predecessor:** PR #76 — `FoldioFolderPickerDialog` DS atom

---

## What changed

The single-item Move picker and the batch Move picker were both **full-screen NavGraph routes** in `HomeNavGraph` before this delta. The Figma design (`2019:13338`) shows them as a **340dp rounded dialog card** hosting `FoldioFolderTreeDrawer` + Cancel/Move buttons. The DS atom (`FoldioFolderPickerDialog`) already shipped in PR #76 — UPG-014 wires it in and removes the two NavGraph routes.

UX shape moves from "tap Move → push full-screen route → pick folder → pop back + savedStateHandle round-trip" to "tap Move → dialog overlays the current screen → pick folder → dialog dismisses; selection preserved on cancel".

## Files touched

### Domain / data layer
- **No changes.** The dialog is a presentation-layer refactor only — `FileRepository.moveItem` and `FileRepository.batchMove` signatures are unchanged.

### Picker VMs (re-modelled from expand-tree to drill-down)

The previous picker VMs maintained a **flat list of root folders** plus `expand/collapse` children inline (`FolderNode` tree with `isExpanded` + `children`) and a single `selectedFolderId`. The DS atom presents a **drill-down** model (`FolderTreeHeader.Root` / `Nested(crumbs)` + `FolderTreeState.Loaded(entries)`). Tapping a row drills INTO that folder; primary "Move" CTA targets the current drill level.

- `MovePickerViewModel.kt` — refactored. Constructor signature unchanged (`itemId: String`, `FileRepository`). State shape replaced with `drillStack` + `currentParent` + `entries`. Actions: `DrillInto` / `DrillUp` / `ConfirmMove` / `Cancel`. Events: `MoveSucceeded` / `Cancelled` (was `MoveSucceeded` / `NavigateBack`). Single-item picker still performs the PATCH itself (AC-002-094 unchanged — picker stays open on CIRCULAR_MOVE / VERSION_CONFLICT via inline `state.error`).
- `MovePickerState.kt` — re-shaped (`itemToMoveId` + `itemToMove` + `drillStack` + `currentParent` + `entries` + `isLoading` + `isConfirming` + `error`). Legacy `FolderNode` removed.
- `MovePickerAction.kt` — re-shaped. `ToggleFolder` / `SelectFolder` / `GoBack` removed; new `DrillInto` / `DrillUp` / `ConfirmMove` / `Cancel`.
- `MovePickerEvent.kt` — `NavigateBack` renamed to `Cancelled` to better reflect dialog-dismiss semantics. `MoveSucceeded` unchanged.
- `BatchMovePickerViewModel.kt` — refactored in the same shape. Behaviour unchanged: still emits `MoveConfirmed(targetParentId)` and the host re-dispatches `ConfirmBatchMove` so the existing FileBrowser batchMove RPC + retry path (UPG-010-031) stays single-source-of-truth.
- `BatchMovePickerState.kt` / `BatchMovePickerAction.kt` / `BatchMovePickerEvent.kt` — re-shaped analogously. `MoveConfirmed.targetParentId` is now `String?` (was `String`) so the picker can confirm a move-to-root for batch (`batchMove(null)` is a legal RPC).
- `MovePickerScreen.kt` — **deleted** (no longer needed; dialog hosts the picker UI).
- `BatchMovePickerScreen.kt` — **deleted** (no longer needed).

### DS atom (one minimal additive change)

- `FoldioFolderPickerDialog.kt` — added optional `primaryEnabledOverride: Boolean? = null` parameter (default `null` preserves the previous state-based enablement). Consumers that need to gate the CTA on additional logic (e.g. UPG-014 single-item picker: "no destination chosen yet at root") pass non-null to force the enablement. Backward compatible.

### Browser screen / VM

- `FileBrowserState.kt` — added `val showBatchMovePickerForIds: List<String>? = null`. Existing `showMovePickerFor: Item?` retained.
- `FileBrowserAction.kt` — `ShowBatchMovePicker` is now an in-state dispatch (no event emit). New: `DismissMovePicker`, `DismissBatchMovePicker`, `OnMovePickerSucceeded`.
- `FileBrowserEvent.kt` — removed `NavigateToMovePicker` and `NavigateToBatchMovePicker` (the dialog hosts directly; no NavGraph round-trip).
- `FileBrowserViewModel.kt` — `ShowMovePicker` now sets state-field only (no nav event). `ShowBatchMovePicker` snapshots `selectedIds` to `showBatchMovePickerForIds`. New `DismissMovePicker` / `DismissBatchMovePicker` / `OnMovePickerSucceeded` handlers. `ConfirmBatchMove` clears `showBatchMovePickerForIds` up-front so the dialog dismisses the moment the user confirms; the actual RPC + snackbar surface continues unchanged.
- `MovePickerDialogHost.kt` — **new**. Hosts `MovePickerViewModel` via `koinViewModel(parameters = parametersOf(itemId))`, observes events, maps state to `FoldioFolderPickerDialog`. Dispatches `OnMovePickerSucceeded` / `DismissMovePicker` to the surrounding FileBrowser VM.
- `BatchMovePickerDialogHost.kt` — **new**. Same pattern for batch picker; dispatches `ConfirmBatchMove` / `DismissBatchMovePicker`.

### Navigation graph

- `Routes.kt` — `MovePickerRoute` and `BatchMovePickerRoute` deleted. Comment retained pointing at this delta doc.
- `HomeNavGraph.kt` — `composable<MovePickerRoute>` and `composable<BatchMovePickerRoute>` destinations deleted. The two `LaunchedEffect(savedStateHandle, …)` blocks that bridged picker-pop-back to FileBrowser are deleted (no more savedStateHandle round-trip). `NavigateToMovePicker` and `NavigateToBatchMovePicker` event handlers deleted. The two dialog hosts (`MovePickerDialogHost`, `BatchMovePickerDialogHost`) are rendered inside the FileBrowser composable scope, gated on the new state fields.

### Screenshot tests / goldens

- Deleted: `MovePickerExpandedDarkPreview_*`, `MovePickerExpandedLightPreview_*`, `Upg013BatchMovePickerPluralDarkPreview_*` (the full-screen variants).
- Added: `Upg014SingleMovePickerDialogDarkPreview` + `Upg014BatchMovePickerDialogDarkPreview`. Both use the dialog-less `FoldioFolderPickerCard` variant (Compose `Dialog` does not paint into layoutlib preview surfaces); the dialog wrapper itself adds only focus-trap + back-press handling on top of the card.

## Behavioural contract

| Trigger | Before (UPG-013) | After (UPG-014) |
|---|---|---|
| Context-menu Move on single item | Push `MovePickerRoute` | Set `state.showMovePickerFor = item`; dialog renders |
| Top-bar Move in selection mode | Push `BatchMovePickerRoute` | Set `state.showBatchMovePickerForIds = ids`; dialog renders |
| Pick folder → confirm (single) | VM PATCH → savedStateHandle("moveDidSucceed", true) → pop back → FileBrowser Refresh | VM PATCH → emit `MoveSucceeded` → host dispatches `OnMovePickerSucceeded` → clear field + Refresh |
| Pick folder → confirm (batch) | savedStateHandle("batchMoveTargetParentId", id) → pop back → re-dispatch `ConfirmBatchMove` | Host dispatches `ConfirmBatchMove(id)` directly; VM clears `showBatchMovePickerForIds` + runs batchMove |
| Cancel / system back (single) | Pop back, no dispatch | Dispatch `DismissMovePicker`; clears field |
| Cancel / system back (batch) | Pop back, no dispatch; selection preserved on FileBrowserVM | Dispatch `DismissBatchMovePicker`; clears field, selection preserved (R-013-003 unchanged) |
| Tablet two-pane | Picker pushed over both panes | Dialog renders at window root over both panes (Compose `Dialog` is window-level) |

## Rule compliance

- **Rule 1 (Upgrade — don't rewrite existing public APIs destructively).** Picker VM constructors are unchanged (`MovePickerViewModel(itemId, FileRepository)`, `BatchMovePickerViewModel(itemIds, FileRepository)`). DI registration is unchanged. The state-shape change is internal; no consumer outside the picker package read those fields. The Action / Event surfaces changed in shape but those types are only consumed by the deleted screens + new hosts.
- **Rule 9 (no new DEV-NNN).** None added.
- **Rule 11 (existing tests pass unchanged).** No tests on picker VMs existed prior to this delta. Screenshot goldens for the deleted full-screen previews were removed deliberately and replaced with dialog goldens — the production code path they covered is gone.

## Known follow-ups

- **"Create folder here" inside the picker** — the DS atom exposes an `onCreateFolder` slot; in the dialog hosts it is currently a no-op. The Figma design shows a folder-with-plus icon at the breadcrumb header. Wiring this requires an additional VM action + a backend `createFolder` call inside the picker session, then a refresh of the current drill level. Track as a separate UPG ticket — outside UPG-014 scope.
- **Selection preservation on batch dismiss** — covered by `DismissBatchMovePicker` clearing only `showBatchMovePickerForIds`; `isSelectionMode` + `selectedIds` are untouched. Matches the UPG-013-003 R contract.
- **Single-item move-to-root** — `moveItem` requires a non-null `targetParentId`. The dialog's primary CTA is disabled at root (`primaryEnabledOverride = currentParent != null`) so the user cannot pick "move to root" through the single-item picker. Batch picker DOES allow root because `batchMove` accepts a nullable parent id.
