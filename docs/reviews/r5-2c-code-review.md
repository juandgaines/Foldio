# Code Review: R5.2c — UploadWorker + BGTaskScheduler

**Branch:** `feature/r5-2c-upload-worker`
**Commits:** `ff414e4`..`36e3e3e`
**Date:** 2026-05-20
**Reviewer:** code-reviewer agent

---

## Summary

APPROVE WITH FINDINGS. The core reliability promise (process-death-safe uploads via Worker/BGTask, silent master-key read, cancel-before-clear ordering at every session-loss site) is correctly implemented across all three gates. One critical defect blocks merge: the `UploadWorker` calls `setForeground()` with `FOREGROUND_SERVICE_TYPE_DATA_SYNC` but neither the source manifest declares `android.permission.FOREGROUND_SERVICE_DATA_SYNC` nor does the `SystemForegroundService` entry carry `android:foregroundServiceType="dataSync"`, causing a guaranteed `ForegroundServiceTypeNotAllowedException` on Android 14+ (targetSdk 36). Three warnings are noted; none block merge on their own.

---

## Required Fixes

### RF-001 — Missing `FOREGROUND_SERVICE_DATA_SYNC` permission and service type declaration

**File:** `androidApp/src/main/AndroidManifest.xml` (all lines)
**Also affects:** WorkManager's `SystemForegroundService` entry — injected via WorkManager's library manifest but overridable via manifest merge.

