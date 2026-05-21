# Feature: R5.2c — UploadWorker (Android WorkManager) + BGTaskScheduler (iOS)
## Primary Spec: docs/spec-sections/003-upload-download-spec.md
## Related Specs:
- docs/decisions/011-worker-accessible-master-key.md (ADR-011 — reliability promise)
- docs/spec-sections/014-reliability-spec.md (uploads survive app kill + device restart)
- docs/spec-sections/015-security-spec.md (at-rest encryption; no plaintext leak on logout)
- docs/spec-sections/016-data-durability-spec.md (PendingUploadEntity never lost mid-session)
- docs/spec-sections/008-offline-access-spec.md (uploads blocked offline; no offline write queue)
- docs/spec-sections/013-performance-spec.md (chunk-loop main-safety; UI never blocks)

---

## Acceptance Criteria

### Section 1 — `BackgroundUploadScheduler` expect surface (commonMain)

- [ ] [AC-R5-2c-001] [ARCH] `expect class BackgroundUploadScheduler` is declared in `composeApp/src/commonMain/kotlin/com/plcoding/foldio/upload/data/BackgroundUploadScheduler.kt` with exactly two methods: `fun enqueueUpload(uploadId: String)` and `fun cancelUpload(uploadId: String)`. No suspend modifier — scheduling is synchronous at the call site. — plan §R5.2c Deliverables; CLAUDE.md §kmp-platform-specific
- [ ] [AC-R5-2c-002] [ARCH] The expect class carries no business logic; all scheduling logic resides exclusively in the platform `actual` classes. — CLAUDE.md §Architecture; kmp-platform-specific skill
- [ ] [AC-R5-2c-003] [ARCH] `BackgroundUploadScheduler` is bound in the upload DI module (`UploadModule.kt`) using a platform-specific binding (Android module provides the Android actual; iOS module provides the iOS actual). No single factory shared across platforms. — plan §R5.2c Deliverables; kmp-di-module skill
- [ ] [AC-R5-2c-004] [FUNCTIONAL] A unit test in `commonTest` verifies that the `BackgroundUploadScheduler` interface contract compiles and that a fake implementation satisfying the surface is accepted by callers (`UploadRepositoryImpl` post-refactor). — plan §R5.2c Test plan

---

### Section 2 — Android `UploadWorker`

- [ ] [AC-R5-2c-005] [FUNCTIONAL] `UploadWorker` extends `CoroutineWorker` and is declared in `composeApp/src/androidMain/kotlin/com/plcoding/foldio/upload/data/UploadWorker.kt`. — plan §R5.2c Critical files
- [ ] [AC-R5-2c-006] [FUNCTIONAL] `UploadWorker.doWork()` reads the `uploadId` from `inputData.getString("uploadId")`; if the key is absent or blank the Worker returns `Result.failure()` immediately (no NPE). — plan §R5.2c Deliverables
- [ ] [AC-R5-2c-007] [FUNCTIONAL] `UploadWorker.doWork()` resolves `UploadRepository` and `WorkerMasterKeyProvider` via `GlobalContext.get()` (Koin) — never via constructor injection alone, because WorkManager constructs Workers via reflection. — plan §R5.2c Deliverables; kmp-background-task skill
- [ ] [AC-R5-2c-008] [FUNCTIONAL] `UploadWorker.doWork()` calls `workerMasterKeyProvider.unwrapWorkerKey()`. If the result is `null`, it returns `Result.failure()` (not `Result.retry()`) — a null key at Worker runtime means the user is logged out or the device has not yet unlocked; retrying without a key would spin forever. — plan §R5.2c Deliverables; ADR-011 §Decision
- [ ] [AC-R5-2c-009] [FUNCTIONAL] `UploadWorker.doWork()` calls `uploadRepository.resumeUpload(uploadId, masterKey)` (new method — see Section 5). The master key is passed as a parameter, not read from `MasterKeyVault`. — plan §R5.2c Deliverables; ADR-011
- [ ] [AC-R5-2c-010] [FUNCTIONAL] `UploadWorker` calls `setForeground(createForegroundInfo(progress))` to post a sticky notification with a progress bar while the upload is running. The notification channel ID is `"upload_progress"`; the channel is created lazily on first use (not in Application.onCreate). — plan §R5.2c Deliverables; spec-003 §3.3 "Background progress"
- [ ] [AC-R5-2c-011] [FUNCTIONAL] As each chunk completes, `UploadWorker` calls `setProgress(workDataOf("completedChunks" to N, "totalChunks" to M))` so `WorkManager.getWorkInfoByIdLiveData` / `getWorkInfosByTagFlow` observers receive live progress. — plan §R5.2c Deliverables; spec-003 §3.3
- [ ] [AC-R5-2c-012] [FUNCTIONAL] On a transient failure (network error, server 5xx), `UploadWorker.doWork()` returns `Result.retry()`. On a permanent failure (auth error, ciphertext digest mismatch, `UploadError.VaultLocked`, malformed session), it returns `Result.failure()`. — plan §R5.2c Deliverables; spec-003 §3.3 "Maximum retries"
- [ ] [AC-R5-2c-013] [FUNCTIONAL] `UploadWorker` catches `CancellationException` and re-throws it (structured concurrency contract — per `feedback_data_layer_patterns`). It does NOT swallow cancellation. — CLAUDE.md §kmp-coroutines; feedback_data_layer_patterns
- [ ] [AC-R5-2c-014] [A11Y] The foreground notification posted by `UploadWorker` has a non-empty `contentTitle` (e.g., the file display name) and a `contentText` showing percentage or chunk progress, making it screen-reader accessible via the notification shade. — spec-003 §3.3 "Background progress"

