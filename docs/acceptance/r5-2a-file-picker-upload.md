# R5.2a — File Picker + Foreground Happy-Path Upload
## Primary Plan Section: R5.2a in `.claude/plans/continue-with-the-r5-2-cheerful-horizon.md`
## Related Specs: `docs/spec-sections/003-upload-download-spec.md` §3.2–3.3, `docs/spec-sections/015-security-spec.md` §15.2–15.3, `docs/decisions/011-worker-accessible-master-key.md` (context only)

---

## Acceptance Criteria

### 1. File Picker Contract

- [ ] **AC-R5-2a-001** `[ARCH]` `expect class FilePicker` (or equivalent `expect` surface) is declared in `composeApp/src/commonMain/kotlin/com/plcoding/foldio/core/presentation/filepicker/FilePicker.kt` with no Android or iOS imports present in that file.

- [ ] **AC-R5-2a-002** `[ARCH]` `data class PickedFile` is declared in commonMain with exactly four fields: a platform-agnostic file reference (URI string on Android, path string on iOS), `mimeType: String`, `plaintextSize: Long`, and `displayName: String`. No platform types leak into the common class.

- [ ] **AC-R5-2a-003** `[ARCH]` The Android `actual` implementation lives in `composeApp/src/androidMain/kotlin/com/plcoding/foldio/core/presentation/filepicker/FilePicker.android.kt` and wraps `ActivityResultContracts.OpenDocument` (not `PickVisualMedia`). The import list must not include `PickVisualMedia`.

- [ ] **AC-R5-2a-004** `[ARCH]` The iOS `actual` implementation lives in `composeApp/src/iosMain/kotlin/com/plcoding/foldio/core/presentation/filepicker/FilePicker.ios.kt` and wraps `UIDocumentPickerViewController` configured with `UTType.item` (all file types).

- [ ] **AC-R5-2a-005** `[FUNCTIONAL]` The Android actual resolves `OpenableColumns.SIZE`, `OpenableColumns.DISPLAY_NAME`, and `ContentResolver.getType(uri)` into the `PickedFile` fields before returning. All three fields are non-null or produce a deterministic fallback (e.g., `displayName = "unknown"`, `mimeType = "application/octet-stream"`) when the column is absent.

- [ ] **AC-R5-2a-006** `[FUNCTIONAL]` The iOS actual resolves the picked `NSURL` into `plaintextSize` via `NSFileManager.defaultManager.attributesOfItemAtPath` and `displayName` from `NSURL.lastPathComponent`. Neither field is empty on a successfully picked file.

- [ ] **AC-R5-2a-007** `[FUNCTIONAL]` Cancelling the OS picker (Android: user presses Back in SAF, iOS: taps outside the sheet) returns to the Files browser with no snackbar or error state emitted. Verified by checking that no `UploadFailed` or `PickerCancelled` event is sent to the UI when the result code is `RESULT_CANCELED`.

- [ ] **AC-R5-2a-008** `[FUNCTIONAL]` The picker is configured for single-file selection only. Selecting multiple files (if the OS permits) results in at most one `PickedFile` being delivered to the callback; the remaining selections are silently ignored or the picker enforces single selection at configuration time.

- [ ] **AC-R5-2a-009** `[FUNCTIONAL]` The `rememberFilePickerLauncher()` composable helper is declared in commonMain and returns a lambda that, when invoked, opens the platform picker. The composable does not hold persistent state (no `remember` of upload results inside the helper itself — that state lives in the ViewModel).

---

### 2. FAB on Files Browser

- [ ] **AC-R5-2a-010** `[FUNCTIONAL]` A `FloatingActionButton` using `Icons.Default.Upload` is present in the `FoldioScaffold` FAB slot of `FileBrowserScreen`. It is visible at the bottom-right of the screen when `FileBrowserState.isSelectionMode == false`.

- [ ] **AC-R5-2a-011** `[FUNCTIONAL]` When `FileBrowserState.isSelectionMode == true`, the FAB is not rendered (either `if (!state.isSelectionMode)` guard or `AnimatedVisibility` with `visible = !state.isSelectionMode`). Entering selection mode programmatically hides the FAB; exiting selection mode restores it.

- [ ] **AC-R5-2a-012** `[A11Y]` The FAB has a non-empty `contentDescription` string resource (e.g., `R.string.upload_fab_content_description` or `MR.strings.upload_fab_content_description`) that TalkBack/VoiceOver announces as a meaningful upload action label, not "Button" or empty.

- [ ] **AC-R5-2a-013** `[FUNCTIONAL]` Tapping the FAB while in the root folder (`currentFolderId == null`) calls `UploadRepository.upload(source, parentId = null, ...)`. Tapping the FAB while navigated into a subfolder calls `UploadRepository.upload(source, parentId = <currentFolderId>, ...)`. The `parentId` passed to the repository matches `FileBrowserState.currentFolderId` at the time of the tap.

---

### 3. Upload Happy Path

