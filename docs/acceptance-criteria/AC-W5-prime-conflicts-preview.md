# Feature: W5' — Preview Pivot + Conflict Resolution UI
## Date: 2026-06-02
## Primary Specs:
- `docs/spec-sections/004-file-preview-spec.md` (SUPERSEDED — see deviation below)
- `docs/spec-sections/007-conflict-resolution-spec.md` §7.1–§7.4
## Related Specs:
- `docs/backend-api/10-conflict-resolution.md` (three resolve endpoints)
- `docs/spec-sections/014-reliability-spec.md` (upload survival, conflict re-upload path)
- `docs/spec-sections/015-security-spec.md` (decrypt-on-access, no plaintext on disk)
- `docs/spec-sections/016-data-durability-spec.md` (conflict durability)
- `docs/spec-sections/008-offline-access-spec.md` (offline view of cached files)
- `docs/design-cache/w5a-4-conflicts-tablet.md` (W5a-4 baseline — conflict row already shipped)
- Figma nodes: `1444:8111` (Sync section), `1475:8487` (D1 EditEdit + D2 DeletedElsewhere dialogs), `1578:8774` (edge cases)
## Plan File: `/Users/juandroiddev/.claude/plans/preview-its-delaegated-to-humble-peach.md`
## Issues Closed: #165, #172, #179

---

## Deviation Notice

`docs/spec-sections/004-file-preview-spec.md` is superseded by the delegated-preview pivot
(see `docs/deviations/004-preview-delegated.md`, to be created as part of this unit of work).
The in-app viewer acceptance criteria from §4.2–§4.3 are explicitly DROPPED in this unit.
See the "Explicitly Dropped Criteria" section below for the full list.

---

## Part A — Preview Pivot Acceptance Criteria

### Functional Requirements

- [ ] [AC-W5p-A-001] `ExternalEditor` interface gains two new methods: `suspend fun view(fileId, versionId, displayName, mimeType, plaintextSize): ViewLaunchResult` and `suspend fun download(fileId, versionId, displayName, mimeType, plaintextSize): DownloadLaunchResult` — without removing the existing `edit()` method — **P0** — plan §Part A / `composeApp/src/commonMain/.../externaledit/domain/ExternalEditor.kt`

- [ ] [AC-W5p-A-002] `ViewLaunchResult` enum contains at minimum `LAUNCHED`, `NO_APP`, `FAILED`; `DownloadLaunchResult` enum contains at minimum `LAUNCHED`, `FAILED` — **P0** — plan §Part A

- [ ] [AC-W5p-A-003] `AndroidExternalEditor.view()` fires `ACTION_VIEW` intent with the file's SAF document URI (same `FoldioDocumentsProvider` authority used by `edit()`), passes effective MIME type (with extension-derived fallback and `*/*` last-resort), and returns `LAUNCHED`, `NO_APP`, or `FAILED` exactly as the edit path does — **P0** — plan §Part A / `composeApp/src/androidMain/.../externaledit/domain/AndroidExternalEditor.kt`

- [ ] [AC-W5p-A-004] `AndroidExternalEditor.view()` grants only `FLAG_GRANT_READ_URI_PERMISSION` (not write); no version capture listener is attached — the intent is read-only with no upload-on-close side effect — **P0** — plan §Part A (read-only contract)

- [ ] [AC-W5p-A-005] `AndroidExternalEditor.download()` fires `ACTION_CREATE_DOCUMENT` (SAF save-as) with the target display name, copies the decrypted plaintext bytes to the user-selected destination URI, then deletes the temp plaintext file; returns `LAUNCHED` on picker open, `FAILED` on any exception — **P0** — plan §Part A / `AndroidExternalEditor.kt`

- [ ] [AC-W5p-A-006] `IosExternalEditor.view()` returns `FAILED` immediately (logs a warning), without crashing — matches the existing `IosExternalEditor.edit()` no-op pattern (ADR-020) — **P0** — `composeApp/src/iosMain/.../externaledit/domain/IosExternalEditor.kt`

- [ ] [AC-W5p-A-007] `IosExternalEditor.download()` returns `FAILED` immediately (logs a warning), without crashing — **P0** — `IosExternalEditor.kt`

- [ ] [AC-W5p-A-008] `FileVersionsViewModel.onRowClick()` no longer emits `FileVersionsEvent.OpenPreview`; instead it calls `externalEditor.view(fileId, version.id, version.displayName, version.mimeType, version.plaintextSize)` and maps the result to a snackbar (`NO_APP` → `view_no_app` string, `FAILED` → `view_failed` string, `LAUNCHED` → no UI event) — **P0** — closes #165 / `composeApp/src/commonMain/.../versioning/presentation/FileVersionsViewModel.kt` ~line 189–207

- [ ] [AC-W5p-A-009] `FileVersionsViewModel.onViewVersion()` delegates to the same `externalEditor.view()` path as `onRowClick()` (the two were already aliased; the pivot keeps that alias) — **P0** — `FileVersionsViewModel.kt`

