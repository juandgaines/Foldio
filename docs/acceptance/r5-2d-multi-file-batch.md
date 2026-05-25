# Feature: R5.2d — Multi-file selection + batch upload
## Primary Spec: docs/decisions/011-worker-accessible-master-key.md (ADR-011)
## Related Specs:
- docs/spec-sections/003-upload-download-spec.md §3.2–3.3 (upload pipeline)
- docs/spec-sections/014-reliability-spec.md (uploads survive process death)
- docs/spec-sections/015-security-spec.md (at-rest encryption, no plaintext leak on logout)
- docs/spec-sections/016-data-durability-spec.md (PendingUploadEntity durability)
- docs/spec-sections/008-offline-access-spec.md (uploads blocked offline)
- docs/spec-sections/013-performance-spec.md (jank-free, UI never blocks)
- docs/decisions/013-persistent-temp-cipher-store.md (file-backed cipher store, each uploadId)
- docs/decisions/014-ios-26-bg-continued-processing-task.md (IosUploadTerminalEventBus replay=0)

---

## Acceptance Criteria

### Section 1 — `PickResult` extension: `PickedBatch` + `BatchTooLarge`

- [ ] [AC-R5-2d-001] [FUNCTIONAL] `PickResult.PickedBatch(files: List<PickedFile>)` is added to the sealed interface in `FilePicker.kt` in commonMain; the existing `PickResult.Picked`, `PickResult.Cancelled`, and `PickResult.Unreadable` variants are left untouched so all R5.2a single-file callers continue to compile without changes. — plan §R5.2d Deliverables; `FilePicker.kt:34`

- [ ] [AC-R5-2d-002] [FUNCTIONAL] `PickResult.BatchTooLarge(picked: Int, max: Int)` is added to the same sealed interface; it carries the number of files the user actually selected and the configured cap so the UI can display a precise error message such as "Selected 51 files — maximum is 50." — plan §R5.2d Deliverables

- [ ] [AC-R5-2d-003] [INFRA] The constant `MAX_BATCH_FILES = 50` is declared in a shared location accessible to both Android and iOS actuals (e.g., a `FilePicker` companion object or a top-level constant in the `filepicker` package in commonMain) so both platforms enforce the same cap from a single source of truth. — plan §R5.2d Deliverables

- [ ] [AC-R5-2d-004] [FUNCTIONAL] A unit test in `commonTest` verifies that all four `PickResult` variants (`Picked`, `PickedBatch`, `Cancelled`, `Unreadable`, `BatchTooLarge`) are exhaustively handled in a `when` expression without an `else` branch — confirms no variant silently falls through after future additions. — plan §R5.2d Tests

---

### Section 2 — `rememberMultiFilePickerLauncher` composable

- [ ] [AC-R5-2d-005] [INFRA] A new composable `rememberMultiFilePickerLauncher(onResult: (PickResult) -> Unit): FilePickerLauncher` is declared in commonMain (alongside the existing `rememberFilePickerLauncher`). It must be an `@Composable` `expect` function so each platform provides the multi-file picker implementation. — plan §R5.2d Deliverables; `FilePicker.kt:67`

- [ ] [AC-R5-2d-006] [FUNCTIONAL] The existing `rememberFilePickerLauncher` composable is NOT modified; single-file callers in `FileBrowserScreen` continue to call the original launcher unchanged. Multi-file support is an additive parallel path. — plan §R5.2d Deliverables

- [ ] [AC-R5-2d-007] [FUNCTIONAL] `rememberMultiFilePickerLauncher` does not hold upload results in local `remember` state; all state lives in the ViewModel. The composable only registers the platform picker and delivers results via the `onResult` callback. — AC-R5-2a-009 shape; CLAUDE.md §feedback_no_remember_in_ds_components

---

### Section 3 — Android `actual`: `OpenMultipleDocuments`

- [ ] [AC-R5-2d-008] [INFRA] The Android `actual` for `rememberMultiFilePickerLauncher` wraps `ActivityResultContracts.OpenMultipleDocuments` configured with `arrayOf("*/*")` (all MIME types). It does NOT use `PickVisualMedia` or `OpenDocument`. — plan §R5.2d Android actual