---

### Section 3 — Android `BackgroundUploadScheduler` actual

- [ ] [AC-R5-2c-015] [FUNCTIONAL] The Android actual enqueues work via `WorkManager.getInstance(context).enqueueUniqueWork(uploadId, ExistingWorkPolicy.KEEP, ...)`. Using `KEEP` means a duplicate enqueue for the same `uploadId` is a no-op — no duplicate Worker instances. — plan §R5.2c Deliverables
- [ ] [AC-R5-2c-016] [FUNCTIONAL] The `OneTimeWorkRequest` is built with: `NetworkType.CONNECTED` constraint, `setRequiresStorageNotLow(true)` constraint, and exponential backoff with an initial delay of 30 seconds. — plan §R5.2c Deliverables
- [ ] [AC-R5-2c-017] [FUNCTIONAL] The `OneTimeWorkRequest` adds the tag `"upload"` so `WorkManager.cancelAllWorkByTag("upload")` cancels all in-flight uploads on logout. — plan §R5.2c Deliverables; ADR-011 §Consequences
- [ ] [AC-R5-2c-018] [FUNCTIONAL] The `uploadId` string is passed to the Worker via `workDataOf("uploadId" to uploadId)`. No other input data fields are required at the Worker boundary (all other state lives in `PendingUploadEntity`). — plan §R5.2c Deliverables
- [ ] [AC-R5-2c-019] [FUNCTIONAL] `cancelUpload(uploadId)` cancels work by unique name (`WorkManager.cancelUniqueWork(uploadId)`), not by tag, so it cancels only the specific upload rather than all uploads. — plan §R5.2c Deliverables; spec-003 §3.3 "Cancellation"

---

### Section 4 — iOS `BGProcessingTaskRequest` actual

- [ ] [AC-R5-2c-020] [FUNCTIONAL] The iOS actual registers `BGProcessingTaskRequest` with identifier `com.plcoding.foldio.upload` and `requiresNetworkConnectivity = true`. — plan §R5.2c Deliverables
- [ ] [AC-R5-2c-021] [ARCH] The task identifier `com.plcoding.foldio.upload` is registered in `iOSApp.swift` (or the KMP-equivalent launch delegate) via `BGTaskScheduler.shared.register(forTaskWithIdentifier:using:launchHandler:)` before `application(_:didFinishLaunchingWithOptions:)` returns. — plan §R5.2c Deliverables; Apple BGTaskScheduler docs
- [ ] [AC-R5-2c-022] [FUNCTIONAL] The iOS BGTask launch handler calls `uploadRepository.resumeUpload(uploadId, masterKey)` inside a structured coroutine scope and calls `task.setTaskCompleted(success:)` in the `expirationHandler` and on completion. A task that does not call `setTaskCompleted` will prevent future background launches. — plan §R5.2c Deliverables; Apple BGTask contract
- [ ] [AC-R5-2c-023] [FUNCTIONAL] The iOS actual reads the `masterKey` via `WorkerMasterKeyProvider.unwrapWorkerKey()`. If null (slot absent or pre-first-unlock), the handler calls `task.setTaskCompleted(success: false)` without throwing. — plan §R5.2c Deliverables; ADR-011
- [ ] [AC-R5-2c-024] [FUNCTIONAL] During a simulator test, executing `e -l objc -- (void)[[BGTaskScheduler sharedScheduler] _simulateLaunchForTaskWithIdentifier:@"com.plcoding.foldio.upload"]` in lldb triggers the handler and the upload progresses without a biometric prompt. — plan §R5.2c Test plan Manual iOS
- [ ] [AC-R5-2c-025] [FUNCTIONAL] `cancelUpload(uploadId)` on iOS cancels the pending `BGTask` request by calling `BGTaskScheduler.shared.cancel(taskRequestWithIdentifier:)`. — plan §R5.2c Deliverables