- [ ] [AC-W5p-A-010] `FileVersionsViewModel.onDownloadVersion()` calls `externalEditor.download(fileId, version.id, version.displayName, version.mimeType, version.plaintextSize)` and maps `FAILED` → `download_failed` snackbar; no longer routes through the `OpenPreview` event — **P0** — closes #172 / `FileVersionsViewModel.kt` ~line 261–278

- [ ] [AC-W5p-A-011] `FileVersionsEvent.OpenPreview` is deleted from the sealed interface once all call sites are migrated; the nav graph stub that handled it is removed simultaneously — **P1** — `composeApp/src/commonMain/.../versioning/presentation/FileVersionsEvent.kt`

- [ ] [AC-W5p-A-012] `FileBrowserViewModel.onItemClick()` for `FileType.REGULAR` items calls `externalEditor.view(...)` instead of emitting `FileBrowserEvent.NavigateToFileDetail`; `FileType.FOLDER` taps continue to call `navigateToFolder()` unchanged — **P0** — closes #179 / `composeApp/src/commonMain/.../filemanagement/presentation/browser/FileBrowserViewModel.kt` ~line 1064–1071

- [ ] [AC-W5p-A-013] `HomeViewModel` (or the equivalent `OnItemClick` handler for files on the Home screen) calls `externalEditor.view()` for `FileType.REGULAR` taps; folder taps navigate to the browser as before — **P0** — closes #179 / `composeApp/src/commonMain/.../home/presentation/HomeViewModel.kt`

- [ ] [AC-W5p-A-014] `RecentsViewModel.onAction(RecentsAction.OnItemClick)` for `FileType.REGULAR` items calls `externalEditor.view()` instead of navigating; folder items are not present in Recents but if encountered the handler does nothing — **P0** — closes #179 / `composeApp/src/commonMain/.../filemanagement/presentation/recents/RecentsViewModel.kt`

- [ ] [AC-W5p-A-015] Cache-hit path: when the file's ciphertext is already in the local download cache, `view()` decrypts in-place via `FoldioDocumentsProvider` without issuing any network request; the platform file-chooser appears within 2 seconds on a mid-range device — **P0** — plan §Part A / spec-004 §4.3 "Offline preview" (carry-over criterion)

- [ ] [AC-W5p-A-016] Cache-miss path: when the ciphertext is NOT cached, the Android flow triggers download via the R5.4 `FileDecryptor` decrypt path before launching the `ACTION_VIEW` intent; the user sees a loading/progress indicator while the download is in flight — **P1** — plan §Part A

- [ ] [AC-W5p-A-017] Offline + cache-hit: tapping View on a previously-downloaded version while the device is offline opens the file without a network round-trip (cache hit, no 404) — **P0** — spec-008 §8.3 "Read-only offline access" (carry-over from 004-preview deviation)

- [ ] [AC-W5p-A-018] Offline + cache-miss: tapping View on a version whose ciphertext is NOT locally cached while offline surfaces a clear unavailable message (e.g., `view_offline_unavailable` snackbar) and does NOT attempt a network call that would silently fail — **P1** — spec-004 §4.3 "Offline preview" (carry-over criterion) / spec-008

- [ ] [AC-W5p-A-019] When no compatible viewer app is installed on Android, `view()` returns `NO_APP` and the screen displays a `no_app_to_view` snackbar — no crash, no silent failure — **P1** — spec-004 §4.3 "Unsupported file types" (carry-over criterion)

- [ ] [AC-W5p-A-020] The existing `FoldioDocumentsProvider` document-id format already encodes `versionId`; `view()` reuses this without any provider changes — verified by inspecting provider logic, no new column or path format needed — **P1** — plan §Part A (reused, no changes)

### Android-Specific

- [ ] [AC-W5p-A-AND-001] `ACTION_VIEW` intent includes `FLAG_ACTIVITY_NEW_TASK` so it can be launched from the non-Activity `context` fallback (same defensive fallback as `edit()`) — **P0** — `AndroidExternalEditor.kt`

- [ ] [AC-W5p-A-AND-002] `ACTION_CREATE_DOCUMENT` (download SAF) intent sets the initial display name via `EXTRA_TITLE` so the system picker pre-fills the filename — **P1** — `AndroidExternalEditor.kt`

- [ ] [AC-W5p-A-AND-003] After SAF save-as completes, the source temp plaintext file is deleted and no plaintext bytes remain in `filesDir` or `cacheDir` — **P0** — spec-015 §15.2 security / plan §Part A

### iOS-Specific

- [ ] [AC-W5p-A-IOS-001] On iOS, tapping View on a file surfaces a user-readable message (e.g., a snackbar mapped from `FAILED`) rather than silently doing nothing or crashing — **P1** — `IosExternalEditor.kt`

- [ ] [AC-W5p-A-IOS-002] On iOS, tapping Download on a past version surfaces the same user-readable fallback message — **P1** — `IosExternalEditor.kt`

### Tests

