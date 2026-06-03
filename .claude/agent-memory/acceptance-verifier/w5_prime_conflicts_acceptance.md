---
name: w5-prime-conflicts-acceptance
description: W5' Preview Pivot + Conflict Resolution UI acceptance result at HEAD 8379623 — SHIPPED-WITH-CAVEATS; 4 gaps remain (A-T-003 test gap, B-047 inline banner, B-048 foreground snackbar, 004-preview deviation doc)
metadata:
  type: project
---

**HEAD SHA:** 8379623
**Date:** 2026-06-02
**Verdict:** SHIPPED-WITH-CAVEATS

**Counts:** 54 PASS | 1 PARTIAL | 4 FAIL | 6 DEFERRED | 2 N/A

## P0 FAIL (1)
- AC-W5p-A-T-003 — `FileBrowserViewModelTest` missing `OnItemClick` test for single-tap→view pivot

## P1 FAILs (2)
- AC-W5p-B-047 — `FoldioInlineCard` Warning banner on Sync header when conflictsCount > 0 not wired
- AC-W5p-B-048 — Foreground conflict-detected snackbar (Kind=WARNING + Resolve action) not wired; `FoldioSnackbarKind.WARNING` atom exists but SSE trigger missing

## P1 PARTIAL (1)
- OFF-001 — Dialog CTAs disabled when offline; VM rejects actions. Missing: no inline explanation text/banner inside dialog body.

## Doc Gap
- `docs/deviations/004-preview-delegated.md` not created (required by AC checklist)

## Fix-loop history (all resolved at HEAD 8379623)
REV-001 (nav-level dialog dismiss), REV-002 (CE rethrow), DES-001 (button wrap), EXT-001 (offline guard), EXT-002 (parseDocId empty-string), EXT-003 (arch violation downloads.data→domain)

## Issues closed
#165 (view past version), #172 (download past version), #179 (single-tap → view)

**How to apply:** Next fix loop should target: (1) add FileBrowserViewModelTest.OnItemClick, (2) wire B-048 foreground snackbar, (3) wire B-047 inline warning banner, (4) add offline text in dialog, (5) create 004-preview-delegated.md. User device verification required before merge per [[feedback_pipeline_verdict_is_not_merge_authorization]].