- [ ] **AC-R5-2a-014** `[FUNCTIONAL]` After the user picks a file, `FileBrowserViewModel.onUploadFabClicked()` (or equivalent action handler) calls `UploadRepository.upload(source, parentId, baseVersionId = null, keepBothToken = null)` using the `UploadSource` / `SourceFile` constructed from the `PickedFile`. The call is made from `viewModelScope`.

- [ ] **AC-R5-2a-015** `[FUNCTIONAL]` After `upload(...)` is called, the ViewModel subscribes to `UploadRepository.observeProgress(correlationId)` and emits a one-time event (via `ObserveAsEvents` pattern) that causes `FileBrowserScreen` to show a snackbar with an "Uploading…" message and visible progress indication (linear progress bar or indeterminate spinner overlaid on `FoldioSnackbar`).

- [ ] **AC-R5-2a-016** `[FUNCTIONAL]` When `UploadProgress.Phase` transitions to `DONE`, the ViewModel emits a one-time `UploadCompleted` event. `FileBrowserScreen` observes this event and shows a success snackbar (e.g., "Uploaded" or "File uploaded"). The snackbar uses `FoldioSnackbar` from the DS components at `813:158`.

- [ ] **AC-R5-2a-017** `[FUNCTIONAL]` After a successful upload, the newly uploaded file appears in the current folder without the user performing a manual pull-to-refresh. This is satisfied by either: (a) the SSE event from the backend updating the Room cache, or (b) an optimistic insert into the local list on `UploadCompleted`. The file must not be absent on first view after the snackbar dismisses.

- [ ] **AC-R5-2a-018** `[FUNCTIONAL]` Uploading a file while navigated into a subfolder results in the file appearing in that subfolder's list, not in the root. The `parentId` sent to `/uploads/initiate` equals the ID of the current folder.

---

### 4. Error Handling

- [ ] **AC-R5-2a-019** `[ERROR]` `UploadError.VaultLocked` is mapped to a `UiText` string resource in `UploadError.kt` or the ViewModel's error-mapping block. When `MasterKeyVault.get()` returns null (e.g., process was restarted after R5.1 without a Worker slot), the snackbar shows a human-readable message such as "Please unlock the app before uploading." This is expected behavior at this PR; the fix lands in R5.2b/R5.2c.

- [ ] **AC-R5-2a-020** `[ERROR]` When the OS picker returns a `RESULT_CANCELED` (Android) or the delegate dismissal callback fires with no URL (iOS), no error snackbar is shown. Cancellation is a neutral user action, not an error state. `PickerCancelled` (if modeled as an error variant) must be explicitly excluded from the snackbar-error path.

- [ ] **AC-R5-2a-021** `[ERROR]` When `ContentResolver.openInputStream(uri)` throws or `NSFileManager` fails to read the picked file (e.g., the file was deleted between pick and open), `UploadError.SourceUnreadable` is surfaced to the user via a snackbar with an actionable message such as "Could not read the selected file. Please try again." No crash or silent failure occurs.

- [ ] **AC-R5-2a-022** `[ERROR]` When the backend returns `400 FILE_TOO_LARGE` (mapped to `UploadError.FileTooLarge`), the snackbar shows a message indicating the file exceeds the size limit. A picker-side pre-flight check using `PickedFile.plaintextSize > MAX_UPLOAD_BYTES` (1 GB) may also be added and must show the same UiText mapping.

- [ ] **AC-R5-2a-023** `[ERROR]` When the backend returns `409 STORAGE_QUOTA_EXCEEDED` (mapped to `UploadError.StorageQuotaExceeded`), the snackbar shows a human-readable message such as "Storage quota exceeded. Free up space or upgrade your plan." No generic "Something went wrong" fallback is used for this named error.

- [ ] **AC-R5-2a-024** `[ERROR]` Network failures during upload (e.g., `UploadError.Network(DataError.Remote.NO_INTERNET)`) are surfaced with an actionable snackbar such as "No internet connection. The upload will resume when you're back online." This UiText entry must be present in the error-mapping block (not a generic fallback).

- [ ] **AC-R5-2a-025** `[ERROR]` Every `UploadError` variant that can be produced during the R5.2a foreground upload path has a non-null, non-empty `UiText` mapping. There is no `else -> UiText.StringResource(R.string.error_unknown)` catch-all that swallows a named upload error without a dedicated message.

---

### 5. Architecture Compliance

- [ ] **AC-R5-2a-026** `[ARCH]` `FileBrowserViewModel` imports only from `upload/domain` (repository interface, `UploadError`, `UploadProgress`, `SourceFile`) and not from `upload/data` (no direct reference to `UploadRepositoryImpl`, `PendingUploadDao`, `TempCipherStore`, or Ktor classes).

- [ ] **AC-R5-2a-027** `[ARCH]` The `expect` `FilePicker` declaration is in `commonMain`; the two `actual` implementations are in `androidMain` and `iosMain` respectively. No `actual` file is placed in `commonMain`, and no `expect` is placed in a platform source set. Verified by checking source-set directories and import statements.