- [ ] [AC-W5p-A-T-001] `FileVersionsViewModelTest` has a test asserting that `OnRowClick` on a past version invokes `FakeExternalEditor.view()` and NOT `eventChannel.trySend(OpenPreview(...))` — **P0** — `composeApp/src/commonTest/.../versioning/presentation/FileVersionsViewModelTest.kt`

- [ ] [AC-W5p-A-T-002] `FileVersionsViewModelTest` has a test asserting that `OnDownloadVersion` invokes `FakeExternalEditor.download()` — **P0**

- [ ] [AC-W5p-A-T-003] `FileBrowserViewModelTest` (or equivalent) has a test asserting that `OnItemClick(regularFile)` invokes `FakeExternalEditor.view()` and `OnItemClick(folder)` navigates as before — **P0**

---

### Explicitly Dropped Criteria from `004-file-preview-spec.md`

The following acceptance items from §4.3 are DROP/SUPERSEDED by the delegated-preview pivot.
They MUST appear in `docs/deviations/004-preview-delegated.md` as dropped.
An audit finding against these items should be resolved as "out-of-scope per deviation" not a failure.

- [DROPPED] Tapping a JPEG, PNG, or WebP file opens a full-screen image viewer WITHIN the app
- [DROPPED] The user can pinch to zoom in and out on the image (in-app)
- [DROPPED] Tapping a PDF opens a viewer WITHIN the app
- [DROPPED] The user can scroll through all pages of a multi-page PDF (in-app pager)
- [DROPPED] Tapping a video file plays it WITHIN the app
- [DROPPED] The user has access to play, pause, and seek controls (in-app video player)
- [DROPPED] Tapping an audio file plays it WITHIN the app
- [DROPPED] The user can play, pause, and seek through the audio track (in-app audio player)
- [DROPPED] The track duration is displayed (in-app audio playback duration)

The following criteria from §4.3 CARRY OVER (restated as AC-W5p-A-015, A-017, A-018, A-019 above):
- "A previously downloaded and cached file opens in preview while the device is offline" → AC-W5p-A-017
- "A file that has not been cached shows a clear unavailable state while offline" → AC-W5p-A-018
- "Tapping an unsupported file type on a device with a compatible external app offers to open it" → AC-W5p-A-003, A-004
- "Confirming the prompt opens the file in the external app" → AC-W5p-A-003
- "Tapping an unsupported file type when no compatible app is installed shows a clear explanatory message" → AC-W5p-A-019

---

## Part B — Conflict Resolution UI Acceptance Criteria

### Functional Requirements — Deep-link / Entry Point

- [ ] [AC-W5p-B-001] `SyncAction.OnConflictClick(fileId)` is no longer a no-op; the `SyncViewModel` handler emits `SyncEvent.OpenConflictResolution(fileId)` which the `SyncScreen` observer wires to the `ConflictResolutionDialog` modal nav route — **P0** — `composeApp/src/commonMain/.../sync/presentation/SyncViewModel.kt` + `SyncEvent.kt`

- [ ] [AC-W5p-B-002] `SyncEvent` gains a new `data class OpenConflictResolution(val fileId: String)` entry; the existing `ShowError` entry is unchanged — **P0** — `SyncEvent.kt`

- [ ] [AC-W5p-B-003] Tapping a Conflicts-section row in the Sync screen opens the `ConflictResolutionDialog` as a modal (overlay dialog, `DialogProperties()`); it does NOT navigate away from the Sync tab — **P0** — Figma `1475:8487` / plan §Part B §5

- [ ] [AC-W5p-B-004] The Conflicts chip filter in the Sync screen (`1444:8111`) also triggers the same `OnConflictClick` → `OpenConflictResolution` flow when a row inside the filtered view is tapped — **P1** — Figma `1444:8111` / plan §Part B §5

### Functional Requirements — Dialog Variant Selection

- [ ] [AC-W5p-B-005] When `ConflictRecord.theirsVersionId` is non-null (both versions present), `ConflictResolutionDialog` renders the D1 "EditEdit" variant (three CTAs: Keep Mine, Keep Both, Use Server) — **P0** — Figma `1475:8487` / plan §Part B §4 / `composeApp/src/commonMain/.../conflicts/presentation/ConflictResolutionDialog.kt`

- [ ] [AC-W5p-B-006] When `ConflictRecord.theirsVersionId` is null (deleted-elsewhere scenario), `ConflictResolutionDialog` renders the D2 "DeletedElsewhere" variant (two CTAs: Discard, Save as new) — **P0** — Figma `1475:8487` / plan §Part B §4

- [ ] [AC-W5p-B-007] [RESOLVED 2026-06-02] `ConflictRecord` gains a detection-kind discriminator to distinguish D1 (EditEdit, both versions exist) from D2 (DeletedElsewhere, only mine exists). Two acceptable shapes — Phase 3 shared-dev picks: **Option A (preferred):** sealed `ConflictRecord.Detection` with `EditEdit(theirsVersionId: String)` and `DeletedElsewhere` variants — exhaustive `when` in the dialog. **Option B:** make `theirsVersionId: String?` nullable. Either way, `ConflictEntity` mirrors the change and Room v9→v10 migration ships for this conflicts-table alter ONLY (NOT for `pending_uploads`). — **P0** — `composeApp/src/commonMain/.../conflicts/domain/ConflictRecord.kt` + `.../data/database/ConflictEntity.kt` + new `Migration_9_10.kt`

