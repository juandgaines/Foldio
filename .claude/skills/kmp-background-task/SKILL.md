---
name: kmp-background-task
description: Schedule background tasks using WorkManager (Android), BGTaskScheduler / BGContinuedProcessingTask (iOS 26+), and coroutines (Desktop). Use when implementing uploads, sync, downloads, or any long-running work that must survive app backgrounding or process death. Routes between two flavors — Flavor A "no key" (sync, telemetry, refresh) and Flavor B "requires a key" (encrypted uploads, decrypt-on-download).
---

# KMP Background Tasks

Patterns for long-running tasks that survive app backgrounding using platform-native APIs via `expect`/`actual`.

## Pick your flavor first

The very first question you need to answer before writing any code: **does the work touch an encryption key, master key, or secret material?**

| | Flavor A — No key (sync, telemetry, lightweight refresh) | Flavor B — Requires a key (encrypted uploads, decrypt-on-download) |
|---|---|---|
| Examples | SSE reconnect, periodic sync, server-config fetch, recents refresh, analytics flush | Encrypted file upload, decrypt-and-cache download, secret-payload sync |
| Worker reads from | `inputData` + Room rows | `WorkerKeyProvider` (silent secure-storage slot) + persistent on-disk temp state + Room rows |
| Persistence requirements | Just the Room queue row | Room queue row + file-backed temp state under `filesDir` / `NSDocumentDirectory` (NEVER `cacheDir` / `NSTemporaryDirectory`) |
| Foreground observer bridge | Optional (most sync work is silent) | Required — terminal-event Flow back to the ViewModel for the snackbar |
| Logout discipline | Cancel pending work | Cancel pending work BEFORE clearing the key slot (ordering matters per ADR-011) |
| Skim further | This SKILL.md is enough; see `examples/android-workmanager.md` + `examples/ios-bgtask.md` | Read `examples/worker-with-key.md` end-to-end; cross-reference ADRs 011, 013, 014 |

If you're not sure which flavor applies, ask: "Would running this work after the user logs out leak any user data?" If yes → Flavor B.

## Platform APIs

| Platform | API | Max Duration | Notes |
|----------|-----|-------------|-------|
| **Android** | WorkManager | ~10 min per attempt | Survives process death, respects constraints. Use `CoroutineWorker` for suspend support. |
| **iOS (≤25)** | `BGProcessingTaskRequest` + URLSession background | ~30 sec (BGAppRefreshTask) / unlimited (URLSession) | Silent background work; no user-visible progress. |
| **iOS (26+)** | `BGContinuedProcessingTaskRequest` (default for new work) | More generous than BGProcessing, justified by user-visible progress | Renders in Control Center / Live Activity rail via `task.updateTitle(_:subtitle:)`. Foldio's iOS minSdk is 26. |
| **Desktop** | Coroutine in process scope | Unlimited | No system scheduler needed |

---

## Flavor A — Worker with no key

Simplest pattern. Reads everything it needs from `inputData` and Room.

### Shared contract

```kotlin
// commonMain
interface BackgroundTaskScheduler {
    suspend fun enqueueTask(taskId: String)
    suspend fun cancelTask(taskId: String)
    suspend fun cancelAllTasks()
}

sealed interface BackgroundTaskStatus {
    object Pending : BackgroundTaskStatus
    data class Running(val progress: Float) : BackgroundTaskStatus
    object Succeeded : BackgroundTaskStatus
    data class Failed(val reason: String) : BackgroundTaskStatus
    object Cancelled : BackgroundTaskStatus
}
```

### Key design rules

- ✓ Use `interface` + plain class on commonMain (not `expect class`) so tests can fake without dragging platform actuals into commonTest.
- ✓ Persist task state in Room — the row is canonical; the platform scheduler is just a "wake me when there's work" signal.
- ✓ WorkManager constraints (`NetworkType.CONNECTED`, `setRequiresStorageNotLow(true)`).
- ✓ Register iOS BGTask identifiers in `Info.plist` `BGTaskSchedulerPermittedIdentifiers` at build time.
- ✓ Emit progress via `Flow<BackgroundTaskStatus>` observed from ViewModel.
- ✓ Single shared iOS identifier even if you have many concurrent tasks — `BGTaskScheduler` caps registered identifiers; the Room queue is per-task, the BGTask is just the wake signal.
- ✗ No Android `Service` directly — WorkManager handles lifecycle.
- ✗ No assumption iOS background time > 30s for compute tasks on pre-26.
- ✗ No manual wake locks — WorkManager / BGTaskScheduler manage.

### Quick start