- [ ] **AC-R5-2a-028** `[ARCH]` `FileBrowserViewModel` exposes upload-related one-time events (`UploadStarted`, `UploadCompleted`, `UploadFailed`) via a `Channel<FileBrowserEvent>` consumed with the `ObserveAsEvents` pattern in `FileBrowserScreen`. These events are NOT modeled as `StateFlow` / persistent state. Verified by checking that the event channel is not stored in `FileBrowserState`.

- [ ] **AC-R5-2a-029** `[ARCH]` Connectivity observation and `observeProgress` subscription are initiated from `onStart()` (or an equivalent lifecycle-aware call site invoked from `LaunchedEffect(Unit)` in the Screen), not from `init {}`. The `feedback_vm_onstart_pattern` rule is satisfied.

- [ ] **AC-R5-2a-030** `[ARCH]` DS components used for the FAB and snackbar (`FloatingActionButton`, `FoldioSnackbar`) are stateless: all state (upload progress fraction, snackbar visibility) is owned by the ViewModel / Screen, not inside the component. No `remember` of upload state inside a DS component.

- [ ] **AC-R5-2a-031** `[ARCH]` `UploadError` picker-side additions (`PickerCancelled`, `PickerUnreadableSource`, or equivalent) are declared in `upload/domain/UploadError.kt` and implement `UploadError`. They are not declared in the presentation layer or inside the `FilePicker` expect/actual surface.

---

### 6. Security

- [ ] **AC-R5-2a-032** `[SECURITY]` No file path, URI string, or display name derived from the picked file is written to a `Log.*` call at `Log.DEBUG` or higher in a production (non-debug) build. Verified by grepping for `Log.d`, `Log.i`, `Log.w`, `Log.e` in the picker and ViewModel files and confirming any logging is guarded by `BuildConfig.DEBUG`.

- [ ] **AC-R5-2a-033** `[SECURITY]` `UploadError.VaultLocked` is surfaced to the user via a `UiText` string resource only — the raw error class name and any internal message are not displayed in the snackbar or logged to an analytics endpoint. Verified by checking the UiText mapping function does not call `.toString()` on the error object for the user-visible message.

- [ ] **AC-R5-2a-034** `[SECURITY]` The plaintext bytes read from the picked file via `SourceFile.readChunk(...)` are passed directly to `ChunkCipher.seal(...)` without being stored in an intermediate `ByteArray` field on the ViewModel or the Screen state. The ViewModel does not cache any portion of the file's plaintext content. Verified by inspecting `FileBrowserViewModel` for `ByteArray` or `InputStream` fields.

- [ ] **AC-R5-2a-035** `[SECURITY]` The `PickedFile` object held in ViewModel state (if retained at all) contains only metadata (`mimeType`, `plaintextSize`, `displayName`) and the platform file reference — not a deserialized copy of the file's content. Any reference to the platform file resource (`Uri`, `NSURL`) is cleared once `UploadRepository.upload()` returns (success or failure) to allow GC of the stream.

---

### 7. Explicit Out-of-Scope Items

The following items appear in related spec sections but are NOT in scope for R5.2a. The Phase 7 verifier must not mark these as FAIL.

- [ ] **AC-R5-2a-036** `[OUT-OF-SCOPE]` Worker-accessible master key slot (`enrollWorkerKey`, `unwrapWorkerKey`, `clearWorkerKey`) — delivers in R5.2b. `MasterKeyVault.get()` is the only key source at this PR. `UploadError.VaultLocked` after process restart is expected behavior.

- [ ] **AC-R5-2a-037** `[OUT-OF-SCOPE]` `UploadWorker` (Android WorkManager) and `BGTaskScheduler` (iOS) background scheduling — delivers in R5.2c. Uploads in this PR run in `viewModelScope` and die on app kill.

- [ ] **AC-R5-2a-038** `[OUT-OF-SCOPE]` Background progress notification in the system notification drawer — delivers in R5.2c. A snackbar within the app is the only required progress UI at this PR. `spec 003 §3.3 "When the user navigates away during an active upload, a progress notification appears"` is not verified here.

- [ ] **AC-R5-2a-039** `[OUT-OF-SCOPE]` `UploadProgressSheet` full bottom sheet — deferred to W8 polish. Snackbar-only progress satisfies R5.2a.

- [ ] **AC-R5-2a-040** `[OUT-OF-SCOPE]` Multi-file selection and batch upload — single-file picker only at this PR.

- [ ] **AC-R5-2a-041** `[OUT-OF-SCOPE]` Photo Picker (`ActivityResultContracts.PickVisualMedia`) — out of scope for R5.2a; camera feature handles photo-specific picking.

- [ ] **AC-R5-2a-042** `[OUT-OF-SCOPE]` Quick Actions row on the Home screen — FAB on the Files browser is the only upload entry point at this PR.

- [ ] **AC-R5-2a-043** `[OUT-OF-SCOPE]` Upload resume after app kill / device restart — not satisfied until R5.2c lands. `spec 003 §3.3 "Force-killing the app during an upload and relaunching resumes the upload automatically"` is not verified here.
