---
name: ac-versions-history-polish
description: AC for the 8-fix Version History screen polish run (shimmer, restore/delete confirm dialogs, edit mode, title, list header, cleanup copy, destructive menu item) plus 12 regression guards
metadata:
  type: project
---

Worktree: `/Users/juandroiddev/Documents/pl-coding/mentorship/Foldio-versions-history`
Output: `docs/acceptance-criteria/AC-versions-history-polish.md`

8 fix sections, each with 1–10 ACs (total ~57 additive ACs):
- Fix 1 (shimmer/loading): 7 ACs — VM-testable; key insight: `VersionRepositoryImpl.observeVersions` onStart fire-and-forget must be REMOVED to avoid double-GET race; VM now owns the initial `refresh()` call
- Fix 2 (restore confirm): 8 ACs — new `restoreConfirmVersion` state field + `ConfirmRestore`/`DismissRestoreConfirm` actions; offline guard must run BEFORE setting the field
- Fix 3 (view→edit + row tap): 9 ACs — `OnRowClick` → sheet (not viewer); `OnViewVersion` → `externalEditor.edit`; current-version early-return removed
- Fix 4 (static title): 3 ACs — drop `fileName` format arg from `versions_screen_title`; `state.fileName` stays in state for download display-name
- Fix 5 (all-versions header): 4 ACs — visible only when rows render; DS caption style; hidden during skeleton/full-error
- Fix 6 (cleanup copy): 5 ACs — new title + plural-aware body using `cleanupDeletableCount` derived from non-current/non-pinned rows
- Fix 7 (delete confirm): 10 ACs — new `deleteConfirmVersion` state field + `ConfirmDelete`/`DismissDeleteConfirm`; existing isCurrent/isPinned pre-flight snackbars unchanged; HORIZONTAL dialog layout
- Fix 8 (destructive menu): 4 ACs — `MenuDefaults.itemColors(error, error)`; no hardcoded hex
- DS touch-point: 2 ACs — `FoldioDialogKind.RESTORE` glyph; golden regression

12 regression guards (REG-001–012): pin optimistic toggle, offline gating, error-banner/full-screen split, pendingRestoreIds/DeleteIds/PinSwitchIds guards, SSE refresh via onItemUpdated, download/save-as flow, row ordering, cleanup mechanics, sheet dismiss, fileWriteMutex serialisation.