- [ ] [AC-R5-2d-009] [FUNCTIONAL] For each URI in the returned `List<Uri>`, the Android actual resolves `OpenableColumns.SIZE`, `OpenableColumns.DISPLAY_NAME`, and `ContentResolver.getType(uri)` into a `PickedFile`. Missing column values produce deterministic fallbacks (`displayName = "unknown"`, `mimeType = "application/octet-stream"`). — plan §R5.2d Android actual; AC-R5-2a-005 shape

- [ ] [AC-R5-2d-010] [FUNCTIONAL] For each URI, `takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)` is attempted in its own `runCatching` block. A `SecurityException` from a Photo Picker URI (Android 13+ behavior) does NOT propagate to the caller and does NOT cause the entire batch pick to fail — only the failed grant is silently skipped. — feedback_saf_photo_picker_persistable_grants; plan §R5.2d Android actual; AC-R5-2c per SAF quirk

- [ ] [AC-R5-2d-011] [FUNCTIONAL] If the number of resolved URIs exceeds `MAX_BATCH_FILES`, the Android actual returns `PickResult.BatchTooLarge(picked = uris.size, max = MAX_BATCH_FILES)` immediately, without resolving metadata for any URI beyond the cap. — plan §R5.2d Deliverables

- [ ] [AC-R5-2d-012] [FUNCTIONAL] If the user dismisses the OS picker without selecting files, the Android actual returns `PickResult.Cancelled`. No `PickedBatch` with an empty list is returned — the empty result is treated as cancellation. — plan §R5.2d Tests; AC-R5-2a-007 shape

---

### Section 4 — iOS `actual`: `allowsMultipleSelection = true`

- [ ] [AC-R5-2d-013] [INFRA] The iOS `actual` for `rememberMultiFilePickerLauncher` creates a `UIDocumentPickerViewController` with `UTType.item` and sets `allowsMultipleSelection = true`. The existing single-file picker (used by `rememberFilePickerLauncher`) retains `allowsMultipleSelection = false`. — plan §R5.2d iOS actual

- [ ] [AC-R5-2d-014] [FUNCTIONAL] The delegate method `documentPicker(_:didPickDocumentsAtURLs:)` iterates all returned URLs. Each URL's metadata (`plaintextSize` from `NSFileManager.defaultManager.attributesOfItemAtPath`, `displayName` from `NSURL.lastPathComponent`) is resolved independently. — plan §R5.2d iOS actual

- [ ] [AC-R5-2d-015] [FUNCTIONAL] `url.startAccessingSecurityScopedResource()` is called before metadata resolution for each URL; `url.stopAccessingSecurityScopedResource()` is called after each individual file's metadata is resolved (not once for the batch). A single file failing to start security-scoped access is skipped via `continue`; it does NOT abort metadata resolution for subsequent files. — plan §R5.2d iOS actual; feedback_ios_build_hygiene

- [ ] [AC-R5-2d-016] [FUNCTIONAL] If the number of returned URLs exceeds `MAX_BATCH_FILES`, the iOS actual returns `PickResult.BatchTooLarge(picked = urls.size, max = MAX_BATCH_FILES)` before resolving metadata for any URL. Security-scoped resource access is never started for the over-cap case. — plan §R5.2d iOS actual

- [ ] [AC-R5-2d-017] [FUNCTIONAL] If the delegate fires with zero URLs (user dismisses the picker), the iOS actual returns `PickResult.Cancelled`, not `PickResult.PickedBatch(emptyList())`. — plan §R5.2d iOS actual; AC-R5-2a-007 shape

---

### Section 5 — `UploadRepository.uploadBatch`

- [ ] [AC-R5-2d-018] [FUNCTIONAL] `UploadRepository` interface gains `suspend fun uploadBatch(sources: List<SourceFile>, parentId: String?): Result<List<String>, UploadError>` returning upload IDs in the same order as the input `sources` list. — plan §R5.2d Deliverables

- [ ] [AC-R5-2d-019] [FUNCTIONAL] `UploadRepositoryImpl.uploadBatch` persists a separate `PendingUploadEntity` row for each source and enqueues a separate Worker via `BackgroundUploadScheduler.enqueueUpload(uploadId)` for each row, one after the other in pick order. All N enqueues complete before the method returns. — plan §R5.2d Deliverables