---

### Section 5 — `UploadRepository.resumeUpload(uploadId, masterKey)` refactor

- [ ] [AC-R5-2c-026] [FUNCTIONAL] `UploadRepository` interface is extended with `suspend fun resumeUpload(uploadId: String, masterKey: MasterKey): Result<Item, UploadError>`. The existing `resume(uploadId: String)` method remains (foreground path — reads key from `MasterKeyVault`), with no behaviour change to it. — plan §R5.2c Deliverables; `UploadRepository.kt` current interface
- [ ] [AC-R5-2c-027] [FUNCTIONAL] `UploadRepositoryImpl.resumeUpload(uploadId, masterKey)` extracts the chunk-streaming loop body currently inside `upload()` into a private helper `streamResume(uploadId, masterKey, record)` and delegates to it. The `masterKey` parameter bypasses `MasterKeyVault.get()` entirely. — plan §R5.2c Deliverables; `UploadRepositoryImpl.kt:256+`
- [ ] [AC-R5-2c-028] [FUNCTIONAL] `UploadRepositoryImpl.upload()` is refactored to: (a) encrypt plaintext to temp cipher file, (b) persist `PendingUploadEntity` with `lastSuccessfulChunk = -1`, (c) call `backgroundUploadScheduler.enqueueUpload(uploadId)`, (d) return `Result.Success(item)` only after the Worker-driven flow completes — OR the call site in `FileBrowserViewModel` observes the result via `WorkManager.getWorkInfosByTagFlow`. [AMBIGUOUS: the exact synchronisation contract between the ViewModel and Worker result needs to be decided — the plan implies `upload()` itself may not block for Worker completion, relying on the ViewModel observing WorkInfo state instead.] — plan §R5.2c Deliverables
- [ ] [AC-R5-2c-029] [FUNCTIONAL] `resumeUpload` resumes from `PendingUploadEntity.lastSuccessfulChunk + 1` (querying the server via `GET /uploads/{id}/status` first), not from chunk 0. This means a force-stop mid-upload followed by relaunch never re-sends already-confirmed chunks. — spec-003 §3.3 "Resume after app kill"; ADR-011
- [ ] [AC-R5-2c-030] [FUNCTIONAL] `resumeUpload` does NOT re-encrypt the source file — it reads the ciphertext from `PendingUploadEntity.temporaryCipherFilePath` (the temp cipher blob written during the original `upload()` call). Re-deriving nonces is explicitly prohibited (per `UploadRepositoryImpl` §Resume semantics KDoc). — `UploadRepositoryImpl.kt` §Resume semantics
- [ ] [AC-R5-2c-031] [FUNCTIONAL] A unit test in `commonTest` verifies that `resumeUpload(uploadId, masterKey)` with a valid `PendingUploadEntity` resumes from `lastSuccessfulChunk + 1` (using a fake `UploadApiService` that records which chunk indices were sent). — plan §R5.2c Test plan

---

### Section 6 — AndroidManifest + notification permission

