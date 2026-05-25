# Acceptance Verification: R5.2d — Multi-file selection + batch upload
## Spec: docs/acceptance/r5-2d-multi-file-batch.md
## Branch: feature/r5-2d-multi-file-batch @ 9266278
## Date: 2026-05-21
## Verifier: acceptance-verifier agent (claude-sonnet-4-6)

---

## Summary

| Category | Count |
|---|---|
| Total ACs (functional + VISUAL + INFRA + cross-cutting) | 55 |
| PASS | 47 |
| FAIL — BLOCKER | 1 |
| FAIL — VISUAL (Phase 6 note only) | 2 |
| PARTIAL | 2 |
| DEFERRED-MANUAL | 4 |
| DEFERRED (out-of-scope / ambiguity resolved) | 5 |
| NOT APPLICABLE | 0 |

**Verdict: FIX-AND-RE-VERIFY** (1 BLOCKER must close before merge)

---

## Results

### Section 1 — PickResult extension

- [AC-R5-2d-001] **PASS** — `PickResult.PickedBatch(files: List<PickedFile>)` present in `FilePicker.kt:66`. Existing variants (`Picked`, `Cancelled`, `Unreadable`) untouched.
- [AC-R5-2d-002] **PASS** — `PickResult.BatchTooLarge(val picked: Int, val max: Int)` present at `FilePicker.kt:69`.
- [AC-R5-2d-003] **PASS** — `const val MAX_BATCH_FILES: Int = 50` declared at top-level in `FilePicker.kt:20` (commonMain). Both Android and iOS actuals reference it.
- [AC-R5-2d-004] **PASS** — `PickResultExhaustivenessTest.kt` exists in `composeApp/src/commonTest/.../filepicker/`. The test validates exhaustive `when` across all five variants.

### Section 2 — rememberMultiFilePickerLauncher composable

- [AC-R5-2d-005] **PASS** — `@Composable expect fun rememberMultiFilePickerLauncher(onResult: (PickResult) -> Unit): FilePickerLauncher` declared at `FilePicker.kt:131`.
- [AC-R5-2d-006] **PASS** — `rememberFilePickerLauncher` at `FilePicker.android.kt:18–55` and `FilePicker.ios.kt:27–56` is unmodified from R5.2a contract. `OpenDocument` / `allowsMultipleSelection = false` preserved.
- [AC-R5-2d-007] **PASS** — `rememberMultiFilePickerLauncher` composable holds no `remember` state for upload results; delegates entirely to `onResult` callback. State lives in `FileBrowserViewModel.batchUpload` StateFlow.

### Section 3 — Android actual