| Task | File |
|---|---|
| Android WorkManager implementation | `examples/android-workmanager.md` |
| iOS BGContinuedProcessingTask implementation (iOS 26+ default) | `examples/ios-bgtask.md` |
| Desktop coroutine implementation | `examples/desktop-coroutine.md` |
| Shared contract scaffolding | `examples/shared-contract.md` |
| SSE progress observation overlay | `examples/sse-progress-observation.md` |

---

## Flavor B — Worker with encryption / secret material

The R5.2 pattern. Requires three coordinated pieces beyond Flavor A — see `examples/worker-with-key.md` for the end-to-end walkthrough.

### The three load-bearing pieces

1. **Worker-accessible key slot (ADR-011).** The foreground biometric / device-credential unlock writes the unwrapped key to a hardware-sealed slot the Worker can read silently. Android: Keystore alias with `setUserAuthenticationRequired(false)`; iOS: Keychain item with `kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly`. The Worker reads via a single `WorkerKeyProvider` injection point so the code path never touches the foreground-only in-memory vault.

2. **Persistent on-disk state (ADR-013).** Anything the Worker reads on re-invoke MUST survive process death. In-memory state vanishes when the OS kills the app — observed in R5.2c device testing as `unknown handle: mem://...` on the first Worker re-invoke. File-backed only, under `filesDir` (Android) / `NSDocumentDirectory` (iOS). NEVER `cacheDir` / `NSTemporaryDirectory` — OS can reclaim those mid-flight. Handle format `file://<absolutePath>` keeps common code platform-agnostic.

3. **Foreground observer bridge (ADR-014).** Terminal `WorkerCompleted` / `WorkerFailed` events need to flow back to the foreground ViewModel for the snackbar. Android: `WorkManager.getWorkInfosByTagFlow(tag)` + first-emission flush (see `feedback_first_emission_flush_workinfos_flow`). iOS: in-process `MutableSharedFlow(replay = 0)` singleton bus the BGTask handler writes to and the foreground observer reads from.

### Lifecycle (login → upload → logout)

```
Login / cold-start unlock
  → masterKeyVault.set(key)                  (foreground in-memory)
  → masterKeyStore.enrollWorkerKey(key)      (silent secure-storage slot)

User action triggers background work
  → repository.enqueue(...) persists Room row → backgroundScheduler.enqueue()
  → Worker re-invokes after possible process death:
      key = workerKeyProvider.unwrapWorkerKey()  ← no biometric prompt
      state = tempStore.read(handle, offset, length)  ← file-backed
      ... do work ...
      terminalEventBus.emit(Completed/Failed)  ← snackbar bridge

Logout / token-reuse / password-change
  → repository.cancelAllUploads()         ← CANCEL FIRST
  → masterKeyStore.clearWorkerKey()       ← THEN clear key
  → masterKeyVault.clear()
```

### Cancel-before-clear ordering (ADR-011 §Consequences)

At EVERY session-loss site (logout, `confirmPasswordChange`, token-reuse-detected clear in TokenRefresher), `cancelAllUploads()` MUST run BEFORE `clearWorkerKey()`. Reverse order means an in-flight Worker on its next chunk read finds a missing key and fails noisily; correct order means Workers terminate cooperatively before the key disappears.

Foldio reference impl: `AuthRepositoryImpl.logout()`, `AuthRepositoryImpl.confirmPasswordChange()`, `TokenRefresher.tryRefresh()` (both branches), `MainViewModel` (defensive paths).

### Foreground notification + permission discipline (Android, key-required Workers especially)

- **`FOREGROUND_SERVICE_DATA_SYNC` permission** in `AndroidManifest.xml` required for Android 14+ when using `FOREGROUND_SERVICE_TYPE_DATA_SYNC`.
- **`SystemForegroundService` manifest override** to declare `android:foregroundServiceType="dataSync"` with `tools:replace="android:foregroundServiceType"`. Without this Android 14+ rejects `setForeground` with `InvalidForegroundServiceTypeException`.
- **`POST_NOTIFICATIONS` runtime prompt** at the user-action boundary (FAB tap), not at first Home entry. The system rationale-screen flow only fires once and many users skip it.
- **`trySetForeground` defensive wrapper** catching `SecurityException` (denied permission) + `IllegalStateException` (FGS-start-not-allowed) + `IllegalArgumentException` (type mismatch on targetSdk 36+) + explicit `CancellationException` rethrow. The third catch is non-obvious — see `feedback_try_set_foreground_defensive_wrapper`. Uncaught any of these crashes the host process via `system_server` IPC.
- **Instrumented test manifest override** in `<module>/src/androidDeviceTest/AndroidManifest.xml` — test APK builds in isolation; the production `androidApp` manifest doesn't reach it.

See `examples/foreground-observer-bridge.md` for the full notification + observer + permission triad.

