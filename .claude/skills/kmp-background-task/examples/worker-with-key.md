# Flavor B — Worker with encryption / secret material (end-to-end)

The R5.2c pattern in full. Foldio reference impls are linked at each section.

## The three load-bearing pieces

| Piece | Why it exists | Ref impl |
|---|---|---|
| **WorkerKeyProvider** | The Worker runs after process death; the in-memory `MasterKeyVault` is empty by then. Worker reads the key from a hardware-sealed secure-storage slot the foreground populated at login. | `composeApp/src/commonMain/kotlin/com/plcoding/foldio/upload/data/WorkerMasterKeyProvider.kt` |
| **Persistent on-disk temp state** | Anything the Worker re-reads on re-invoke MUST be on disk. In-memory state vanishes on process kill. File-backed under `filesDir` / `NSDocumentDirectory`. | `AndroidFileTempCipherStore.kt`, `IosFileTempCipherStore.kt` |
| **Terminal-event bus** | The Worker emits `Completed` / `Failed` for the foreground snackbar. Android via `WorkManager.getWorkInfosByTagFlow` + first-emission flush; iOS via in-process `MutableSharedFlow(replay=0)` bus the BGTask handler writes to. | `WorkManagerUploadProgressSource.kt`, `IosUploadTerminalEventBus.kt`, `IosUploadProgressSource.kt` |

## 1. Worker key slot

### Common interface

Extend `MasterKeyStore` with three suspend methods:

```kotlin
// commonMain/.../crypto/MasterKeyStore.kt
interface MasterKeyStore {
    // ... existing foreground methods (enroll, unwrap, clear) ...

    /** Silently writes [masterKey] to a Worker-accessible slot. Never prompts. */
    suspend fun enrollWorkerKey(masterKey: MasterKey)

    /** Silent read. Returns null if no slot or device direct-boot mode. */
    suspend fun unwrapWorkerKey(): MasterKey?

    /** Synchronous removal — MUST complete before resuming the logout caller. */
    suspend fun clearWorkerKey()
}
```

### Android actual

Keystore alias `<app>_worker_master_key` with `setUserAuthenticationRequired(false)` (no biometric prompt). Blob in `Context.filesDir/worker_master_key.bin`. Manifest already excludes app-private files from backup via `android:allowBackup="false"`.

### iOS actual

Keychain item:
- `kSecAttrAccessible = kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly` — critical, NOT `WhenUnlockedThisDeviceOnly`. Worker must read while screen locked (after first device unlock since boot).
- `kSecAttrSynchronizable = false` — never sync to iCloud.

### Wire to login + unlock paths

After every foreground key derivation, populate the slot:

```kotlin
// AuthRepositoryImpl.login()
masterKeyStore.enroll(masterKey, EnrolmentKind.DEVICE_CREDENTIAL)
runCatching { masterKeyStore.enrollWorkerKey(masterKey) }  // non-fatal

// MainViewModel cold-start (silent DEVICE_CREDENTIAL unwrap path)
val key = masterKeyStore.unwrap()
runCatching { masterKeyStore.enrollWorkerKey(key) }

// BiometricUnlockViewModel (after biometric unwrap success)
runCatching { masterKeyStore.enrollWorkerKey(key) }
```

### WorkerKeyProvider single injection point

```kotlin
class WorkerMasterKeyProvider(private val masterKeyStore: MasterKeyStore) {
    suspend fun get(): MasterKey? = masterKeyStore.unwrapWorkerKey()
}
```

Bind in `uploadModule` (commonMain). The Worker resolves it via `KoinComponent.by inject()` — never touches `MasterKeyVault`.

## 2. Persistent on-disk temp state

### Interface (commonMain)

```kotlin
interface TempCipherStore {
    suspend fun allocate(uploadId: String): String   // returns "file://<absolutePath>"
    suspend fun append(handle: String, bytes: ByteArray)
    suspend fun read(handle: String, offset: Long, length: Int): ByteArray
    suspend fun size(handle: String): Long
    suspend fun delete(handle: String)               // idempotent
}
```

### Android actual

`RandomAccessFile` under `Context.filesDir/upload_temp_cipher/<uploadId>.bin`. Coroutine hygiene:

```kotlin
override suspend fun read(handle: String, offset: Long, length: Int): ByteArray =
    withContext(dispatchers.io) {
        currentCoroutineContext().ensureActive()
        val file = handleToFile(handle)
        val out = ByteArray(length)
        RandomAccessFile(file, "r").use { raf ->
            require(offset >= 0 && offset + length <= raf.length()) { /* ... */ }
            raf.seek(offset)
            currentCoroutineContext().ensureActive()
            raf.readFully(out)
        }
        out
    }

override suspend fun delete(handle: String): Unit =
    withContext(dispatchers.io + NonCancellable) {
        val file = try {
            handleToFile(handle)
        } catch (e: CancellationException) {
            throw e
        } catch (_: IllegalArgumentException) {
            return@withContext   // malformed handle = nothing to delete
        }
        file.delete()
    }
```