- [ ] [AC-R5-2c-032] [FUNCTIONAL] `androidApp/src/main/AndroidManifest.xml` declares `<uses-permission android:name="android.permission.POST_NOTIFICATIONS" />`. — plan §R5.2c Deliverables; Android API 33+ requirement
- [ ] [AC-R5-2c-033] [FUNCTIONAL] A runtime permission request for `POST_NOTIFICATIONS` is shown when the first upload is initiated on API 33+ devices. On API 29–32 (minSdk=29) the request is skipped entirely — no compile-time error on pre-33 code paths. — plan §R5.2c Deliverables; CLAUDE.md §Key Configuration minSdk=29
- [ ] [AC-R5-2c-034] [FUNCTIONAL] If the user denies `POST_NOTIFICATIONS`, the upload still proceeds and completes silently. The only degradation is no notification in the shade. No error is surfaced for the permission denial itself. — plan §R5.2c Test plan sad paths; spec-003 §3.3

---

### Section 7 — UI integration (`FileBrowserViewModel` progress source swap)

- [ ] [AC-R5-2c-035] [FUNCTIONAL] `FileBrowserViewModel` on Android replaces the R5.2a direct `SharedFlow` subscription (`UploadRepository.observeProgress()`) with `WorkManager.getInstance(context).getWorkInfosByTagFlow("upload")` for progress updates. — plan §R5.2c Deliverables
- [ ] [AC-R5-2c-036] [FUNCTIONAL] `FileBrowserViewModel` on iOS replaces the R5.2a `SharedFlow` subscription with `UploadProgressRegistry` (or an equivalent iOS-specific observable) to receive upload progress without direct coupling to the `BGTask` lifecycle. — plan §R5.2c Deliverables
- [ ] [AC-R5-2c-037] [FUNCTIONAL] The R5.2a snackbar (`FoldioSnackbar` with progress overlay) continues to fire from the new `WorkManager.getWorkInfosByTagFlow` source — the snackbar trigger is driven by `WorkInfo.State` transitions (RUNNING → SUCCEEDED/FAILED), not removed. — plan §R5.2c Deliverables; spec-003 §3.3 "Background progress"
- [ ] [AC-R5-2c-038] [FUNCTIONAL] Upload progress survives Compose recomposition: because the source is `WorkManager.getWorkInfosByTagFlow` (a system-backed observable), relaunching the screen mid-upload re-attaches to the same in-flight WorkInfo without re-initiating the upload. — plan §R5.2c Deliverables; spec-003 §3.3

---

### Section 8 — Reliability gate (ADR-011 promise)

- [ ] [AC-R5-2c-039] [FUNCTIONAL] Instrumented test `UploadWorkerResumeAfterKillTest`: enqueue a simulated upload on a throttled network → issue `adb shell am force-stop com.plcoding.foldio` mid-upload → relaunch within 60 seconds → `WorkInfo.State` transitions to `RUNNING` again and the upload reaches `SUCCEEDED` from a non-zero chunk index. — plan §R5.2c Test plan Instrumented; spec-003 §3.3 "Resume after app kill"
- [ ] [AC-R5-2c-040] [FUNCTIONAL] Instrumented test `UploadWorkerNoBiometricPromptTest`: while a biometric prompt is NOT visible, force-stop + relaunch → upload completes; assert no `BiometricPrompt` was requested during the Worker run (Worker reads key silently from slot). — plan §R5.2c Test plan Instrumented; ADR-011 §Decision
- [ ] [AC-R5-2c-041] [FUNCTIONAL] Manual verification (ADR-011 reliability gate): pick a ~50 MB file → force-stop mid-upload → relaunch within 60 s → notification reappears with non-zero progress at or past the kill point — not restarting from zero. — plan §R5.2c Test plan Manual Android happy path
- [ ] [AC-R5-2c-042] [FUNCTIONAL] After device reboot during an upload, the WorkManager-scheduled Worker resumes the upload automatically upon next device unlock (device-boot constraint satisfied). A background notification appears indicating upload is resuming. — spec-003 §3.3 "Resume after device restart"

---

### Section 9 — Logout-during-upload security gate