- [ ] [AC-W5p-B-007a] D2 DeletedElsewhere `ConflictRecord` is synthesized client-side (Path X — SSE-driven). When `SyncEventDispatcher` receives a `FILE_DELETED` SSE event AND `pendingUploadDao.findByFileId(event.fileId)` returns a row with `baseVersionId != null` (i.e., a pending or failed update-upload exists for that fileId), dispatcher calls `conflictRepository.upsertConflict(...)` with `Detection.DeletedElsewhere`, `mineVersionId` from the pending row, `mineDeviceName` from the local device, and `mineSizeBytes` from the pending row. **P0** — `composeApp/src/commonMain/.../sync/data/SyncEventDispatcher.kt`

### Functional Requirements — D1 EditEdit Dialog Content

- [ ] [AC-W5p-B-008] D1 dialog renders exactly two `FoldioVersionCell` composables: one for "Your version" (mine) and one for "Server version" (theirs) — **P0** — Figma `1475:8487` / plan §Part B §3

- [ ] [AC-W5p-B-009] Each `FoldioVersionCell` displays: device icon (smartphone or laptop glyph based on device type), device name (`mineDeviceName` / `theirsDeviceName` from `ConflictRecord`), modification timestamp formatted as a relative or absolute date, and file size in human-readable form (`mineSizeBytes` / `theirsSizeBytes`) — **P1** — Figma `1475:8487` / plan §Part B §3

- [ ] [AC-W5p-B-010] D1 dialog has three action buttons in this order (left to right or top to bottom per Figma): "Keep Mine" (secondary), "Keep Both" (secondary), "Use Server" (primary, visually distinguished with `FoldioButton` primary style) — **P0** — Figma `1475:8487`

- [ ] [AC-W5p-B-011] D1 loading state: while any resolution API call is in flight, all three buttons are disabled and a loading indicator is shown; the dialog cannot be dismissed by tapping the scrim while loading — **P1** — plan §Part B §4

### Functional Requirements — D2 DeletedElsewhere Dialog Content

- [ ] [AC-W5p-B-012] D2 dialog renders exactly one `FoldioVersionCell` (the local/mine version only) — **P0** — Figma `1475:8487` / plan §Part B §4

- [ ] [AC-W5p-B-013] D2 dialog has two action buttons: "Discard" (secondary/destructive) and "Save as new" (primary) — **P0** — Figma `1475:8487`

### Functional Requirements — FoldioVersionCell DS Atom

- [ ] [AC-W5p-B-014] `FoldioVersionCell` is a new stateless DS composable at `composeApp/src/commonMain/.../core/designsystem/components/FoldioVersionCell.kt` accepting: `variant: VersionCellVariant` (YOUR_VERSION / SERVER_VERSION), `deviceName: String`, `timestamp: String`, `sizeFormatted: String`, `deviceIcon: ImageVector`, `modifier: Modifier` — **P1** — plan §Part B §3

- [ ] [AC-W5p-B-015] `FoldioVersionCell` ships a `@PreviewTest`-annotated Compose preview AND a screenshot golden per the DS preview mandate (`feedback_ds_component_previews_mandatory`) — **P1** — `FoldioVersionCell.kt`

### Functional Requirements — API Service

- [ ] [AC-W5p-B-016] `ConflictApiService` is created at `composeApp/src/commonMain/.../conflicts/data/ConflictApiService.kt` with three suspend methods: `keepMine(fileId, baseVersionId, mineVersionId)`, `keepTheirs(fileId, baseVersionId)`, `keepBoth(fileId, baseVersionId, sourceVersionId)` — **P0** — `docs/backend-api/10-conflict-resolution.md`

- [ ] [AC-W5p-B-017] `ConflictApiService.keepMine()` calls `POST /api/v1/files/{fileId}/versions/resolve/keep-mine` with body `{ baseVersionId, mineVersionId }` and returns `ResolutionAcceptedDto` on 200 or maps 409 `FILE_VERSION_CONFLICT` to a typed error — **P0** — `docs/backend-api/10-conflict-resolution.md §KEEP_MINE`

- [ ] [AC-W5p-B-018] `ConflictApiService.keepTheirs()` calls `POST .../resolve/keep-theirs` with body `{ baseVersionId }` and returns `ResolutionAcceptedDto` on 200 or maps 409 to a typed error — **P0** — `docs/backend-api/10-conflict-resolution.md §KEEP_THEIRS`

- [ ] [AC-W5p-B-019] `ConflictApiService.keepBoth()` calls `POST .../resolve/keep-both` with body `{ baseVersionId, sourceVersionId }` and returns `KeepBothCoordinationDto` (containing `keepBothToken` and `suggestedFileName`) on 200; maps 409 and 400 `KEEP_BOTH_TOKEN_INVALID` to typed errors — **P0** — `docs/backend-api/10-conflict-resolution.md §KEEP_BOTH`