Why `NonCancellable` on delete: cleanup is a finalization step (success → finalize, cancel → user action). If the outer scope is already cancelled, leaking the temp file on disk is worse than the brief NonCancellable extension.

### iOS actual

POSIX `fopen` / `fread` / `fwrite` / `fseek` (NOT `NSFileHandle` — fragile cinterop bindings). Under `NSDocumentDirectory/upload_temp_cipher/<uploadId>.bin`. Mark with `NSURLIsExcludedFromBackupKey` so it never sneaks into iCloud.

### NEVER use cacheDir / NSTemporaryDirectory

The OS can reclaim those mid-flight under storage pressure, which would invalidate the upload's persisted chunks. `filesDir` / `NSDocumentDirectory` are app-private and only removed by your `delete()` or app uninstall.

### Bind in platform DI

```kotlin
// PlatformModule.android.kt
single<TempCipherStore> { AndroidFileTempCipherStore(androidContext(), get()) }

// PlatformModule.ios.kt
single<TempCipherStore> { IosFileTempCipherStore(get()) }
```

Remove any commonMain `single<TempCipherStore> { InMemoryTempCipherStore() }` — that class belongs in `commonTest` as a test seam only.

## 3. The Worker

### Android `UploadWorker`

```kotlin
internal class UploadWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params), KoinComponent {

    private val workerMasterKeyProvider: WorkerMasterKeyProvider by inject()
    private val uploadRepository: UploadRepository by inject()

    override suspend fun doWork(): Result = coroutineScope {
        val uploadId = inputData.getString(KEY_UPLOAD_ID)?.takeIf { it.isNotBlank() }
            ?: return@coroutineScope Result.failure()

        val masterKey = workerMasterKeyProvider.get()
            ?: return@coroutineScope Result.failure()   // logged out or pre-first-unlock

        trySetForeground(progress = 0, total = 0)

        val progressJob = launch {
            uploadRepository.observeProgress(uploadId).collect { snapshot ->
                publishProgress(snapshot)
            }
        }

        try {
            when (val r = uploadRepository.resumeUpload(uploadId, masterKey)) {
                is DomainResult.Success -> Result.success()
                is DomainResult.Failure -> when (r.error) {
                    is UploadError.Network -> Result.retry()      // transient
                    else -> Result.failure()                       // permanent
                }
            }
        } catch (e: CancellationException) {
            throw e
        } finally {
            progressJob.cancel()
        }
    }

    private suspend fun trySetForeground(progress: Int, total: Int) {
        try {
            setForeground(createForegroundInfo(progress, total))
        } catch (e: CancellationException) {
            throw e
        } catch (_: SecurityException) {
            // POST_NOTIFICATIONS denied — degrade silently.
        } catch (_: IllegalStateException) {
            // API 34+ ForegroundServiceStartNotAllowedException / OEM block.
        } catch (_: IllegalArgumentException) {
            // API 34+ InvalidForegroundServiceTypeException (targetSdk 36+).
        }
    }

    companion object {
        internal const val KEY_UPLOAD_ID = "uploadId"
        internal const val TAG = "upload"
        internal const val CHANNEL_ID = "upload_progress"
    }
}
```

See `examples/foreground-observer-bridge.md` for the `createForegroundInfo` + manifest setup.

### iOS handler

```kotlin
@OptIn(ExperimentalForeignApi::class)
object UploadBGTaskHandler {
    fun handle(task: BGContinuedProcessingTask) {
        val koin = KoinPlatformTools.defaultContext().getOrNull() ?: run {
            task.setTaskCompletedWithSuccess(false); return
        }
        val workerKeyProvider = koin.get<WorkerMasterKeyProvider>()
        val repository = koin.get<UploadRepository>()
        val pendingDao = koin.get<PendingUploadDao>()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val completed = CompletableDeferred<Boolean>()

        task.expirationHandler = {
            scope.cancel("expired")
            completed.complete(false)
        }

        scope.launch {
            val key = workerKeyProvider.get()
                ?: run { completed.complete(false); return@launch }
            val pending = pendingDao.findAll()
            for ((idx, row) in pending.withIndex()) {
                if (!isActive) break
                task.updateTitle(title = row.displayName, subtitle = "Upload ${idx+1} of ${pending.size}")
                runCatching { repository.resumeUpload(row.uploadId, key) }
                    .onSuccess { result ->
                        when (result) {
                            is Result.Success -> IosUploadTerminalEventBus.emit(
                                UploadTerminalEvent.Completed(row.uploadId, row.displayName)
                            )
                            is Result.Failure -> IosUploadTerminalEventBus.emit(
                                UploadTerminalEvent.Failed(row.uploadId, row.displayName, error = null)
                            )
                        }
                    }
            }
            completed.complete(true)
        }

        completed.invokeOnCompletion {
            val success = runCatching { completed.getCompleted() }.getOrDefault(false)
            dispatch_async(dispatch_get_main_queue()) {
                task.setTaskCompletedWithSuccess(success)
                // Re-submit if rows remain — iOS doesn't auto-reschedule
            }
        }
    }
}
```