- [ ] [AC-R5-2c-043] [SECURITY] Instrumented test `LogoutDuringUploadTest`: start upload → call `SessionManager.clearSession()` → assert `WorkManager.cancelAllWorkByTag("upload")` ran (verify via `WorkInfo.State.CANCELLED`) AND `MasterKeyStore.unwrapWorkerKey()` returns null AND the `temp_cipher` directory contains no plaintext chunk files. — plan §R5.2c Test plan Instrumented; ADR-011 §Consequences
- [ ] [AC-R5-2c-044] [SECURITY] `SessionManager.clearSession()` calls `WorkManager.cancelAllWorkByTag("upload")` BEFORE calling `MasterKeyStore.clearWorkerKey()` so that any Worker already reading the key finishes its current chunk operation and then terminates, rather than having the key vanish mid-read causing an undefined exception. [AMBIGUOUS: ordering guarantee between cancelAllWorkByTag completion and clearWorkerKey is not specified in the plan; verifier should confirm ordering is documented in code.] — ADR-011 §Consequences
- [ ] [AC-R5-2c-045] [SECURITY] After logout completes, `adb shell run-as com.plcoding.foldio ls files/` shows `worker_master_key.bin` is absent (no residue). — plan §R5.2c Test plan Manual logout security gate
- [ ] [AC-R5-2c-046] [SECURITY] On iOS, after logout, `xcrun simctl spawn booted log show --predicate 'subsystem == "com.plcoding.foldio"' --last 1m` confirms `clearWorkerKey` ran and the BGTask was cancelled. — plan §R5.2c Test plan Manual iOS
- [ ] [AC-R5-2c-047] [SECURITY] No plaintext file bytes are written to disk at any point during `resumeUpload`. The Worker reads ciphertext from `PendingUploadEntity.temporaryCipherFilePath` and streams it directly to the API — no intermediate plaintext temp file is created by the Worker. — spec-003 §3.4; ADR-011; `UploadRepositoryImpl` §Resume semantics

---

### Cross-Cutting: Reliability

- [ ] [REL-001] Upload survives app kill: force-stopping the app during an upload and relaunching within 60 s resumes from the last confirmed chunk — not from chunk 0. — CLAUDE.md §Reliability; spec-003 §3.3 "Resume after app kill"
- [ ] [REL-002] Upload survives device restart: rebooting mid-upload causes the WorkManager-scheduled Worker to restart after user-unlock; the upload resumes from `PendingUploadEntity.lastSuccessfulChunk + 1`. — CLAUDE.md §Reliability; spec-003 §3.3 "Resume after device restart"
- [ ] [REL-003] Network loss during Worker execution causes the Worker to return `Result.retry()` with exponential backoff (initial 30 s). When connectivity is restored, WorkManager reschedules and the upload resumes from the last confirmed chunk. — CLAUDE.md §Reliability; spec-003 §3.3 "Resume after connectivity loss"
- [ ] [REL-004] Storage-low during upload: the `setRequiresStorageNotLow(true)` constraint prevents the Worker from starting or continuing when device storage is critically low; a storage-full warning is surfaced to the user via the snackbar. — spec-003 §3.3 "Storage full"

---

### Cross-Cutting: Security

- [ ] [SEC-001] The Worker reads the master key exclusively from `WorkerMasterKeyProvider.unwrapWorkerKey()` (backed by `MasterKeyStore.unwrapWorkerKey()`). The Worker never touches `MasterKeyVault` (in-memory foreground vault). — ADR-011 §Decision; `WorkerMasterKeyProvider.kt`
- [ ] [SEC-002] The Worker slot key (`foldio_worker_master_key` on Android; `com.plcoding.foldio.worker_master_key` on iOS) is sealed under platform hardware (Android Keystore TEE / iOS Secure Enclave-backed Keychain). No plaintext master key is written to app-accessible storage. — ADR-011 §Why this is still safe
- [ ] [SEC-003] The Worker slot is cleared synchronously on `SessionManager.clearSession()` before any follow-on logout flow completes. — ADR-011 §Consequences; spec-015 §Security

---

### Cross-Cutting: Offline

- [ ] [OFF-001] If the device is offline when the user initiates an upload, the Worker's `NetworkType.CONNECTED` constraint prevents it from starting; the upload remains in a ENQUEUED state until connectivity is restored. No offline write queue is introduced. — CLAUDE.md §Offline; spec-003 §3.1 "Out of scope"
- [ ] [OFF-002] Previously downloaded file records remain accessible offline during an upload (the upload Worker does not affect local cache reads). — CLAUDE.md §Offline

---

### Cross-Cutting: Performance