- [ ] [AC-R5-2d-020] [FUNCTIONAL] Encrypting source N to its temp cipher file and persisting its `PendingUploadEntity` row is atomic with respect to Worker enqueue: if encryption fails for source N, no Worker is enqueued for source N and its row is not created; sources 0..N-1 that have already been persisted and enqueued continue unaffected. — plan §R5.2d "one failure does not affect siblings"

- [ ] [AC-R5-2d-021] [FUNCTIONAL] The existing single-file `upload(source, parentId, ...)` method is either (a) kept as a thin wrapper that calls `uploadBatch(listOf(source), parentId)` internally and maps the single-element result, or (b) left as its own separate implementation. Either way, its external signature and behavior are unchanged — no R5.2a callers are broken. — plan §R5.2d Deliverables

- [ ] [AC-R5-2d-022] [FUNCTIONAL] A unit test in `commonTest` verifies that `uploadBatch([s0, s1, s2])` results in exactly 3 calls to `FakeBackgroundUploadScheduler.enqueueUpload` and 3 `PendingUploadEntity` rows in the fake DAO, in the same order as the input sources. — plan §R5.2d Tests

- [ ] [AC-R5-2d-023] [FUNCTIONAL] A unit test in `commonTest` verifies that when encryption of source 1 fails (simulated via `FakeSourceFileFactory` throwing), the `FakeBackgroundUploadScheduler` receives exactly 1 enqueue call (for source 0), not 2 or 3. — plan §R5.2d "one failure does not affect siblings"

---

### Section 6 — `BatchUploadState` and ViewModel aggregation

- [ ] [AC-R5-2d-024] [INFRA] A new data class `BatchUploadState` is declared in `composeApp/src/commonMain/kotlin/com/plcoding/foldio/filemanagement/presentation/browser/BatchUploadState.kt`. It contains: `uploads: List<UploadRowState>`, `totalCount: Int`, `doneCount: Int`, `inProgressCount: Int`, `failedCount: Int`, and `isVisible: Boolean`. — plan §R5.2d Deliverables; `BatchUploadState.kt`

- [ ] [AC-R5-2d-025] [INFRA] `UploadRowState` (declared in the same file or a sibling) carries: `uploadId: String`, `displayName: String`, `progressFraction: Float` (0f–1f), `status: UploadRowStatus` (sealed: `Queued`, `Uploading`, `Done`, `Failed`). — plan §R5.2d UI; `BatchUploadProgressSheet` shape

- [ ] [AC-R5-2d-026] [FUNCTIONAL] `FileBrowserViewModel` exposes a `StateFlow<BatchUploadState>` (or a field on the existing `FileBrowserState`) that aggregates per-Worker `WorkInfo` (Android) / `IosUploadTerminalEventBus` events (iOS) into `BatchUploadState`. Adding a new batch via `onPickerResultBatch` adds N rows with `Queued` status; progress updates move individual rows to `Uploading` with the correct `progressFraction`; terminal events move rows to `Done` or `Failed`. — plan §R5.2d Deliverables

- [ ] [AC-R5-2d-027] [FUNCTIONAL] `BatchUploadState.isVisible` transitions to `true` when `uploadBatch` enqueues at least 2 Workers. It remains `false` when only a single file is enqueued (single-file path keeps the R5.2a snackbar path). — plan §R5.2d "Replaces single-file snackbar when batch size > 1"

- [ ] [AC-R5-2d-028] [FUNCTIONAL] `BatchUploadState.isVisible` transitions to `false` when the user taps "Dismiss" — this is a UI-only hide, it does NOT cancel any Worker. The underlying `BatchUploadState.uploads` list continues to update with terminal events even while `isVisible = false`. — plan §R5.2d Deliverables; `BatchUploadProgressSheet` Dismiss contract

- [ ] [AC-R5-2d-029] [FUNCTIONAL] A unit test in `commonTest` (using `UnconfinedTestDispatcher` + Turbine) verifies that after calling `uploadBatch` for 3 files, the `BatchUploadState` flow emits a state with 3 `Queued` rows and `isVisible = true`. — plan §R5.2d Tests; feedback_vm_onstart_pattern