**Evidence:**
- `UploadWorker.kt:124-131` calls `setForeground(ForegroundInfo(NOTIFICATION_ID, builder.build(), android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC))` on API 29+.
- The app targets SDK 36 (Android 15). On Android 14+ (`Build.VERSION_CODES.UPSIDE_DOWN_CAKE`, API 34), invoking `setForeground()` with a typed service type requires both the manifest permission AND the `<service android:foregroundServiceType>` attribute. If either is absent, Android throws `ForegroundServiceTypeNotAllowedException` synchronously, which WorkManager translates to a `Result.failure()` — the upload would fail on every device running Android 14+.
- The source `AndroidManifest.xml` declares `FOREGROUND_SERVICE` (added by WorkManager's library manifest) but NOT `FOREGROUND_SERVICE_DATA_SYNC`.
- The merged manifest confirms no `foregroundServiceType` attribute is present on the WorkManager `SystemForegroundService`.

**Fix:** Add to `androidApp/src/main/AndroidManifest.xml`:

```xml
<!-- Required for UploadWorker.setForeground() with DATA_SYNC type on API 34+ -->
<uses-permission android:name="android.permission.FOREGROUND_SERVICE_DATA_SYNC" />
```

And override the WorkManager service entry to declare the type:

```xml
<service
    android:name="androidx.work.impl.foreground.SystemForegroundService"
    android:foregroundServiceType="dataSync" />
```

This is a standard manifest-merge override — WorkManager will pick up the merged declaration.

---

## Suggested Follow-ups (defer to R5.2d / W8)

### WARN-001 — `streamResume` silently ignores its `masterKey` parameter

**File:** `composeApp/src/commonMain/kotlin/com/plcoding/foldio/upload/data/UploadRepositoryImpl.kt:327-331`

`streamResume` is annotated `@Suppress("UNUSED_PARAMETER")` and drops `masterKey` immediately. The design rationale is correct (the temp cipher blob is canonical; re-encrypting would produce different ciphertext), but accepting a parameter that is never used means there is no guard against calling `streamResume` with an invalid or zero-key: incorrect callers compile, pass CI, and fail silently at the cipher level. Consider either:

1. Removing the `masterKey` parameter from `streamResume` entirely and asserting it is non-null at the two public call sites (`resume` and `resumeUpload`) before dispatching.
2. Adding a `require(masterKey.size == MasterKey.SIZE_BYTES)` guard before the function body so wrong-key bugs surface early rather than as a ciphertext mismatch 10 chunks later.

### WARN-002 — `UploadBGTaskHandler.completed.getCompleted()` call requires normal completion

**File:** `composeApp/src/iosMain/kotlin/com/plcoding/foldio/upload/data/UploadBGTaskHandler.kt:159`

`completed.getCompleted()` throws if the `CompletableDeferred` was completed exceptionally. Today `completed` is only ever completed via `complete(true)` or `complete(false)`, so this is safe. But if a future change introduces `completeExceptionally(...)` — e.g. for a top-level fatal error — this line would crash the invocation handler silently and the BGTask would never call `setTaskCompletedWithSuccess`, preventing future launches.

Replace with:
```kotlin
val success = completed.getCompleted() == true && it == null
```
→ already present; but wrap in `runCatching` or switch to `completed.await()` inside a `try/catch` to make the exceptional path explicit.

### WARN-003 — iOS BGTask re-enqueue passes only `remaining.first().uploadId` as a hint

**File:** `composeApp/src/iosMain/kotlin/com/plcoding/foldio/upload/data/UploadBGTaskHandler.kt:170`

When re-submitting after budget expiry, `scheduler.enqueueUpload(remaining.first().uploadId)` is called. On iOS `IosBackgroundUploadScheduler.enqueueUpload` ignores the `uploadId` argument (single shared identifier — by design per the KDoc). Passing `.first().uploadId` is harmless but potentially misleading to future readers. Consider passing a sentinel constant or documenting the API surface to accept `""` when the upload identity is irrelevant on iOS.

### WARN-004 — `WorkManagerUploadProgressSource.emittedWorkIds` is a non-thread-safe mutable set inside `transform`

**File:** `composeApp/src/androidMain/kotlin/com/plcoding/foldio/upload/data/UploadProgressObserver.android.kt:39-74`

`emittedWorkIds` is a `mutableSetOf<String>()` captured in the `transform` closure. WorkManager's `getWorkInfosByTagFlow` emits on the main thread; `transform` collects on the same coroutine context, so in practice there is no concurrent mutation today. However, if a future subscriber collects on a different dispatcher, the set is not thread-safe. Switching to `ConcurrentHashMap<String, Unit>` or guarding with a `Mutex` would eliminate the latent data race.

---

## Verified Gates

| # | Gate | Result | Evidence |
|---|------|--------|----------|
| 1 | **ADR-011 — Worker reads via `WorkerMasterKeyProvider.unwrapWorkerKey()`** | PASS | `UploadWorker.kt:47,54` — `workerMasterKeyProvider: WorkerMasterKeyProvider by inject()` then `workerMasterKeyProvider.unwrapWorkerKey()`. No reference to `MasterKeyVault` in `UploadWorker.kt`. |
| 2 | **Logout security gate — cancel-before-clear at all three sites** | PASS | `AuthRepositoryImpl.logout()` lines 383-393: `masterKeyStore.clear()` clears only DEVICE_CREDENTIAL/BIOMETRIC aliases (confirmed via `clearInternal()` at `MasterKeyStore.android.kt:249-263` — `WORKER_ALIAS` is NOT in `EnrolmentKind.entries`); then `cancelAllUploads()` at 388; then `clearWorkerKey()` at 393. Order is correct. `confirmPasswordChange()` lines 356-365: identical correct order. `TokenRefresher.tryRefresh()` lines 107-117 (null-token branch) and 148-157 (refresh-failure branch): both call `cancelAllUploadsBestEffort()` before `masterKeyStore.clearWorkerKey()`. |
| 3 | **`upload()` is enqueue-and-return** | PASS | `UploadRepositoryImpl.kt:130-257`: encrypts to temp store, calls `/uploads/initiate`, `pendingUploadDao.upsert(...)`, then `backgroundUploadScheduler.enqueueUpload(uploadId)` at line 255, then immediately `return Result.Success(uploadId)` at line 256. No `await` on Worker completion. |
| 4 | **`resumeUpload(uploadId, masterKey)` extraction** | PASS | `UploadRepositoryImpl.kt:266-275`: accepts `masterKey` as parameter, calls `streamResume(uploadId, masterKey)`. No call to `MasterKeyVault.get()`. Worker reaches the chunk loop purely via the externally-provided key (the `@Suppress("UNUSED_PARAMETER")` on `streamResume` is a design concern noted in WARN-001, not a gate failure). |
| 5 | **`UploadProgressObserver` shape** | PASS | `UploadProgressObserver.kt:38-59`: `interface UploadProgressSource` + plain-class `UploadProgressObserver(source)` in commonMain. Android actual `WorkManagerUploadProgressSource` wraps `getWorkInfosByTagFlow(UploadWorker.TAG)`, maps `SUCCEEDED` → `Completed` and `FAILED/CANCELLED` → `Failed` (`UploadProgressObserver.android.kt:55-73`). iOS actual `IosUploadProgressSource` returns `emptyFlow()` with `[FUTURE-PHASE] STUB` KDoc (`UploadProgressObserver.ios.kt:7`). KDoc tag present per `feedback_prod_stub_kdoc_convention`. |
| 6 | **`FileBrowserViewModel.onStart()` collects observer** | PASS | `FileBrowserViewModel.kt:77-97`: `observeUploadTerminalEvents()` is called inside `.onStart { }` on `_state` before `.stateIn(...)`. Not in `init {}`. Matches `feedback_vm_onstart_pattern`. |
| 7 | **`POST_NOTIFICATIONS` in manifest** | PASS | `androidApp/src/main/AndroidManifest.xml:8`: `<uses-permission android:name="android.permission.POST_NOTIFICATIONS" />` present. Runtime request flow owned by `NotificationsRationaleScreen` (pre-existing). |
| 8 | **No plaintext key bytes logged** | PASS | Grepped `UploadWorker.kt`, `AndroidBackgroundUploadScheduler.kt`, `UploadBGTaskHandler.kt`, `UploadProgressObserver.android.kt`, `UploadProgressObserver.ios.kt` for `Log.*`, `NSLog`, `println`. Zero matches. `UploadBGTaskHandler` uses `FoldioLogger` and logs only counts and terminal states (e.g., `"Draining ${pending.size} pending upload(s)"` — no key bytes, no full uploadId paths). |
| 9 | **iOS BGTask hygiene** | PASS | `UploadBGTaskHandler.kt:95-98`: `expirationHandler` installed before the work launches. `setTaskCompletedWithSuccess` called on the main queue via `dispatch_async` for both happy path (line 161) and expiration path (line 98 completes `completed` with `false`, then `invokeOnCompletion` fires). Re-submission at lines 165-172 on expiry when rows remain. `IosBackgroundUploadScheduler` uses `BGProcessingTaskRequest` with `requiresNetworkConnectivity = true`. |
| 10 | **Architecture compliance** | PASS | `UploadWorker` in `androidMain`. `AndroidBackgroundUploadScheduler` in `androidMain`. `IosBackgroundUploadScheduler` + `UploadBGTaskHandler` in `iosMain`. `BackgroundUploadScheduler` interface + `UploadProgressObserver` + `WorkerMasterKeyProvider` in `commonMain`. DI wiring uses `single<Interface> { ConcreteImpl(...) }` pattern in platform modules. `UploadRepositoryImpl` is `internal`. No presentation → data imports. |

---

## Architecture Checklist Results

- [x] Domain layer has no platform imports
- [x] DTOs do not leak to domain (mappers at boundary)
- [x] ViewModel depends on domain interfaces, not data implementations
- [x] No cross-feature imports outside `core/`
- [x] DI wiring uses interfaces
- [x] `upload()` returns `Result<String, UploadError>` immediately (enqueue-and-return contract)
- [x] `resumeUpload()` accepts externally-provided `MasterKey` — no `MasterKeyVault` call
- [x] One-time events via `Channel<Event>` + `receiveAsFlow()` (separate `uploadEventChannel`)
- [x] `UploadProgressObserver` shape: `interface UploadProgressSource` + plain-class wrapper in commonMain
- [x] iOS stub: `[FUTURE-PHASE] STUB` KDoc present
- [x] Cancel-before-clear ordering verified at all three logout sites
- [x] No `runBlocking` in production code
- [x] No `GlobalScope` — `UploadBGTaskHandler` uses local `CoroutineScope(SupervisorJob())` with explicit `scope.cancel()` at end
- [x] `FOREGROUND_SERVICE` permission present (from WorkManager lib manifest)
- [x] `POST_NOTIFICATIONS` permission present
- [ ] `FOREGROUND_SERVICE_DATA_SYNC` permission present — **MISSING (RF-001)**
- [ ] `SystemForegroundService` declares `foregroundServiceType="dataSync"` — **MISSING (RF-001)**
- [x] No plaintext keys or sensitive data logged
- [x] `expirationHandler` installed before work starts (iOS)
- [x] `setTaskCompletedWithSuccess` called on both happy and error paths (iOS)
- [x] BGTask re-submits when rows remain after budget expiry (iOS)