- [ ] [AC-W5p-B-020] MockEngine fixture test `ConflictApiServiceDtoTest.kt` asserts that the literal JSON examples from `docs/backend-api/10-conflict-resolution.md` deserialize cleanly into each DTO without `JsonConvertException` (per `feedback_wire_dto_drift_needs_mockengine_fixtures`) — **P0** — `composeApp/src/commonTest/.../conflicts/data/ConflictApiServiceDtoTest.kt`

### Functional Requirements — Keep Mine Flow

- [ ] [AC-W5p-B-021] `ConflictRepository.keepMine(fileId, mineVersionId, baseVersionId)` is added; it calls `ConflictApiService.keepMine()`, returns `Result.Success(Unit)` on 200, and returns a typed `ConflictError` on 409 / 404 — **P0** — `composeApp/src/commonMain/.../conflicts/domain/ConflictRepository.kt` + `ConflictRepositoryImpl.kt`

- [ ] [AC-W5p-B-022] Tapping "Keep Mine" in D1: calls `keepMine`, on success dismisses the dialog and emits a `ShowSnackbar(Kind=SUCCESS, "Conflict resolved — keeping your version")` event — **P0** — plan §Part B §4 / spec-007 §7.3

- [ ] [AC-W5p-B-023] After "Keep Mine" succeeds: the SSE `FILE_VERSION_CONFLICT_RESOLVED` (kind=KEEP_MINE) event causes `SyncEventDispatcher` to call `ConflictRepository.deleteConflict(fileId)`, removing the row from the Sync screen without a page reload — **P0** — spec-007 §7.3 / `docs/backend-api/10-conflict-resolution.md §KEEP_MINE Semantics`

- [ ] [AC-W5p-B-024] "Keep Mine" on a 409 stale-base error: dialog remains open, displays a typed error snackbar (e.g., `conflict_stale_retry`) and does NOT dismiss — **P1** — `docs/backend-api/10-conflict-resolution.md §KEEP_MINE Errors`

### Functional Requirements — Use Server (Keep Theirs) Flow

- [ ] [AC-W5p-B-025] `ConflictRepository.keepTheirs(fileId, baseVersionId)` is added; calls `ConflictApiService.keepTheirs()`, returns `Result.Success(Unit)` on 200 — **P0** — `ConflictRepository.kt` + `ConflictRepositoryImpl.kt`

- [ ] [AC-W5p-B-026] Tapping "Use Server" in D1: calls `keepTheirs`, on success dismisses the dialog and emits a `ShowSnackbar(Kind=SUCCESS, "Conflict resolved — server version kept")` event — **P0** — spec-007 §7.3 / Figma `1475:8487`

- [ ] [AC-W5p-B-027] After "Use Server" succeeds: the SSE `FILE_VERSION_CONFLICT_RESOLVED` (kind=KEEP_THEIRS) event causes the conflict row to clear from the Sync screen — **P0** — `docs/backend-api/10-conflict-resolution.md §KEEP_THEIRS Semantics`

### Functional Requirements — Keep Both Flow

- [ ] [AC-W5p-B-028] `ConflictRepository.keepBoth(fileId, mineVersionId, baseVersionId)` is added; it: (a) calls `ConflictApiService.keepBoth()` → receives `keepBothToken` + `suggestedFileName`; (b) resolves the local plaintext handle for the "mine" version via cache-hit (`DownloadCacheStore`) or cache-miss R5.4 decrypt path; (c) calls `UploadRepository.upload(source, parentId, baseVersionId=null, keepBothToken=token, existingFileId=null)` which persists `PendingUploadEntity` and calls `BackgroundUploadScheduler.enqueueUpload(uploadId)`; (d) returns `Result.Success(Unit)` as soon as the upload is enqueued — **P0** — plan §Part B §2 / `ConflictRepositoryImpl.kt`

- [ ] [AC-W5p-B-029] Tapping "Keep Both" in D1: calls `keepBoth`, and once the upload is enqueued the dialog dismisses immediately; NO bespoke progress UI is shown inside the dialog — **P0** — plan §Part B §4 / §2 (enqueue-and-return contract)

- [ ] [AC-W5p-B-030] The re-upload from Keep Both appears in the Sync screen's Transferring section via the standard `UploadProgressObserver` / WorkInfo flow, identical to any other upload, with no special-case UI — **P0** — plan §Part B §2 §d / spec-014 reliability

- [ ] [AC-W5p-B-031] The `keepBothToken` value is passed to `UploadRepository.upload()` via the `keepBothToken` parameter, which forwards it to `POST /uploads/initiate` in `InitiateUploadRequest`; it is also persisted on `PendingUploadEntity.keepBothToken` so the Worker can re-issue it on session-expired reinitiation — **P0** — `UploadRepository.kt` (existing `keepBothToken` param) / `PendingUploadEntity.kt` (existing `keepBothToken` column)