## 4. UploadRepository refactor

```kotlin
// Old (R5.1): upload() ran encryption + initiate + chunk PUT loop all foreground
// New (R5.2c): upload() runs encryption + initiate + enqueue, returns immediately
//              resumeUpload(uploadId, masterKey) runs chunk PUT loop (Worker-driven)

override suspend fun upload(source: SourceFile, parentId: String?, ...): Result<String, UploadError> =
    withContext(dispatchers.default) {
        val masterKey = masterKeyVault.get() ?: return@withContext Result.Failure(UploadError.VaultLocked)
        // ... encryption pass (still foreground), digest, /uploads/initiate ...
        pendingUploadDao.upsert(PendingUploadEntity(...))
        backgroundUploadScheduler.enqueueUpload(uploadId)
        Result.Success(uploadId)   // fire-and-forget; VM observes via terminal-event bus
    }

override suspend fun resumeUpload(uploadId: String, masterKey: MasterKey): Result<Item, UploadError> =
    withContext(dispatchers.default) {
        streamResume(uploadId, masterKey)   // chunk PUT loop — Worker-callable
    }

suspend fun cancelAllUploads() {
    runCatching { backgroundUploadScheduler.cancelAllUploads() }
}
```

## 5. Cancel-before-clear at every logout site

```kotlin
// AuthRepositoryImpl.logout()
runCatching { uploadRepository.cancelAllUploads() }   // FIRST
runCatching { masterKeyStore.clearWorkerKey() }       // THEN
runCatching { masterKeyStore.clear() }

// AuthRepositoryImpl.confirmPasswordChange() — same order
// TokenRefresher missing-refresh-token branch + typed-error branch — same order
// MainViewModel defensive clear paths — same order
```

ADR-011 §Consequences: "Logout MUST clear the slot synchronously … a real security leak otherwise". Reverse order means a Worker mid-chunk-read finds a missing key and fails with what looks like a real error; correct order means the Worker terminates cooperatively first.

## 6. ViewModel observation

```kotlin
class FileBrowserViewModel(
    private val uploadProgressObserver: UploadProgressObserver,
    // ...
) : ViewModel() {

    val state: StateFlow<FileBrowserState> = _state
        .onStart {
            observeUploadTerminalEvents()
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), FileBrowserState())

    private suspend fun observeUploadTerminalEvents() {
        uploadProgressObserver.observe().collect { event ->
            when (event) {
                is UploadTerminalEvent.Completed -> uploadEventChannel.send(
                    FileBrowserUploadEvent.UploadCompleted(event.displayName)
                )
                is UploadTerminalEvent.Failed -> uploadEventChannel.send(
                    FileBrowserUploadEvent.UploadFailed(event.displayName, event.error?.toUploadUiText())
                )
            }
        }
    }
}
```

See `examples/foreground-observer-bridge.md` for the source implementations.

## Testing

- **commonTest** — VM tests use a `FakeUploadRepository` + `FakeMasterKeyStore` (Foldio: `UploadWorkerTestFakes.kt` in `androidDeviceTest`). The `InMemoryTempCipherStore` (now in `commonTest`) is the test seam for repository tests.
- **androidDeviceTest** — instrumented `UploadWorkerInstrumentedTest` exercises the real WorkManager + the manifest FGS-type setup. Pre-grant POST_NOTIFICATIONS via `@get:Rule GrantPermissionRule.grant(...)`.
- **iosTest** — bus contract tests with Turbine. See Foldio's `IosUploadProgressObserverTest` (5 cases including the `late_subscriber_misses_pre_subscription_emissions` test that locks in the `replay = 0` design).

## Cross-references

- ADR-011 (key slot), ADR-013 (temp store), ADR-014 (iOS bus)
- `feedback_persistent_temp_store_for_workers`
- `feedback_first_emission_flush_workinfos_flow`
- `feedback_try_set_foreground_defensive_wrapper`