### Quick start (Flavor B)

| Task | File |
|---|---|
| End-to-end Flavor B walkthrough (Worker + key slot + temp store + observer bridge) | `examples/worker-with-key.md` |
| Foreground notification + POST_NOTIFICATIONS + observer bridge | `examples/foreground-observer-bridge.md` |
| Android WorkManager Worker shape (also serves Flavor A) | `examples/android-workmanager.md` |
| iOS BGContinuedProcessingTask handler + Control Center pill | `examples/ios-bgtask.md` |

---

## Common: directory structure (typical)

```
core/
  data/
    background/
      BackgroundTaskScheduler.kt          # commonMain interface
      BackgroundTaskStatus.kt             # shared sealed interface
      WorkerKeyProvider.kt                # Flavor B only — wraps secure-storage slot
      AndroidFileTempStore.kt             # Flavor B — Android impl of persistent temp state
      IosFileTempStore.kt                 # Flavor B — iOS impl (POSIX-backed)
      IosTerminalEventBus.kt              # Flavor B — iOS bridge to foreground observer
    androidMain/.../background/
      AndroidBackgroundTaskScheduler.kt
      UploadWorker.kt                     # CoroutineWorker, KoinComponent
      WorkManagerTerminalEventSource.kt   # Flavor B — getWorkInfosByTagFlow + first-emission flush
    iosMain/.../background/
      IosBackgroundTaskScheduler.kt       # submits BGContinuedProcessingTaskRequest
      UploadBGTaskHandler.kt              # Swift-callable bridge; emits to terminal bus
      IosTerminalEventSource.kt           # reads from IosTerminalEventBus
    desktopMain/.../background/
      DesktopBackgroundTaskScheduler.kt
  database/
    BackgroundTaskDao.kt
```

## Koin registration

```kotlin
// Android
actual val platformBackgroundModule = module {
    single<BackgroundTaskScheduler> {
        AndroidBackgroundTaskScheduler(androidContext(), get())
    }
    // Flavor B additions
    single<TempStore> { AndroidFileTempStore(androidContext(), get()) }
    single<TerminalEventSource> {
        WorkManagerTerminalEventSource(androidContext(), get())
    }
}

// iOS
actual val platformBackgroundModule = module {
    single<BackgroundTaskScheduler> {
        IosBackgroundTaskScheduler(get(), get())
    }
    // Flavor B additions
    single<TempStore> { IosFileTempStore(get()) }
    single<TerminalEventSource> { IosTerminalEventSource() }
}

// commonMain (both flavors)
single { TerminalEventObserver(source = get()) }
single { WorkerKeyProvider(masterKeyStore = get()) }   // Flavor B only
```

## Integration: Upload + SSE Progress

Flavor B background tasks commonly wrap chunked uploads. After the client uploads file chunks, the server processes the file and reports progress via SSE:

1. **Background Task** schedules and manages the upload lifecycle (see `kmp-chunked-upload`)
2. **Server** receives chunks, processes the file (transcoding, indexing, etc.)
3. **SSE** reports server-side processing progress back to the client (see `kmp-sse-client`)
4. **ViewModel** merges local upload progress (from `TerminalEventObserver`) + server processing progress (from SSE) into unified UI state

## Cross-references

- **ADR-011** — Worker-accessible master key (Flavor B's key slot)
- **ADR-013** — Persistent temp cipher store (Flavor B's file-backed state)
- **ADR-014** — iOS 26 BGContinuedProcessingTask + terminal-event bus (Flavor B's iOS observer bridge)
- **feedback_persistent_temp_store_for_workers** — never `mutableMap` / `MutableStateFlow` for Worker state
- **feedback_first_emission_flush_workinfos_flow** — Android WorkInfo flow dedup pattern
- **feedback_saf_photo_picker_persistable_grants** — Android 13+ Photo Picker URI grant quirks (relevant if your Flavor B work reads from picked URIs)
- **feedback_try_set_foreground_defensive_wrapper** — the three-catch helper

## Related Skills

- **kmp-chunked-upload** — Upload logic that runs inside background workers (Flavor B's typical caller)
- **kmp-encryption** — `MasterKeyStore` + key-slot APIs Flavor B's Worker reads via `WorkerKeyProvider`
- **kmp-biometric-unlock** — Foreground enrollment that populates the Worker key slot
- **kmp-dispatcher-provider** — Controlling coroutine execution context in background tasks
- **kmp-platform-specific** — `expect`/`actual` pattern details for platform-specific schedulers
- **kmp-sse-client** — Observe server-side processing progress reported via SSE after upload completes
- **kmp-error-handling** — Custom `Result<D, E>` type used throughout