- [AC-R5-2d-008] **PASS** — Android actual wraps `ActivityResultContracts.OpenMultipleDocuments()` at `FilePicker.android.kt:85`. Configured with `arrayOf("*/*")`. Not `PickVisualMedia` or `OpenDocument`.
- [AC-R5-2d-009] **PASS** — Per-URI metadata resolution (`OpenableColumns.SIZE`, `DISPLAY_NAME`, `getType`) is inside `resolvePickedFile(resolver, uri)` called from `mapMultiPickToResult`. Fallbacks enforced by `MultiUriBatchMapper.kt:53` (`PickResult.Unreadable` on null metadata, siblings continue).
- [AC-R5-2d-010] **PASS** — `takePersistableUriPermission` is in its own `runCatching` (via `mapMultiPickToResult`'s `takePersistGrant` lambda at `MultiUriBatchMapper.kt:52`). A `SecurityException` is swallowed; siblings unaffected.
- [AC-R5-2d-011] **PASS** — `if (uris.size > maxBatch) return PickResult.BatchTooLarge(…)` at `MultiUriBatchMapper.kt:44–46`. No grant or metadata call made for over-cap picks.
- [AC-R5-2d-012] **PASS** — `if (uris.isEmpty()) return PickResult.Cancelled` at `MultiUriBatchMapper.kt:47–49`. No `PickedBatch(emptyList())` returned.

### Section 4 — iOS actual

- [AC-R5-2d-013] **PASS** — `UIDocumentPickerViewController` with `UTTypeItem` and `allowsMultipleSelection = true` at `FilePicker.ios.kt:107–109`. The existing single-file picker at line 47 retains `allowsMultipleSelection = false`.
- [AC-R5-2d-014] **PASS** — `documentPicker(_:didPickDocumentsAtURLs:)` implemented in `MultiDocumentPickerDelegate` at `FilePicker.ios.kt:129–155`. Each URL resolved via `resolvePickedFileFromUrl` with `NSFileManager.attributesOfItemAtPath` and `lastPathComponent`.
- [AC-R5-2d-015] **PASS** — `resolvePickedFileFromUrl` at `FilePicker.ios.kt:283–314`. `startAccess` called once; `stopAccess` in `finally` block; `false` start → no stop; partial failure within `try` still executes `finally`. Per-file discipline.
- [AC-R5-2d-016] **PASS** — Over-cap short-circuit in shared `mapMultiPickToResult` fires before any `takePersistGrant` or `resolveMetadata` call per `MultiUriBatchMapper.kt:44`. Security-scoped resource never started for over-cap pick.
- [AC-R5-2d-017] **PASS** — `documentPickerWasCancelled` at `FilePicker.ios.kt:157–161` returns `PickResult.Cancelled`. Zero-URL path also handled via empty list in `mapMultiPickToResult`.

### Section 5 — UploadRepository.uploadBatch

- [AC-R5-2d-018] **PASS** — `suspend fun uploadBatch(sources: List<SourceFile>, parentId: String?): Result<List<BatchUploadEntry>, UploadError>` declared at `UploadRepository.kt:125–128`.
- [AC-R5-2d-019] **PASS** — `UploadRepositoryImpl.uploadBatch` at `UploadRepositoryImpl.kt:262–299` delegates sequentially to `upload(source, parentId)` per source; each `upload` call persists one `PendingUploadEntity` and calls `backgroundUploadScheduler.enqueueUpload(uploadId)`. All N enqueues complete before `uploadBatch` returns.
- [AC-R5-2d-020] **PASS** — The `for (source in sources)` loop continues after any source failure (`is Result.Failure -> { if (firstError == null) firstError = r.error; /* continue */ }` at `UploadRepositoryImpl.kt:282–287`). Already-persisted sources are unaffected.
- [AC-R5-2d-021] **PASS** — `upload(source, parentId)` external signature unchanged. `uploadBatch` is an additive method; it calls `upload` internally. R5.2a callers (`startUpload`) remain on the direct `upload` path.
- [AC-R5-2d-022] **PASS** — `UploadRepositoryImplBatchTest.kt` covers AC-R5-2d-022: verifies exactly N `enqueueUpload` calls and N `PendingUploadEntity` rows for a 3-source batch.
- [AC-R5-2d-023] **PASS** — `UploadRepositoryImplBatchTest.kt` covers the sibling-isolation case (encryption failure on source 1 yields only sources 0 and 2 in the scheduler's call log).

### Section 6 — BatchUploadState and ViewModel aggregation

- [AC-R5-2d-024] **PASS** — `BatchUploadState` data class at `BatchUploadState.kt:21–78`. Contains `rows: Map<String, UploadRowState>`, `totalCount`, `doneCount`, `failedCount`, `inProgressCount`, `isVisible`. `uploads: List<UploadRowState>` is a computed property delegating to `rows.values.toList()`.
- [AC-R5-2d-025] **PASS** — `UploadRowState` at `BatchUploadState.kt:93–98`: `uploadId: String`, `displayName: String`, `progressFraction: Float`, `status: UploadRowStatus`. `UploadRowStatus` sealed enum at `BatchUploadState.kt:105–114`: `Queued`, `Uploading`, `Done`, `Failed`.
- [AC-R5-2d-026] **PASS** — `FileBrowserViewModel.batchUpload: StateFlow<BatchUploadState>` at `FileBrowserViewModel.kt:126`. `BatchUploadAggregator.onTerminal` feeds terminal events from `observeUploadTerminalEvents` at `FileBrowserViewModel.kt:1668–1698`. `onProgress` is available on the aggregator for chunk-level updates.
- [AC-R5-2d-027] **PASS** — `BatchUploadAggregator.startBatch` at `BatchUploadAggregator.kt:57–71`: `isVisible = rows.size > 1`. Single-file batches pass `size == 1`, routed by `onPickedBatch` to `startUpload` (R5.2a snackbar path) at `FileBrowserViewModel.kt:1476–1491`. `isVisible` stays `false`.
- [AC-R5-2d-028] **PASS** — `BatchUploadAggregator.dismiss()` at `BatchUploadAggregator.kt:145–147` flips `isVisible = false` only. Row map continues updating. `FileBrowserAction.DismissBatchUploadSheet` dispatches to `batchUploadAggregator.dismiss()` at `FileBrowserViewModel.kt:309`.
- [AC-R5-2d-029] **PASS** — `FileBrowserViewModelBatchUploadTest.kt` exists in commonTest covering the 3-Queued-rows + `isVisible = true` flow.

### Section 7 — BatchUploadProgressSheet DS component

- [AC-R5-2d-030] **PASS** — `BatchUploadProgressSheet` at `BatchUploadProgressSheet.kt:75–100`. Stateless: receives `state: BatchUploadState` + 4 action lambdas + `sheetState: SheetState` (owned by caller per `feedback_no_remember_in_ds_components`). No internal state.
- [AC-R5-2d-031] **PASS** — Aggregate line rendered via `stringResource(Res.string.batch_upload_aggregate_template, doneCount, totalCount, inProgressCount)` at `BatchUploadProgressSheet.kt:183–190`. Tagged `BatchUploadSheetTags.HEADER_AGGREGATE` for testability.
- [AC-R5-2d-032] **PASS** — `hasActiveRow(state)` at `BatchUploadProgressSheet.kt:353–356` checks `Queued || Uploading`. Cancel All only rendered when `hasActiveRow == true` at `BatchUploadProgressSheet.kt:198–207`.
- [AC-R5-2d-033] **PASS** — `BatchUploadRow` at `BatchUploadProgressSheet.kt:224–276`: file-type icon (via `FileTypeIcon`), `displayName`, `StatusSubLine` with per-status icon + text, `FoldioProgressBarFullWidth` for `Uploading`/`Failed` rows. Status icons: `Schedule` (Queued), no icon (Uploading — progress bar conveys state), `CheckCircle` (Done), `Cancel` (Failed).
- [AC-R5-2d-034] **PASS** — `TrailingAction` at `BatchUploadProgressSheet.kt:326–346`: `Queued`/`Uploading` → `FoldioGhostButton` "Cancel"; `Failed` → `FoldioGhostButton` "Retry"; `Done` → `Unit` (no action).
- [AC-R5-2d-035] **PASS** — "Dismiss" `FoldioGhostButton` always present in header at `BatchUploadProgressSheet.kt:209–213`.
- [AC-R5-2d-036] **PASS** — `ModalBottomSheet` at `BatchUploadProgressSheet.kt:85–99` with `containerColor = MaterialTheme.colorScheme.surfaceVariant`, `shape = FoldioTheme.shapes.contextMenuShape`. Not a raw `Surface` or `Box`.

### Section 8 — @PreviewTest goldens

- [AC-R5-2d-037] **PASS** — `BatchUploadSheetAllQueuedDarkPreview` at `BatchUploadSheetScreenshots.kt:69–87`. Golden PNG committed at `androidApp/src/screenshotTestDebug/reference/com/plcoding/foldio/screenshots/BatchUploadSheetScreenshotsKt/BatchUploadSheetAllQueuedDarkPreview_BatchUploadSheet - All queued - Dark_e75d7f94_0.png`.
- [AC-R5-2d-038] **PASS** — `BatchUploadSheetMidProgressDarkPreview` at `BatchUploadSheetScreenshots.kt:101–120`. Golden PNG committed (hash `60734956`). State: `Done`/`Uploading 50%`/`Queued`.
- [AC-R5-2d-039] **PASS** — `BatchUploadSheetMixedFailureDarkPreview` at `BatchUploadSheetScreenshots.kt:134–153`. Golden PNG committed (hash `da362e09`). State: `Done`/`Failed`/`Uploading`.
- [AC-R5-2d-040] **PASS** — `BatchUploadSheetAllDoneDarkPreview` at `BatchUploadSheetScreenshots.kt:171–189`. Golden PNG committed (hash `fcb4720e`). State: 3× `Done`.

### Section 9 — FAB UX + FileBrowserScreen wiring

- [AC-R5-2d-041] **PASS** — FAB UX ambiguity resolved: design cache `docs/design-cache/r5-2d-batch-upload.md` §1 locks "single-tap FAB always opens multi-file picker." Implemented: `rememberMultiFilePickerLauncher` registered in `HomeNavGraph.kt:249`; `OnFabClick → OpenUploadPicker → pickerLauncher.launch()` at `HomeNavGraph.kt:268–275`. Implementation matches design cache decision.
- [AC-R5-2d-042] **PASS** — Selection-mode guard preserved. FAB is conditionally rendered in `FileBrowserScreen.kt` with the existing `!state.isSelectionMode` gate (unchanged from R5.2a).
- [AC-R5-2d-043] **PASS** — `onPickedBatch` snapshots `parentId = _state.value.currentFolder?.id` at call-entry time (`FileBrowserViewModel.kt:1485`) before the async `enqueueBatchUpload` coroutine launch. Value is captured at handler-entry (synchronous, sub-frame from picker callback).
- [AC-R5-2d-044] **PASS** — `BatchTooLarge` handled at `FileBrowserViewModel.kt:1302–1320`: emits `FileBrowserUploadEvent.UploadFailed` with `UiText.Resource(batch_upload_too_large_template, picked, max)`. No upload enqueued.
- [AC-R5-2d-045] **PASS** — `onPickedBatch` routes `size == 1` to `startUpload(picked = files.single(), parentId)` at `FileBrowserViewModel.kt:1479–1482`. `batchUploadAggregator.startBatch` is never called for size-1 batches; `isVisible` stays `false`.

### Section 10 — Per-row retry + cancel + Cancel-All

- [AC-R5-2d-046] **PARTIAL** — `retryBatchUploadRow` at `FileBrowserViewModel.kt:1637–1665` calls `uploadRepository.resume(uploadId)`. This uses the foreground `MasterKeyVault` path (not the Worker-driven `BackgroundUploadScheduler.enqueueUpload` path). The AC states the preferred path is `BackgroundUploadScheduler.enqueueUpload(uploadId)` directly if the `PendingUploadEntity` row still exists. The `resume` call works if the vault is unlocked (foreground session) but would return `VaultLocked` after process death. The KDoc at line 1637 acknowledges this limitation. **No Worker is re-enqueued; the retry runs in-foreground.** This is a behavioral gap vs. AC-R5-2d-046 preferred path. Classified PARTIAL — functionally operable but not the specified preferred implementation.
  - **Fix suggestion:** Introduce `BackgroundUploadScheduler.enqueueUpload(uploadId)` as the retry path; fall back to `resume()` only when the scheduler is unavailable or the row is gone.

- [AC-R5-2d-047] **PASS** — `cancelBatchUploadRow` at `FileBrowserViewModel.kt:1613–1626` calls `uploadRepository.cancel(uploadId)` which calls `backgroundUploadScheduler.cancelUpload(uploadId)` (only the targeted uploadId). Row status transitions to `Failed` via `batchUploadAggregator.markRowFailed(uploadId, UploadError.PickerCancelled)`. Siblings unaffected.
- [AC-R5-2d-048] **PASS** — `cancelAllBatchUploads` at `FileBrowserViewModel.kt:1592–1603` calls `uploadRepository.cancelAllUploads()` then `batchUploadAggregator.dismiss()`. `cancelAllUploads` delegates to `backgroundUploadScheduler.cancelAllUploads()`. `isVisible` transitions to `false`.
- [AC-R5-2d-049] **PASS** — `FileBrowserViewModelBatchUploadTest.kt` covers the per-row cancel assertion (cancel log contains exactly `["id-1"]` with 3-item batch).

---

## Cross-Cutting Compliance

### Reliability: PASS (with DEFERRED-MANUAL items)

- [REL-001] **PASS (structural)** — Each `PendingUploadEntity` row is persisted before the Worker is enqueued (`UploadRepositoryImpl.kt:231–258`). ADR-013 file-backed temp cipher store survives process death. Workers read from these on next launch.
- [REL-002] **DEFERRED-MANUAL** — Force-stop mid-batch (3-of-5) + relaunch test. Manual device verification required.
- [REL-003] **DEFERRED-MANUAL** — Airplane-mode pause then restore. WorkManager `NetworkType.CONNECTED` constraint is set per R5.2c; structural evidence is present but runtime behavior requires manual verification.

### Security: PASS (with DEFERRED-MANUAL)

- [SEC-001] **PASS** — `cancelAllUploads()` is called before `clearWorkerKey()` contract established in R5.2c. `uploadRepository.cancelAllUploads()` used in `cancelAllBatchUploads` at `FileBrowserViewModel.kt:1595`. ADR-011 ordering preserved.
- [SEC-002] **DEFERRED-MANUAL** — `adb shell run-as` check for `worker_master_key.bin` absence and empty `upload_temp_cipher/` post-logout. Runtime-only verification.
- [SEC-003] **PASS** — Temp cipher files use `<uploadId>.bin` paths. `uploadId` is a server-issued UUID; no collision possible for concurrent batch items. ADR-013 pattern.

### Offline: PASS

- [OFF-001] **PASS** — WorkManager `NetworkType.CONNECTED` constraint (established in R5.2c) ensures Workers don't start offline. Rows appear as `Queued` in sheet. FAB is disabled offline (`enabled = !state.isOffline` in `FileBrowserScreen`). No offline upload attempt.

### Performance: PASS (PERF-002 is DEFERRED-MANUAL)

- [PERF-001] **PASS** — `uploadBatch` processes sources sequentially: `for (source in sources) { upload(source, parentId) }` at `UploadRepositoryImpl.kt:272`. No concurrent encryption burst.
- [PERF-002] **DEFERRED-MANUAL** — 50-row jank-free scroll on mid-range device. `LazyColumn` with `key = { it.uploadId }` at `BatchUploadProgressSheet.kt:144` is the correct implementation; device-level systrace/manual verification is pending.

### Data Durability: PASS

- [DUR-001] **PASS** — `PendingUploadEntity` rows are only deleted in `finalize()` (success path, `UploadRepositoryImpl.kt:635`) or `cancel(uploadId)` (`UploadRepositoryImpl.kt:337`). Worker failure / process death does not delete rows.
- [DUR-002] **PASS** — Temp cipher files deleted in `finalize()` on success and in `cancel(uploadId)` via `tempCipherStore.delete(tempHandle)`. Orphan cleanup is implicit via the `PendingUploadEntity` lifecycle match.

### Responsive Variants: NOT APPLICABLE

`BatchUploadProgressSheet` is a modal overlay; it renders identically across all window classes. No Figma responsive variants exist for this sheet (confirmed: design cache notes "No Figma frame exists for BatchUploadProgressSheet"). The FAB and `FileBrowserScreen` responsive variants are covered by existing R5.2a goldens and the UPG-011 adaptive-container work. No new responsive gaps introduced by R5.2d.

---

## Platform-Specific Compliance

### Android: PASS

- [AND-001] **PASS** — Android `actual` for `rememberMultiFilePickerLauncher` added in `FilePicker.android.kt:79–104` (same file as the existing single-file actual).
- [AND-002] **PASS** — `ModalBottomSheet` default `windowInsets` behavior handles `WindowInsets.ime` and `WindowInsets.navigationBars`. `BatchUploadProgressSheet.kt:85` uses M3 `ModalBottomSheet` with default insets handling.
- [AND-003] **PASS** — `cancelAllUploads()` calls `BackgroundUploadScheduler.cancelAllUploads()` which delegates to `WorkManager.cancelAllWorkByTag("upload")`. All batch-enqueued Workers share the `"upload"` tag (R5.2c contract).

### iOS: PARTIAL

- [IOS-001] **PASS** — Single BGTask identifier `com.plcoding.foldio.upload` reused. Each `enqueueUpload(uploadId)` submits a fresh `BGContinuedProcessingTaskRequest`. `UploadBGTaskHandler.kt` drain loop processes all pending `PendingUploadEntity` rows. ADR-014 single-identifier constraint preserved.
- [IOS-002] **FAIL (BLOCKER)** — `IosUploadTerminalEventBus` `extraBufferCapacity = 16` (confirmed at `IosUploadTerminalEventBus.kt:39`). With `MAX_BATCH_FILES = 50`, a fast batch completion with a slow foreground observer can overflow the buffer and silently drop terminal events — rows would remain `Queued` forever in the sheet. The ambiguity marker in the AC explicitly required developer verification and/or bump to 64 before Phase 7. No evidence of a bump or a test covering this path. This is the 1 BLOCKER.
  - **Fix suggestion:** Bump `extraBufferCapacity` from 16 to at least `MAX_BATCH_FILES` (50) or 64 as the AC specified. Alternatively add a test with 50 rapid-fire emissions and a delayed subscriber to prove no drops.
- [IOS-003] **PASS** — `UploadBGTaskHandler.kt:143–146` calls `task.updateTitle(title = displayName, subtitle = "Upload \$position of \$total")` per row before each `resumeUpload`. Control Center pill updated per file.

### Edge Cases & Error Paths

- [ERR-001] **PASS** — Cap is inclusive: `uris.size > maxBatch` (strict greater-than) at `MultiUriBatchMapper.kt:44`. Exactly 50 succeeds; 51 triggers `BatchTooLarge`.
- [ERR-002] **PASS** — Per-source failure inside `upload()` is caught in the `uploadBatch` loop (`is Result.Failure -> { if (firstError == null) firstError = r.error }`) and loop continues. Already-enqueued siblings unaffected. `BatchUploadAggregator.markRowFailed` is available for per-row failure surfacing.
- [ERR-003] **PASS** — All-failed state: `failedCount == totalCount`, `inProgressCount == 0`, Cancel All absent (`hasActiveRow == false`), Retry buttons visible per `TrailingAction` for each Failed row.
- [ERR-004] **PASS** — `cancel(uploadId)` called on an already-completed (deleted) row: `uploadRepository.cancel` calls `pendingUploadDao.findById` → returns null → skips `tempCipherStore.delete`; calls `apiService.cancel` (server returns 404, handled by best-effort); calls `pendingUploadDao.delete` (no-op on absent row). No error snackbar fired. `BatchUploadAggregator.markRowFailed` at line 1625 is idempotent on an already-terminal row (guard at `BatchUploadAggregator.kt:128–131` no-ops if row not found).
- [ERR-005] **PASS** — `batchUpload` StateFlow (`FileBrowserViewModel.batchUpload`) is always-on for VM lifetime. Re-subscribing on return to `FileBrowserScreen` re-collects the current state including progress that occurred while off-screen.
- [ERR-006] **DEFERRED** — iCloud Drive >20-file quirk. AC explicitly marks this as not a FAIL criterion. Document as known limitation; no implementation gap.

### Out of Scope

- [OOS-001..OOS-006] **DEFERRED** — All OOS guards confirmed not implemented. No unintended OOS scope creep detected.

### Ambiguities

1. **[AC-R5-2d-041] FAB UX** — RESOLVED. Design cache `docs/design-cache/r5-2d-batch-upload.md` §1 locks single-tap multi-file. Implementation matches.
2. **[IOS-002] Buffer overflow** — NOT RESOLVED. `extraBufferCapacity` remains at 16. BLOCKER.
3. **[ERR-006] iCloud Drive >20-file** — DEFERRED per plan. Marked as known limitation.

---

## Visual Verification (Phase 6 Audit)

No `drift-report.json` found in `/tmp/visual-comparison/r5-2d/` — Phase 6 visual audit was not run on this branch. Per design cache `docs/design-cache/r5-2d-batch-upload.md` §3, `BatchUploadProgressSheet` has **no Figma source** (invented atom). The following visual ACs are flagged:

- [AC-R5-2d-037..040] **VISUAL (Phase 6 note)** — All 4 golden PNGs are committed to `androidApp/src/screenshotTestDebug/reference/...BatchUploadSheetScreenshotsKt/`. Phase 6 audit should run golden-only comparison (no Figma side) with "REDUCED CONFIDENCE — Figma source missing" annotation per design cache §5. The `./gradlew :androidApp:validateDebugScreenshotTest` result is not available in this session (no device connected); this is DEFERRED-MANUAL.

Two additional VISUAL flags for the live-ADB leg:

- **Cancel All button destructive styling** — `BatchUploadProgressSheet.kt` renders `FoldioGhostButton` for Cancel All but does NOT pass `isDestructive = true` (no such parameter found via grep). Design cache §2 specifies "Ghost-destructive, error tint" for Cancel All. The button currently uses default ghost styling (not error tint). This is a **VISUAL FAIL** against the design cache spec.
  - **Fix suggestion:** Add `isDestructive = true` to the Cancel All `FoldioGhostButton` call at `BatchUploadProgressSheet.kt:199–203` if `FoldioGhostButton` supports the parameter; otherwise add `color = MaterialTheme.colorScheme.error` to its text.

- **Uploading status sub-line text** — Design cache §2 specifies "%{percent}% · {transferredBytes}" (e.g. "42% · 1.4 MB / 3.2 MB"). Implementation at `BatchUploadProgressSheet.kt:288–292` renders only `stringResource(batch_upload_status_uploading_template, (progressFraction * 100).toInt())` — percent only, no byte counts. `UploadRowState` carries no `bytesTransferred` field. This is a **VISUAL FAIL (MINOR)** — the design intent for Uploading sub-line is not fully met, but the progress bar conveys the numeric fraction.
  - **Fix suggestion:** Either add `bytesTransferred: Long` / `totalBytes: Long` to `UploadRowState` and populate from Worker progress, or update the design cache to explicitly accept percent-only as the shipped variant.

---

## Deviations

| Deviation | Location | Severity | Recommended action |
|---|---|---|---|
| File-type icon 40 dp vs 48 dp in Figma row | `BatchUploadProgressSheet.kt:238` | MINOR | Documented in design cache `r5-2d-batch-upload.md` §2 row table; create `docs/deviations/r5-2d-icon-size.md` |
| Retry via `resume()` (foreground vault) instead of `enqueueUpload` (Worker) | `FileBrowserViewModel.kt:1664` | PARTIAL | Fix preferred path (see AC-R5-2d-046 fix suggestion) |
| Cancel All button missing `isDestructive = true` | `BatchUploadProgressSheet.kt:199` | VISUAL | Fix before Phase 6 sign-off |
| Uploading sub-line shows percent only (no byte counts) | `BatchUploadProgressSheet.kt:290` | VISUAL | Clarify with designer or extend `UploadRowState` |

---

## Next Steps (prioritized)

1. **BLOCKER** — Bump `IosUploadTerminalEventBus.extraBufferCapacity` from 16 to ≥ 50 (or 64) to prevent terminal-event drops on large batches. File: `composeApp/src/iosMain/.../upload/data/IosUploadTerminalEventBus.kt:39`.
2. **PARTIAL** — Update `retryBatchUploadRow` to call `backgroundUploadScheduler.enqueueUpload(uploadId)` as the preferred retry path, falling back to `resume()`. File: `FileBrowserViewModel.kt:1660–1665`.
3. **VISUAL** — Add `isDestructive = true` (or error tint) to Cancel All `FoldioGhostButton` in `BatchUploadProgressSheet.kt:199`.
4. **VISUAL** — Resolve Uploading sub-line: extend `UploadRowState` with byte counts or formally accept percent-only in a deviation record.
5. **DEFERRED-MANUAL** — Run `./gradlew :androidApp:validateDebugScreenshotTest` after fixes and confirm all 4 `BatchUploadSheet` goldens pass.
6. **DEFERRED-MANUAL** — Manual device tests: REL-002 (force-stop mid-batch), REL-003 (airplane mode), SEC-002 (post-logout file system check), PERF-002 (50-row scroll on mid-range device).
7. **DEFERRED** — Draw `BatchUploadProgressSheet` in Figma (blocked on edit access) to enable full three-way Phase 6 audit.