---

### Section 7 — `BatchUploadProgressSheet` DS component

- [ ] [AC-R5-2d-030] [VISUAL] `BatchUploadProgressSheet` is declared as a stateless `@Composable` in `composeApp/src/commonMain/kotlin/com/plcoding/foldio/core/designsystem/components/BatchUploadProgressSheet.kt`. It accepts `state: BatchUploadState` plus action lambdas (`onRetry: (uploadId: String) -> Unit`, `onCancelRow: (uploadId: String) -> Unit`, `onCancelAll: () -> Unit`, `onDismiss: () -> Unit`). No state is held inside the component. — plan §R5.2d Deliverables; feedback_no_remember_in_ds_components

- [ ] [AC-R5-2d-031] [VISUAL] The sheet header displays an aggregate progress line in the format "N of M uploaded · K in progress" where N = `doneCount`, M = `totalCount`, K = `inProgressCount`. This line is updated reactively as rows transition state. — plan §R5.2d UI header spec

- [ ] [AC-R5-2d-032] [VISUAL] The sheet header contains a single "Cancel All" button; tapping it invokes `onCancelAll()`. The button is present only when at least one row is in `Queued` or `Uploading` status; it is absent (or disabled) when all rows are in terminal states (`Done` or `Failed`). — plan §R5.2d UI header spec

- [ ] [AC-R5-2d-033] [VISUAL] Each row in the sheet shows: a file-type icon, the `displayName`, a linear `ProgressIndicator` for `Uploading` rows (driven by `progressFraction`), and a status icon (queued = clock, uploading = animated progress, done = check, failed = error). — plan §R5.2d UI per-row spec

- [ ] [AC-R5-2d-034] [VISUAL] Each row with `status = Failed` displays a "Retry" button that, when tapped, invokes `onRetry(uploadId)`. Each row with `status = Queued` or `status = Uploading` displays a per-row "Cancel" button that invokes `onCancelRow(uploadId)`. Rows with `status = Done` show no action button. — plan §R5.2d UI per-row spec

- [ ] [AC-R5-2d-035] [VISUAL] A "Dismiss" button is present in the sheet (header or footer). Tapping it invokes `onDismiss()` which sets `BatchUploadState.isVisible = false` in the ViewModel. The sheet is dismissed without cancelling any in-flight Worker. — plan §R5.2d Deliverables Dismiss contract

- [ ] [AC-R5-2d-036] [VISUAL] `BatchUploadProgressSheet` uses `FoldioBottomSheet` (or `ModalBottomSheet` with DS-token styling) as its root container, consistent with the existing DS pattern for bottom sheets. It does NOT create a raw `Surface` or `Box` with a hardcoded height. — CLAUDE.md §kmp-design-system; DS components `813:158`

---

### Section 8 — @PreviewTest goldens for `BatchUploadProgressSheet`

- [ ] [AC-R5-2d-037] [VISUAL] A `@PreviewTest` annotated preview exists for the "all queued" state: 3 rows, all `Queued`, header shows "0 of 3 uploaded · 0 in progress", Cancel All button visible. A golden PNG is committed alongside it. — feedback_ds_component_previews_mandatory

- [ ] [AC-R5-2d-038] [VISUAL] A `@PreviewTest` annotated preview exists for the "mid-progress" state: 1 row `Done`, 1 row `Uploading` (50% progress), 1 row `Queued`; header shows "1 of 3 uploaded · 1 in progress". A golden PNG is committed alongside it. — feedback_ds_component_previews_mandatory

- [ ] [AC-R5-2d-039] [VISUAL] A `@PreviewTest` annotated preview exists for the "mixed-with-failure" state: 1 row `Done`, 1 row `Failed` (Retry button visible), 1 row `Uploading`; Cancel All button visible. A golden PNG is committed alongside it. — feedback_ds_component_previews_mandatory

- [ ] [AC-R5-2d-040] [VISUAL] A `@PreviewTest` annotated preview exists for the "all done" state: 3 rows all `Done`; header shows "3 of 3 uploaded · 0 in progress"; Cancel All button absent; only Dismiss button present. A golden PNG is committed alongside it. — feedback_ds_component_previews_mandatory

