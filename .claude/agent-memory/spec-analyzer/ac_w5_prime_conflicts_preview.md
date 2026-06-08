---
name: ac-w5-prime-conflicts-preview
description: 73 ACs for W5' unit — Part A (preview pivot to ExternalEditor.view/download, closes #165 #172 #179) + Part B (ConflictResolutionDialog D1/D2, three resolve flows, Keep-Both Worker enqueue); 2 ambiguous items flagged; 7 OOS guards; output at docs/acceptance-criteria/AC-W5-prime-conflicts-preview.md
metadata:
  type: project
---

W5' acceptance criteria produced 2026-06-02.

**Part A (28 ACs):** Preview pivot — ExternalEditor gains `view()` + `download()` methods. Android fires ACTION_VIEW (read-only, no upload listener) and ACTION_CREATE_DOCUMENT (SAF save-as). iOS returns FAILED stubs. FileVersionsViewModel.onRowClick/onViewVersion/onDownloadVersion drop `OpenPreview` event and call `externalEditor.view/download()`. FileBrowserViewModel, HomeViewModel, RecentsViewModel all route REGULAR file single-tap to `view()` instead of NavigateToFileDetail. Offline cache-hit decrypt requires no network. `FileVersionsEvent.OpenPreview` is deleted once unused.

**Part B (45 ACs):** ConflictResolutionDialog (D1 EditEdit / D2 DeletedElsewhere) wired to SyncAction.OnConflictClick via SyncEvent.OpenConflictResolution. D1: FoldioVersionCell×2, Keep Mine / Keep Both / Use Server. D2: FoldioVersionCell×1, Discard / Save as new. Three resolve flows call ConflictApiService (new). Keep-Both enqueues via BackgroundUploadScheduler.enqueueUpload() — same Worker pipeline as any upload, keepBothToken on PendingUploadEntity (column already exists in v9 DB). SSE clears conflict row on RESOLVED. Inline warning banner + foreground FoldioSnackbar. No push/OS notifications.

**Key findings:**
- AMBIGUOUS [AC-W5p-B-007]: ConflictRecord.theirsVersionId is currently non-nullable; D2 variant requires null. Must change to String? or use ConflictKind enum as discriminator.
- AMBIGUOUS [AC-W5p-B-032]: Plan says "Room v9→v10 for keepBothToken" but the column ALREADY exists in PendingUploadEntity at v9. No new migration needed for this column. Implementation must verify before writing a migration.

**OOS (7 items):** Push notifications (FCM/APNs), local OS notifications, in-app image/PDF/video/audio viewer, light-mode QA, iOS full view/download, three-way diff, auto content merge.

**Output:** `/Users/juandroiddev/Documents/pl-coding/mentorship/Foldio/docs/acceptance-criteria/AC-W5-prime-conflicts-preview.md`

**Why:** P0 = data integrity, all three resolve flows end-to-end, Worker enqueue contract, security (no plaintext after enqueue). P1 = UX. P2 = recomposition performance.