- [ ] [AC-W5p-B-032] [RESOLVED 2026-06-02] No `pending_uploads` migration ships in this PR. `keepBothToken TEXT` already exists as a nullable column on `PendingUploadEntity` (added by `Migration_3_4.kt` at DB v3→v4; current DB is v9). The plan's claim of a "v9→v10 migration for keepBothToken" was incorrect and has been struck from the plan file. The only Room migration in this PR is `Migration_9_10` for the `ConflictRecord.Detection` discriminator on the `conflicts` table (see AC-W5p-B-007).

- [ ] [AC-W5p-B-033] After Keep Both upload completes on the server, the SSE emits `FILE_VERSION_CONFLICT_RESOLVED` with `kind=KEEP_BOTH, keepBothState=PENDING` then `FINALIZED`; `SyncEventDispatcher.handleConflictResolved()` clears the conflict row from Room on `FINALIZED` — **P0** — `docs/backend-api/10-conflict-resolution.md §KEEP_BOTH SSE fan-out` / existing `SyncEventDispatcher`

- [ ] [AC-W5p-B-034] On Keep Both FINALIZED, the new file created by the server (`newFileId` in SSE payload) appears in the file list on all devices via the standard `ITEM_CREATED` SSE event; no client-specific display code is needed for the new file — **P0** — `docs/backend-api/10-conflict-resolution.md §KEEP_BOTH Semantics`

- [ ] [AC-W5p-B-035] Keep Both re-upload uses the `suggestedFileName` from `KeepBothCoordinationDto` as the `displayName` parameter to `upload()`, producing the server-designated name (e.g. `"report (2).pdf"`) — **P1** — `docs/backend-api/10-conflict-resolution.md §KEEP_BOTH Response`

- [ ] [AC-W5p-B-036] Keep Both re-upload survives app kill: if the app is killed after `enqueueUpload()` returns but before the upload completes, the Worker re-runs on relaunch and completes the upload with the same `keepBothToken` (persisted on `PendingUploadEntity`) — **P0** — spec-014 reliability / `PendingUploadEntity.keepBothToken`

- [ ] [AC-W5p-B-037] Single-use token enforcement: after a Keep Both upload session is successfully initiated (token consumed), a second `POST /uploads/initiate` with the same token returns `400 KEEP_BOTH_TOKEN_INVALID`; the client surfaces a typed error snackbar (e.g., `keep_both_token_invalid`) — **P0** — `docs/backend-api/10-conflict-resolution.md §KEEP_BOTH Errors`

### Functional Requirements — Save as New Flow (D2)

- [ ] [AC-W5p-B-038] [REVISED 2026-06-02] "Save as new" in D2 is **client-side only — no server conflict-resolve endpoint** (the file is deleted server-side; `/resolve/keep-both` would return 404 FILE_NOT_FOUND per `10-conflict-resolution.md:235`). Calls `ConflictRepository.saveAsNew(fileId)` which: (a) reads the pending upload row + cached plaintext via `pendingUploadDao.findByFileId(fileId)` and `DownloadCacheStore`/`ExternalEditCoordinator`, (b) cancels/deletes the now-stale pending update-upload row, (c) enqueues a **brand-new upload** (no `baseVersionId`, no `keepBothToken`, display name `"{original} (recovered)"`) into the parent folder via `BackgroundUploadScheduler.enqueueUpload(...)` — same Worker pipeline as any other upload. After enqueue, delete the conflict row. — **P0** — plan §Part B §"D2 trigger — SSE-driven" / spec-007 §7.3

- [ ] [AC-W5p-B-039] [REVISED 2026-06-02] "Discard" in D2 is **client-side only — no server call**. Calls `ConflictRepository.discardLocal(fileId)` which: (a) cancels the pending update-upload via `BackgroundUploadScheduler.cancel(uploadId)` if it's in-flight, (b) deletes the `PendingUploadEntity` row, (c) wipes the cached plaintext for that fileId from `DownloadCacheStore`/`ExternalEditCoordinator`, (d) deletes the conflict row. Dismisses dialog + emits success snackbar "Local changes discarded". — **P0** — spec-007 §7.3 / plan §Part B §"D2 trigger — SSE-driven"

### Functional Requirements — ConflictResolutionViewModel

- [ ] [AC-W5p-B-040] `ConflictResolutionViewModel` is created at `composeApp/src/commonMain/.../conflicts/presentation/ConflictResolutionViewModel.kt`; it accepts a `fileId: String` constructor parameter, loads `ConflictRecord` from `ConflictRepository.observeConflicts().first { it.fileId == fileId }` on `onStart`, and exposes `ConflictResolutionState` — **P0** — plan §Part B §4