---

### Section 9 — FAB UX + `FileBrowserScreen` wiring

- [ ] [AC-R5-2d-041] [FUNCTIONAL] [AMBIGUOUS] The FAB UX entry point for multi-file selection is determined by the designer in Phase 2. Two acceptable implementations: (a) long-press FAB expands to action chips ("Pick one file" / "Pick multiple files"), or (b) single-tap FAB always opens `rememberMultiFilePickerLauncher` (single-file is then a degenerate batch of size 1, handled by falling back to the snackbar path). The designer agent MUST lock this before Phase 3 CODE begins; Phase 7 verifies the implemented entry point matches the design cache. — plan §R5.2d FAB UX

- [ ] [AC-R5-2d-042] [FUNCTIONAL] Regardless of FAB entry point chosen, the FAB remains hidden when `FileBrowserState.isSelectionMode == true` — the R5.2a guard is preserved unchanged. — plan §R5.2d; AC-R5-2a-011

- [ ] [AC-R5-2d-043] [FUNCTIONAL] When `onPickerResultBatch(PickResult.PickedBatch(files))` is handled in `FileBrowserViewModel`, it calls `uploadRepository.uploadBatch(sources, parentId = currentFolderId)` with `parentId` equal to `FileBrowserState.currentFolderId` at the time of the tap, not a captured-at-picker-open value. — plan §R5.2d Deliverables; AC-R5-2a-013 shape

- [ ] [AC-R5-2d-044] [FUNCTIONAL] When `onPickerResultBatch(PickResult.BatchTooLarge(picked, max))` is handled, the ViewModel emits a one-time event that causes `FileBrowserScreen` to display an error snackbar with a message such as "You selected N files — maximum is 50. Please select fewer files." No upload is enqueued. — plan §R5.2d Deliverables

- [ ] [AC-R5-2d-045] [FUNCTIONAL] When batch size equals exactly 1 (the user opens the multi-file picker but selects only one file), `FileBrowserViewModel` routes to the single-file path: emits the R5.2a `UploadStarted` snackbar flow rather than showing `BatchUploadProgressSheet`. `BatchUploadState.isVisible` remains `false`. — plan §R5.2d "Single-file path (batch size == 1) still uses snackbar"

---

### Section 10 — Per-row retry + cancel + Cancel-All actions

- [ ] [AC-R5-2d-046] [FUNCTIONAL] `onRetry(uploadId)` in `FileBrowserViewModel` calls `uploadRepository.uploadBatch(listOf(existingSource), parentId)` — re-enqueuing only the failed row — OR calls `BackgroundUploadScheduler.enqueueUpload(uploadId)` directly if the `PendingUploadEntity` row still exists (preferred: avoids re-encrypting). The retry must not re-enqueue or affect any sibling row's Worker. — plan §R5.2d "per-row Retry re-enqueues only the failed uploadId"

- [ ] [AC-R5-2d-047] [FUNCTIONAL] `onCancelRow(uploadId)` in `FileBrowserViewModel` calls `uploadRepository.cancel(uploadId)` (which delegates to `BackgroundUploadScheduler.cancelUpload(uploadId)` + server-side DELETE). Only the targeted uploadId's Worker is cancelled; sibling Workers continue. The row's status transitions to a terminal state and no Retry button is shown after explicit user cancellation. — plan §R5.2d "per-row Cancel"

- [ ] [AC-R5-2d-048] [FUNCTIONAL] `onCancelAll()` in `FileBrowserViewModel` calls `uploadRepository.cancelAllUploads()` (existing R5.2c hook) which invokes `BackgroundUploadScheduler.cancelUpload` for every active uploadId in the current batch and issues server-side DELETEs. `BatchUploadState.isVisible` transitions to `false` after Cancel-All completes. — plan §R5.2d "Cancel-All cancels every uploadId in the batch"

- [ ] [AC-R5-2d-049] [FUNCTIONAL] A unit test verifies that after `onCancelRow(uploadId = "id-1")` with a batch of 3, the fake scheduler's cancel log contains exactly `["id-1"]` and the remaining 2 WorkInfo observations are not interrupted. — plan §R5.2d Tests

