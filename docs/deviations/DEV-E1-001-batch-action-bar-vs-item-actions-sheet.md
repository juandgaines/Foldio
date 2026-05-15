# DEV-E1-001: BatchActionBar substitutes FoldioItemActionsSheet multi-select variant

**Date:** 2026-05-14
**Spec:** UPG-010 E-flow-1 (multi-select + batch ops) — `docs/improvements/UPG-010-files-upgrade-e-flow-1.md`
**Affected ACs:** UPG-010-008, UPG-010-009 (partial)
**Severity:** Minor
**Status:** RESOLVED (Move column) — UPG-013 PR (issue #91)
**Timeline:** Move action resolved in UPG-013. Copy/Download/Share remain deferred (see resolution notes below).

## Spec Says

UPG-010-008 / UPG-010-009 reference the Figma `1150:2627`
**FoldioItemActionsSheet (Variant = MultiSelect)** as the surface that
hosts batch actions while in selection mode. The Figma frame lists the
following actions in order: Move, Copy, Download, Share, Delete.

UPG-010-009 additionally pins a top-bar title showing the live selected
count (e.g. "3 selected") and a left-side close control that exits
selection mode.

## Implementation Does

A custom `BatchActionBar` Compose component renders inline at the bottom
of `FileBrowserScreen` while `state.isSelectionMode == true`. It exposes
two actions:

- **Delete** — wired to `FileBrowserAction.ConfirmBatchDelete`
- **Move** — present in the layout but hidden behind a feature flag /
  visibility gate pending `MovePicker` multi-select-source integration
  (delivered alongside E-flow-2)

Copy, Download, and Share are not present.

The top bar shows a selected count and an "Exit selection" action via
the standard `FoldioTopAppBar` slot.

## Reason

The Figma `FoldioItemActionsSheet` multi-select variant
(`node-id=1150:2627`, Variant=MultiSelect) is **not yet shipped as a DS
atom**. The single-item variant ships; the multi-select variant is a
queued Phase E DS-atom task. Implementing it as part of E-flow-1 would
require:

1. New DS atom (5-file MVVM-state + golden + dark-theme audit), which is
   tracked separately in the Phase E DS-atom track (see project memory
   `session_2026_05_14_phase_e_ds_track.md`).
2. A unified Move/Copy picker because Copy needs target-folder selection
   the same way Move does. Picker copy/clone semantics are deferred to
   E-flow-2 (upload collision flow) where copy + duplicate-name handling
   is designed in one place.
3. Download flow plumbing (background download manager, progress
   surface) — deferred to W5b in the replan.
4. Share intent / iOS UIActivityViewController glue — out of E-flow-1
   scope; share is a later wave.

E-flow-1's acceptance bar is multi-select Delete + Move + the
selection-mode lifecycle (enter / exit / nav-clear / refresh). The
custom `BatchActionBar` provides exactly that minimal surface with the
correct semantics (UPG-010-008 affordance presence,
UPG-010-013/014/015/016 batch delete routing, UPG-010-005 nav-clear).

Shipping the partial sheet now and re-doing it in E-flow-2 would have
been pure rework; the substitution lets E-flow-1 land its core value
(multi-select + batch delete + selection-mode lifecycle) without
blocking on DS-atom or Copy/Download/Share design work.

## Spec-vs-Impl Mapping

| AC | Spec | Implementation | Verdict | Wave of resolution |
|---|---|---|---|---|
| UPG-010-008 | FoldioItemActionsSheet MultiSelect variant visible while in selection mode | BatchActionBar bottom-anchored row visible while `isSelectionMode == true` | PARTIAL — affordance present, sheet shape differs | E-flow-2 (Copy/Download/Share remain) |
| UPG-010-009 | Sheet hosts Move + Copy + Download + Share + Delete; top bar shows selected count + close | Delete shipped (UPG-010); Move shipped via top-bar IconButton + BatchMovePicker (UPG-013); Copy/Download/Share deferred; top bar count + exit present | PARTIAL → Move RESOLVED; Copy/Download/Share still deferred | Copy: E-flow-2; Download: W5b; Share: later wave |

## Resolution Plan (updated 2026-05-15)

### Move — RESOLVED in UPG-013 (issue #91)

UPG-013 ships a Move `IconButton` in `FileBrowserTopBar`'s actions slot (selection mode) and a new `BatchMovePickerRoute` / `BatchMovePickerViewModel` that calls `fileRepository.batchMove`. This resolves the Move column of UPG-010-008 / UPG-010-009 without touching the existing `MovePickerRoute` or `MovePickerViewModel`.

### Remaining deferred items

1. **Copy** — E-flow-2 (upload collision + copy flow). Requires the unified copy/duplicate picker and backend copy endpoint.
2. **FoldioItemActionsSheet MultiSelect variant** — The Phase E DS-atom track must still land `FoldioItemActionsSheet` multi-select variant against Figma `1150:2627` with goldens if E-flow-2 replaces `BatchActionBar` with the sheet shape.
3. **Download** — W5b. Requires the background download manager.
4. **Share** — later wave. Requires Share intent / iOS `UIActivityViewController` glue.

Until Copy + the DS multi-select sheet ship, the substitution remains conscious and bounded — the missing actions are tracked here and in UPG-010-008/UPG-010-009 verdicts.