- [ ] [PERF-001] The chunk-streaming loop inside `resumeUpload` runs on `dispatchers.default` (not `Dispatchers.Main`). The UI thread is never blocked by crypto or network I/O during a Worker-driven upload. — CLAUDE.md §Performance; kmp-coroutines skill; `UploadRepositoryImpl` pattern
- [ ] [PERF-002] `WorkManager.getWorkInfosByTagFlow("upload")` subscription in `FileBrowserViewModel` is collected in `viewModelScope` and does not leak across configuration changes (the ViewModel owns the scope). — CLAUDE.md §Performance; feedback_vm_onstart_pattern

---

### Cross-Cutting: Data Durability

- [ ] [DUR-001] `PendingUploadEntity` is never deleted by the Worker on a transient failure (retry path). The row is only deleted on successful completion or user-initiated cancellation. — CLAUDE.md §Data Durability; spec-016
- [ ] [DUR-002] The temp ciphertext file (`temporaryCipherFilePath`) is deleted only after a successful `POST /uploads/complete` confirmation or after a user-initiated `cancel()` call. A Worker crash or force-stop does not orphan an inconsistent ciphertext file without a corresponding `PendingUploadEntity`. — CLAUDE.md §Data Durability; `UploadRepositoryImpl` §What happens on cancel

---

### Platform-Specific Requirements

#### Android

- [ ] [AND-001] `UploadWorker` is declared in `composeApp/src/androidMain/` (not `androidApp/`) so it shares the KMP Koin graph injected in `composeApp`. — plan §R5.2c Critical files; CLAUDE.md §Module Structure
- [ ] [AND-002] `BackgroundUploadScheduler.android.kt` actual is declared in `composeApp/src/androidMain/`. It receives `Context` via constructor injection (provided by the Koin Android context binding, not via `ApplicationContext` hardcoding). — plan §R5.2c Critical files; kmp-di-module skill
- [ ] [AND-003] The notification channel `"upload_progress"` is created with `NotificationManager.IMPORTANCE_LOW` (progress notifications should not make sound) and is lazily initialised on first use rather than in `Application.onCreate`. — plan §R5.2c Deliverables; Android notification channel docs
- [ ] [AND-004] `UploadWorker` instrumented tests use `WorkManagerTestInitHelper.initializeTestWorkManager(context, Configuration.Builder().setExecutor(SynchronousExecutor()).build())` — the exact pattern established by `WorkManagerInfrastructureInstrumentedTest.kt` (Track A). No alternative WorkManager test initialisation strategy is introduced. — `WorkManagerInfrastructureInstrumentedTest.kt`; plan §Test-infrastructure tracks §Track A

#### iOS

- [ ] [IOS-001] The BGTask identifier `com.plcoding.foldio.upload` is added to the `Info.plist` `BGTaskSchedulerPermittedIdentifiers` array. Without this entry, `BGTaskScheduler.shared.register(...)` silently fails on device. — Apple BGTaskScheduler docs
- [ ] [IOS-002] The iOS actual `BackgroundUploadScheduler.ios.kt` calls `task.expirationHandler` to cancel the active coroutine scope when the OS requests task expiration, then calls `task.setTaskCompleted(success: false)`. Failing to handle expiration can cause the app to be killed by the OS watchdog. — Apple BGTask contract
- [ ] [IOS-003] Security-scoped URL access started for any temp file path during `resumeUpload` is released via `stopAccessingSecurityScopedResource()` after the Worker-equivalent completes, even if the upload fails. — iOS file-access contract; feedback_ios_build_hygiene

---

### Edge Cases & Error Paths