---

### Cross-Cutting: Reliability

- [ ] [REL-001] [FUNCTIONAL] Force-stopping the app mid-batch (3 of 5 files not yet started) and relaunching resumes the incomplete uploads — each surviving Worker reads from its `PendingUploadEntity` row and its temp cipher file, which both survived process death per ADR-013 and the R5.2c contract. — CLAUDE.md §Reliability; ADR-013; plan §R5.2d "Force-stop mid-batch survives"

- [ ] [REL-002] [FUNCTIONAL] Manual verification: pick 5 files, force-stop after 2 complete (`adb shell am force-stop com.plcoding.foldio`), relaunch within 60 s — the remaining 3 Workers resume and the `BatchUploadProgressSheet` (or snackbar for single-file) reflects the correct per-file state without the user re-picking the files. — plan §R5.2d Test plan Manual Android

- [ ] [REL-003] [FUNCTIONAL] A batch upload paused by airplane mode (all Workers in `ENQUEUED` state) resumes when connectivity is restored — all pending rows begin uploading again with no user intervention and no re-encryption. — CLAUDE.md §Reliability; plan §R5.2d "airplane mode" test case

---

### Cross-Cutting: Security

- [ ] [SEC-001] [FUNCTIONAL] Logout while a batch is in progress calls `uploadRepository.cancelAllUploads()` BEFORE `MasterKeyStore.clearWorkerKey()` — the cancel-before-clear ordering established in R5.2c is preserved for batch uploads. Each Worker terminates cooperatively before the key slot is wiped. — ADR-011 §Consequences; UploadRepository.kt:124 KDoc

- [ ] [SEC-002] [FUNCTIONAL] After logout completes, `adb shell run-as com.plcoding.foldio ls files/` shows `worker_master_key.bin` absent AND `upload_temp_cipher/` is empty (all temp cipher files deleted by the cancel path). No plaintext bytes or ciphertext orphans remain. — plan §R5.2d "Logout-during-batch"; ADR-013 §Consequences

- [ ] [SEC-003] [FUNCTIONAL] Per-file temp cipher blobs are created under `context.filesDir/upload_temp_cipher/<uploadId>.bin` (Android) or `NSDocumentDirectory/upload_temp_cipher/<uploadId>.bin` (iOS). Multiple concurrent temp files (one per batch item) must not collide because each `<uploadId>` is a unique server-issued UUID. — ADR-013 §Android implementation; plan §R5.2d N PendingUploadEntity rows

---

### Cross-Cutting: Offline

- [ ] [OFF-001] [FUNCTIONAL] If the user picks a batch while offline, each Worker's `NetworkType.CONNECTED` constraint prevents it from starting. All rows appear as `Queued` in `BatchUploadProgressSheet`; no upload is attempted and no error snackbar fires for the offline state itself. Uploads begin automatically when connectivity returns. — CLAUDE.md §Offline; plan §R5.2d

---

### Cross-Cutting: Performance

- [ ] [PERF-001] [FUNCTIONAL] Encrypting N files in `uploadBatch` runs each file's `encryptAllChunks` call sequentially (not concurrently) so CPU and memory pressure scales linearly, not as N-times burst. The UI thread is not blocked during any encryption pass. — CLAUDE.md §Performance; ADR-013 §Consequences ("soft cap on concurrent uploads")

- [ ] [PERF-002] [FUNCTIONAL] `BatchUploadProgressSheet` scroll performance is jank-free with 50 rows on a mid-range device (verified via systrace or manual inspection — no dropped frames during sheet open/scroll with `MAX_BATCH_FILES` rows). — CLAUDE.md §Performance; plan §R5.2d cap at 50

---

### Cross-Cutting: Data Durability

- [ ] [DUR-001] [FUNCTIONAL] A `PendingUploadEntity` row is only deleted on (a) successful `POST /uploads/complete` confirmation, (b) explicit user cancel via `onCancelRow`, or (c) `onCancelAll`. Worker failure or process death does NOT delete any row — failed rows remain available for per-row Retry. — CLAUDE.md §Data Durability; ADR-013 §End-to-end lifecycle

