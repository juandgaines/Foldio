---
name: w5-prime-conflicts-acceptance
description: W5' Preview Pivot + Conflict Resolution UI acceptance result at HEAD ebee58e — SHIPPED (clean); all 5 fix-loop-2 gaps resolved; 60 PASS, 0 FAIL, 5 DEFERRED
metadata:
  type: project
---

**HEAD SHA:** ebee58e (re-verified 2026-06-03)
**Prior SHA:** 8379623 (SHIPPED-WITH-CAVEATS)
**Verdict:** SHIPPED (clean)

**Counts:** 60 PASS | 0 PARTIAL | 0 FAIL | 5 DEFERRED | 2 N/A

## All 5 fix-loop-2 gaps resolved

1. AC-W5p-A-T-003 — `FileBrowserViewModelTest.kt:673-713` — two new @Test functions cover regular-file tap → `externalEditor.view()` and folder tap → navigate.
2. AC-W5p-B-047 — `SyncScreen.kt:647-666` — `conflictsSection()` inserts `FoldioInlineCard(kind=WARNING)` as first item whenever conflict list is non-empty.
3. AC-W5p-B-048 — `SyncEvent.kt:41-44` + `SyncViewModel.kt:561-592` + `HomeNavGraph.kt:865-892` — first-emission flush, `ShowConflictDetectedSnackbar` event, WARNING snackbar with "Resolve" action wired to `ConflictResolutionRoute`.
4. OFF-001 — `ConflictResolutionDialog.kt:158-167` (D1) + `ConflictResolutionDialog.kt:250-258` (D2) — `FoldioInlineCard(kind=WARNING)` rendered under `if (state.isOffline)` guard in both variants.
5. Doc gap — `docs/deviations/004-preview-delegated.md` — 72-line deviation document; lists all dropped §4.x criteria.

## DEFERRED (unchanged)
- AC-W5p-A-016 — cache-miss loading indicator (device-test only)
- AC-W5p-A-IOS-001/002 — iOS stub FAILED per ADR-020
- REL-003 — SSE backlog reconnect (server-side contract)
- AC-W5p-B-T-005/T-006 — build CI gates

## Fix-loop history (all resolved)
REV-001 (nav-level dialog dismiss), REV-002 (CE rethrow), DES-001 (button wrap), EXT-001 (offline guard), EXT-002 (parseDocId), EXT-003 (arch violation), fix-loop-2 (5 gaps above)

## Issues closed
#165 (view past version), #172 (download past version), #179 (single-tap → view)

**How to apply:** Feature is clear for merge pending user device-test confirmation per [[feedback_pipeline_verdict_is_not_merge_authorization]] (touches external-editor view/download, conflict resolution, offline guards, on-disk crypto state).