- [ ] [ERR-001] When `UploadWorker` receives a `null` master key from `WorkerMasterKeyProvider` (user logged out mid-flight), it returns `Result.failure()` — no NPE, no retry loop, no plaintext key fallback. The corresponding `PendingUploadEntity` row remains for future manual retry after re-login. — plan §R5.2c Deliverables; ADR-011
- [ ] [ERR-002] When the server returns `400 CHUNK_CHECKSUM_MISMATCH`, `UploadWorker` returns `Result.failure()` (permanent — ciphertext integrity violation) rather than `Result.retry()`. — spec-003 §3.4; `UploadRepositoryImpl` existing error mapping
- [ ] [ERR-003] When `POST /uploads/complete` fails with a transient error (5xx), the Worker returns `Result.retry()` and the `PendingUploadEntity` row is not deleted. On retry, `resumeUpload` checks server status first (`GET /uploads/{id}/status`) — if the server already completed the upload, the Worker returns `Result.success()` without re-uploading chunks. — spec-003 §3.3 "Session expiry"; `UploadRepositoryImpl.resume` status check
- [ ] [ERR-004] When the `PendingUploadEntity` row is absent for an `uploadId` passed to `resumeUpload`, the method returns `Result.Failure(UploadError.SourceUnreadable(...))` — mirroring the existing `resume()` path (line 258–261 of `UploadRepositoryImpl.kt`). — `UploadRepositoryImpl.kt:258`
- [ ] [ERR-005] When the temp ciphertext file referenced by `PendingUploadEntity.temporaryCipherFilePath` is missing (e.g. user cleared app cache), `resumeUpload` returns `Result.Failure(UploadError.SourceUnreadable(...))` and the `PendingUploadEntity` row is deleted (upload cannot be resumed without the ciphertext). — spec-003 §3.3; DUR-002
- [ ] [ERR-006] When the maximum WorkManager retry count is exhausted, `WorkInfo.State` transitions to `FAILED`. The ViewModel observing `getWorkInfosByTagFlow` receives this state and emits a `UploadFailed` one-time event; the snackbar shows a clear error message with a manual retry action. — spec-003 §3.3 "Maximum retries"
- [ ] [ERR-007] When `POST_NOTIFICATIONS` permission is denied on API 33+, `UploadWorker.setForeground(...)` throws a `ForegroundServiceStartNotAllowedException` (or a security exception). This must be caught and handled gracefully — the upload continues in the background without the foreground service notification, and no crash occurs. — plan §R5.2c Test plan sad paths; Android API 33 foreground service docs

---

### Out of Scope (do not FAIL these in acceptance)

- [ ] [OOS-001] [OUT-OF-SCOPE] Concurrent upload limit tuning — single sequential Worker queue; concurrency configuration deferred to W8. — plan §R5.2c Out of scope
- [ ] [OOS-002] [OUT-OF-SCOPE] Pause/resume from UI — cancel only in R5.2c; pause UI comes with Downloads feature in W5b. — plan §R5.2c Out of scope
- [ ] [OOS-003] [OUT-OF-SCOPE] Wi-Fi-only network preference — defaulting to `NetworkType.CONNECTED`; user preference setting deferred to W4 settings. — plan §R5.2c Out of scope
- [ ] [OOS-004] [OUT-OF-SCOPE] Multi-file selection and batch upload — single-file Worker queue only; batch upload is R5.2d. — plan §R5.2d; plan §R5.2c Out of scope
- [ ] [OOS-005] [OUT-OF-SCOPE] Full `UploadProgressSheet` bottom sheet — R5.2c only needs the R5.2a snackbar + Worker notification; the full progress sheet is W8 polish. — plan §R5.2a "Minimal progress UI"
- [ ] [OOS-006] [OUT-OF-SCOPE] Photo Picker (`ActivityResultContracts.PickVisualMedia`) — `OpenDocument` for all file types; photo-specific picker is camera feature scope. — plan §R5.2a Out of scope
- [ ] [OOS-007] [OUT-OF-SCOPE] KEK change / password rotation impacting Worker slot — deferred to W5'/W6. — plan §R5.2b Out of scope

---

## Ambiguous Items

The following items require clarification before the acceptance-verifier can mark them PASS or FAIL:

1. **[AC-R5-2c-028] Upload() synchronisation contract** — The plan implies `upload()` enqueues a Worker and returns, but does not specify whether the caller (ViewModel) blocks on Worker completion or observes `WorkInfo` state asynchronously. The ViewModel's `UploadCompleted` one-time event timing depends on this. Developer should document the chosen contract in the `UploadRepositoryImpl` KDoc before Phase 7.

2. **[AC-R5-2c-044] clearWorkerKey vs cancelAllWorkByTag ordering** — ADR-011 states logout must clear the slot synchronously but does not specify whether `cancelAllWorkByTag` must complete before `clearWorkerKey` is called. If the Worker is mid-read when the key is cleared, a concurrent access window exists. Developer should document the ordering decision in `SessionManager.clearSession()` before Phase 7.