- [ ] [DUR-002] [FUNCTIONAL] Temp cipher files for completed uploads are deleted by `UploadRepositoryImpl.finalize()` on the success path. Temp cipher files for explicitly-cancelled rows are deleted by `cancel(uploadId)`. Orphan temp files (no matching `PendingUploadEntity`) do not accumulate across sessions. — ADR-013 §End-to-end lifecycle; CLAUDE.md §Data Durability

---

### Platform-Specific Requirements

#### Android

- [ ] [AND-001] [INFRA] The Android `actual` for `rememberMultiFilePickerLauncher` is declared in `composeApp/src/androidMain/kotlin/com/plcoding/foldio/core/presentation/filepicker/FilePicker.android.kt` (same file as the existing single-file actual). No new file is required if the multi-file launcher can be added as a separate `@Composable actual` function in the same file. — plan §R5.2d Critical files

- [ ] [AND-002] [FUNCTIONAL] `BatchUploadProgressSheet` displays correctly on Android: the bottom sheet handles `WindowInsets.ime` and `WindowInsets.navigationBars` so the sheet content is not obscured by the navigation bar or software keyboard. — CLAUDE.md §Performance; Android windowing docs

- [ ] [AND-003] [FUNCTIONAL] The WorkManager `"upload"` tag used by all individual Workers (`AC-R5-2c-017`) causes `cancelAllUploads()` → `WorkManager.cancelAllWorkByTag("upload")` to correctly cancel all batch-enqueued Workers, not just the most recent one. No per-batch tag or group is required. — plan §R5.2d Cancel-All; AC-R5-2c-017

#### iOS

- [ ] [IOS-001] [FUNCTIONAL] The single BGTask identifier `com.plcoding.foldio.upload` (registered in `iOSApp.swift`, `Info.plist`) is reused for batch uploads. Each call to `IosBackgroundUploadScheduler.enqueueUpload(uploadId)` submits a fresh `BGContinuedProcessingTaskRequest` that drains the pending `PendingUploadEntity` queue in order. The single-identifier constraint from ADR-014 is preserved. — ADR-014 §Single shared identifier; plan §R5.2d iOS

- [ ] [IOS-002] [FUNCTIONAL] `IosUploadTerminalEventBus.emit(event)` is called once per file as each `resumeUpload` settles within the BGTask handler's per-item drain loop. The `extraBufferCapacity = 16` buffer is sufficient for a batch of up to `MAX_BATCH_FILES = 50` only if events are collected promptly; the ViewModel's `observeUploadTerminalEvents` subscription must be active before the batch handler finishes draining. [AMBIGUOUS: the buffer overflow risk for batches > 16 files completing in rapid succession with a slow foreground observer is not explicitly addressed in ADR-014; developer should verify or bump `extraBufferCapacity` to 64 before Phase 7.] — ADR-014 §extraBufferCapacity; plan §R5.2d iOS

- [ ] [IOS-003] [FUNCTIONAL] `BGContinuedProcessingTaskRequest.title` and `.subtitle` are updated per-file using `task.updateTitle(title = row.displayName, subtitle = "File N of M")` before each `resumeUpload` call so the Control Center pill reflects the current file being uploaded in the batch. — ADR-014 §(A) Implementation

---

### Edge Cases & Error Paths

- [ ] [ERR-001] [FUNCTIONAL] When the user picks exactly `MAX_BATCH_FILES` (50) files, the pick succeeds and all 50 are enqueued. The cap is exclusive — 51 triggers `BatchTooLarge`, 50 does not. — plan §R5.2d "MAX_BATCH_FILES = 50"

- [ ] [ERR-002] [FUNCTIONAL] When `uploadBatch` fails during the initiation phase for source N (e.g., server returns `409 STORAGE_QUOTA_EXCEEDED`), only source N's enqueue is aborted. Sources 0..N-1 that have already been persisted and enqueued continue uploading. The VM emits a per-row `Failed` event for source N and surfaces an error snackbar with the precise `UploadError.StorageQuotaExceeded` UiText. — plan §R5.2d "one failure does not affect siblings"; AC-R5-2a-023 shape

