---
name: Wave 2 File Management Acceptance Verification
description: Initial results from AC-002 verification (2026-04-13); 62 PASS, 14 FAIL, 10 PARTIAL, 15 DEFERRED
type: project
---

Initial verification of 101 criteria in AC-002-file-management.md completed 2026-04-13.

Report: `docs/reviews/wave-2-acceptance-verification.md`

**Result (branch fix/wave-2-remaining-failures @ 78b28b8, 2026-04-14):** PASS_WITH_DEFERRALS — 73 PASS, 3 FAIL, 10 PARTIAL, 15 DEFERRED

**Why:** Core architecture (domain, data, DAO, API services, DI) is solid. Key gaps are in wiring, offline-first loading, and security.

**Critical FAILs to fix before merge:**
1. `FileBrowserEvent.ShowError` dropped in HomeNavGraph — all write-op error messages silently lost
2. Move flow broken end-to-end — `showMovePickerFor` never set; `savedStateHandle` result never read back
3. No database encryption (DatabaseFactory uses plain Room; SQLCipher not applied)
4. No cache-first loading — ViewModels call getCachedItems/getCachedRecents/searchCached are defined in FileRepository but never called from any ViewModel
5. Storage usage never loaded or displayed (getStorageUsage() never called in FileBrowserViewModel)
6. Rename dialog closes optimistically — 409 errors (DUPLICATE_NAME, VERSION_CONFLICT) can't be shown inline
7. Delete 404 treated as error instead of silent success
8. Search/recents NavigateToItem only pops stack, doesn't navigate to parent folder

**Key architecture observations:**
- ItemsApiService.updateItem() correctly parses 409 subtypes into DataError.ItemConflict variants
- DataErrorToUiText.kt covers all ItemConflict variants with correct strings
- LazyColumn/LazyVerticalGrid stable keys are correct everywhere
- FoldioFab and context menu correctly check isOffline

**How to apply:** Wave 2 NOT cleared for merge until the 10 fix items in the Next Steps section are addressed.