- [ ] [AC-W5p-B-041] `ConflictResolutionViewModel` handles actions: `OnKeepMine`, `OnKeepTheirs`, `OnKeepBoth` (also maps to D2's Discard and Save-as-new); each sets `state.isLoading = true` before the API call and `false` after — **P0** — plan §Part B §4

- [ ] [AC-W5p-B-042] On resolution success (any method), `ConflictResolutionViewModel` emits a one-shot `ConflictResolutionEvent.DismissWithSuccess(message)` event collected by the dialog host — **P0** — `kmp-observe-events` pattern

- [ ] [AC-W5p-B-043] On resolution failure, `ConflictResolutionViewModel` emits `ConflictResolutionEvent.ShowError(UiText)` without dismissing the dialog — **P0**

### Functional Requirements — Navigation

- [ ] [AC-W5p-B-044] The nav graph registers `ConflictResolutionDialog` as a modal dialog route accepting `fileId: String`; the route is triggered by `SyncEvent.OpenConflictResolution` in the `SyncRoute` — **P0** — `kmp-navigation` skill / plan §Part B §5

- [ ] [AC-W5p-B-045] `ConflictsModule.kt` wires `ConflictApiService` as a Koin `single` and `ConflictResolutionViewModel` with the `viewModel { }` factory — **P0** — `composeApp/src/commonMain/.../conflicts/di/ConflictsModule.kt`

### Functional Requirements — Sync Screen State

- [ ] [AC-W5p-B-046] After any resolution method clears the last conflict, `SyncState.conflictsCount` drops to 0 and the "Conflicts (N)" chip attention dot disappears within one Room observation cycle (no stuck state) — **P0** — spec-007 §7.3 / `composeApp/src/commonMain/.../sync/presentation/SyncState.kt`

- [ ] [AC-W5p-B-047] Inline warning banner on the Sync screen header: when `SyncState.conflictsCount > 0`, the existing `FoldioInlineCard` Warning variant is bound and visible; when `conflictsCount == 0` it is hidden — **P1** — Figma `1578:8774` / plan §Part B §6

### Functional Requirements — In-App Conflict-Detected Snackbar

- [ ] [AC-W5p-B-048] When the app is foregrounded and a `FILE_VERSION_CONFLICT_DETECTED` SSE event arrives, a `FoldioSnackbar` with `Kind=WARNING` and a "Resolve" action button is displayed in the Sync screen; tapping "Resolve" routes to `OnConflictClick(fileId)` — **P1** — Figma `1578:8774` (row 3, foreground notification) / plan §Part B §6

- [ ] [AC-W5p-B-049] No system notification (`NotificationManager.notify` / `UNUserNotificationCenter`) is called for conflict detection in v1 — the `FoldioSnackbar` is the only surface — **P0** — plan §Part B §6 / Out-of-scope ruling

### Cross-Cutting: Reliability

- [ ] [REL-001] Conflict row + chip persist in Room across app kill and restart; the Sync screen shows the same unresolved conflicts after a cold start — **P0** — spec-014 §14.2 / plan §Verification §4

- [ ] [REL-002] Keep Both re-upload survives process death and device restart (same guarantees as any other Worker-driven upload per spec-014 §14.3) — **P0** — spec-014 §14.3 / plan §Part B §2

- [ ] [REL-003] If the SSE connection drops during a resolution API call, the resolution outcome is confirmed on reconnect via the `FILE_VERSION_CONFLICT_RESOLVED` event backlog — **P1** — spec-014 / existing SSE retry logic

### Cross-Cutting: Security

- [ ] [SEC-001] The "mine" plaintext for Keep Both is decrypted only into an app-private no-backup temp file; it is deleted immediately after encryption to the upload cipher blob — no plaintext bytes remain accessible after the upload enqueue — **P0** — spec-015 §15.2 / ADR-020 pattern

- [ ] [SEC-002] `keepBothToken` is treated as an opaque secret: it is stored in `PendingUploadEntity` (SQLCipher-encrypted DB), never logged, and never exposed in any UI state — **P0** — spec-015 §15.2

- [ ] [SEC-003] All three resolve API calls are authenticated (Bearer token); a 401 response triggers the standard token-refresh path before retry — **P0** — spec-015 §15.3 / `docs/backend-api/10-conflict-resolution.md §Auth`

### Cross-Cutting: Offline

- [ ] [OFF-001] Tapping a conflict row while offline opens the `ConflictResolutionDialog` in a disabled state (buttons disabled) with an offline explanation banner — the dialog is never silently skipped — **P1** — spec-008 §8.2 (write actions blocked offline)

- [ ] [OFF-002] The conflict row and chip remain visible while offline (data comes from Room, not the network) — **P0** — spec-008 §8.2

### Cross-Cutting: Performance

- [ ] [PERF-001] The `ConflictResolutionDialog` opens within 300 ms of the conflict row tap (state is loaded from Room, not a network round-trip, at open time) — **P1** — spec-013 §13.2

- [ ] [PERF-002] `FoldioVersionCell` composables do not trigger recomposition for siblings when only one cell's data changes — verified by the Compose preview not reporting avoidable recompositions — **P2** — spec-013 §13.2

### Cross-Cutting: Data Durability

- [ ] [DUR-001] "Keep Mine" and "Use Server" never discard the losing version from server history; the losing `FileVersion` row remains accessible via `GET /content-items/{id}/versions` — **P0** — spec-016 §16.2 / `docs/backend-api/10-conflict-resolution.md §KEEP_THEIRS Semantics`

- [ ] [DUR-002] After any resolution choice (Keep Mine, Keep Theirs, Keep Both, Save as new, Discard), at least one full copy of the file is independently accessible and downloadable — **P0** — spec-016 §16.2 / §16.3 "Conflict durability"

- [ ] [DUR-003] No resolution choice produces a state where neither copy can be recovered — **P0** — spec-016 §16.3

### Tests

- [ ] [AC-W5p-B-T-001] `ConflictResolutionViewModelTest` covers: (a) Keep Mine success → emits DismissWithSuccess, (b) Keep Theirs success → emits DismissWithSuccess, (c) Keep Both success → calls `FakeUploadRepository.upload()` with non-null `keepBothToken`, emits DismissWithSuccess, (d) any API error → emits ShowError without dismissing — **P0** — `composeApp/src/commonTest/.../conflicts/presentation/ConflictResolutionViewModelTest.kt`

- [ ] [AC-W5p-B-T-002] `ConflictApiServiceDtoTest` has MockEngine fixtures asserting literal JSON from `docs/backend-api/10-conflict-resolution.md` parses to: `ResolutionAcceptedDto` (keep-mine + keep-theirs), `KeepBothCoordinationDto`, `409 ConflictDetectedPayload` — **P0** — `composeApp/src/commonTest/.../conflicts/data/ConflictApiServiceDtoTest.kt`

- [ ] [AC-W5p-B-T-003] Compose screenshot golden exists for `FoldioVersionCell` in both YOUR_VERSION and SERVER_VERSION variants (dark mode) — **P1**

- [ ] [AC-W5p-B-T-004] Compose screenshot golden exists for `ConflictResolutionDialog` D1 (EditEdit) and D2 (DeletedElsewhere) variants — **P1**

- [ ] [AC-W5p-B-T-005] `./gradlew :composeApp:assembleDebug` passes with no compile errors — **P0**

- [ ] [AC-W5p-B-T-006] `./gradlew :composeApp:compileTestKotlinIosSimulatorArm64` passes (KMP test-klib compile per memory rule on test-infra) — **P0**

---

## Out-of-Scope Section

The following items are explicitly excluded from this unit of work:

1. **Push notifications (FCM/APNs scaffolding)** — Figma node `1578:8774` row 4 (push conflict-detected component `1556:8825`) is deferred. No FCM/APNs service or device token registration. Entry to be created: `docs/pending/figma-impl-gaps.md` → `conflict-push-notifications`.

2. **Local OS notifications** — `NotificationManager.notify()` (Android) and `UNUserNotificationCenter` (iOS) are out of scope for v1 conflict surfacing. The foreground `FoldioSnackbar` (AC-W5p-B-048) is the only surface.

3. **In-app pixel-perfect rendering of images / PDFs / video / audio** — replaced by `ExternalEditor.view()` delegation. Dropped criteria listed above.

4. **Light-mode visual QA** on conflict dialogs or the preview pivot — dark-only this iteration per `feedback_dark_only_this_iteration`.

5. **iOS implementation of `view()` / `download()`** — returns `FAILED` stub (AC-W5p-A-006, A-007). A full iOS File Provider extension is tracked as future work (ADR-020 Consequences).

6. **Three-way diff view** for conflicting file content — explicitly out of scope per spec-007 §7.1.

7. **Automatic content merging** for any file type — explicitly out of scope per spec-007 §7.1.

---

## Cross-Reference — Issues Closed

| Issue | Closed By |
|---|---|
| #165 — View past version (FileVersionsScreen) | AC-W5p-A-008, A-009 |
| #172 — Download past version (FileVersionsScreen) | AC-W5p-A-010 |
| #179 — Single-tap on file → view, not navigate | AC-W5p-A-012, A-013, A-014 |

---

## Summary Statistics

- **Part A total:** 20 ACs + 3 Android-specific + 2 iOS-specific + 3 test ACs = 28 items
- **Part B total:** 46 ACs (functional + cross-cutting + test) items (added AC-W5p-B-007a for the D2 SSE-trigger; AC-W5p-B-038/-039 revised to client-side-only after D2 scope decision)
- **Grand total: 74 ACs**
- P0: 41 | P1: 25 | P2: 1 | [AMBIGUOUS]: 0 (both resolved 2026-06-02 — see AC-W5p-B-007 + AC-W5p-B-032)

## Scope decisions (2026-06-02)

1. **No `pending_uploads` migration** — `keepBothToken` already exists at DB v9. Only `Migration_9_10` ships, for the `conflicts` table's detection-kind discriminator.
2. **D2 DeletedElsewhere is SSE-driven (Path X)** — synthesized client-side at `SyncEventDispatcher` when `FILE_DELETED` arrives for a fileId that has a pending update-upload. D2 actions (Discard / Save as new) are purely client-side; no `/resolve/*` endpoint calls (the file is gone server-side; those would 404).
3. **D2 EditEdit dialog (D1) uses the 3 server endpoints** as originally planned — `keep-mine`, `keep-theirs`, `keep-both` per `docs/backend-api/10-conflict-resolution.md`.