- [ ] [ERR-003] [FUNCTIONAL] When all files in a batch fail (all rows `Failed`), `BatchUploadProgressSheet` header shows "0 of N uploaded · 0 in progress", Cancel All button is absent, and per-row Retry buttons are visible for all rows. The sheet remains visible until the user taps Dismiss or retries all rows. — plan §R5.2d per-row Retry contract

- [ ] [ERR-004] [FUNCTIONAL] When `onCancelRow(uploadId)` is called on a row that has already completed (`Done`), the ViewModel handles this gracefully — `uploadRepository.cancel(uploadId)` returns a no-op result (the `PendingUploadEntity` row is already gone) and no error snackbar fires. — plan §R5.2d per-row Cancel; AC-R5-2c-019 shape

- [ ] [ERR-005] [FUNCTIONAL] When a batch upload is initiated and the user navigates away from `FileBrowserScreen` (e.g., to Settings), then returns — the `BatchUploadProgressSheet` re-renders from the `BatchUploadState` StateFlow with the current per-file statuses, not a blank state. The sheet correctly shows progress that occurred while the screen was off-screen. — plan §R5.2d Workers continue while Dismiss; CLAUDE.md §Reliability "never show blank screen"

- [ ] [ERR-006] [FUNCTIONAL] [AMBIGUOUS] iCloud Drive batches of more than 20 files on iOS may exhibit slow URL resolution or incomplete delegate callbacks (known iOS behavior per plan §R5.2d Out of scope note). If encountered during manual testing, the behavior must be documented as a GitHub issue but does NOT block acceptance; Phase 7 marks this as a known limitation, not a FAIL. — plan §R5.2d "iCloud Drive batch picker quirks (>20 files)"

---

### Out of Scope (do not FAIL these in acceptance)

- [ ] [OOS-001] [OUT-OF-SCOPE] Concurrent Worker execution tuning — Workers run under WorkManager's default policy (sequential queue). Concurrency configuration is deferred to W8. — plan §R5.2d Out of scope

- [ ] [OOS-002] [OUT-OF-SCOPE] Folder upload via `OpenDocumentTree` — files only; recursive folder ingest is W8 territory. — plan §R5.2d Out of scope

- [ ] [OOS-003] [OUT-OF-SCOPE] Drag-and-drop multi-file from another app — separate intent surface; not in R5.2. — plan §R5.2d Out of scope

- [ ] [OOS-004] [OUT-OF-SCOPE] Upload pause/resume from UI — Cancel is the only user control; pause comes with Downloads in W5b. — plan §R5.2c Out of scope (inherited)

- [ ] [OOS-005] [OUT-OF-SCOPE] Wi-Fi-only network preference — defaulting to `NetworkType.CONNECTED`; user setting deferred to W4 settings. — plan §R5.2c Out of scope (inherited)

- [ ] [OOS-006] [OUT-OF-SCOPE] Pass 1 (encryption) moved inside the Worker (requires Worker-accessible URI grants for `content://` URIs — deferred per ADR-013 §Consequences "Pass 1 also belongs in the Worker"). — ADR-013 §Consequences

---

## Ambiguous Items (require resolution before Phase 7)

1. **[AC-R5-2d-041] FAB UX entry point** — long-press chips vs. single-tap multi-file. Must be locked by designer in Phase 2. Phase 7 cannot evaluate this AC until the design cache specifies the chosen interaction.

2. **[IOS-002] `IosUploadTerminalEventBus` buffer overflow for batches > 16 files** — ADR-014 sets `extraBufferCapacity = 16` for typical 1–5 upload batches. A batch of 50 files all completing rapidly with a slow foreground observer could overflow and silently drop terminal events. Developer must verify by test or increase `extraBufferCapacity` to cover `MAX_BATCH_FILES` before Phase 7.

3. **[ERR-006] iCloud Drive >20-file batch behavior** — plan §R5.2d flags this as a known iOS quirk but does not specify the fallback behavior (e.g., partial list delivery, timeout). Developer should determine and document actual delegate behavior during manual testing; the Phase 7 verifier treats this as an open known-limitation item, not a FAIL criterion.
