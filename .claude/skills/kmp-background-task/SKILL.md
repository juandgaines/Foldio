---
name: kmp-background-task
description: Schedule background tasks using WorkManager (Android), BGTaskScheduler (iOS), and coroutines (Desktop). Use when implementing uploads, sync, downloads, or long-running work that survives app backgrounding.
---

# KMP Background Tasks

Patterns for long-running tasks (uploads, sync, downloads) that survive app backgrounding using platform-native APIs via `expect`/`actual`.

## Platform APIs

| Platform | API | Max Duration | Notes |
|----------|-----|-------------|-------|
| **Android** | WorkManager | ~10 min per attempt | Survives process death, respects constraints |
| **iOS** | BGTaskScheduler + URLSession background | ~30 sec (BGAppRefreshTask) / unlimited (URLSession) | Must register in Info.plist |
| **Desktop** | Coroutine in process scope | Unlimited | No system scheduler needed |

## Architecture

```
commonMain/
  BackgroundTaskScheduler.kt   ← expect interface
  BackgroundTaskStatus.kt      ← shared sealed interface
androidMain/
  AndroidBackgroundTaskScheduler.kt  ← WorkManager actual
iosMain/
  IosBackgroundTaskScheduler.kt      ← BGTaskScheduler actual
desktopMain/
  DesktopBackgroundTaskScheduler.kt  ← coroutine actual
```

## Shared Contract

```kotlin
expect class BackgroundTaskScheduler {
    fun scheduleUpload(taskId: String, filePath: String, uploadUrl: String)
    fun scheduleSync(taskId: String)
    fun cancelTask(taskId: String)
    fun observeTaskStatus(taskId: String): Flow<BackgroundTaskStatus>
}

sealed interface BackgroundTaskStatus {
    object Pending : BackgroundTaskStatus
    data class Running(val progress: Float) : BackgroundTaskStatus
    object Succeeded : BackgroundTaskStatus
    data class Failed(val reason: String) : BackgroundTaskStatus
    object Cancelled : BackgroundTaskStatus
}
```

## Key Design Rules

- ✓ Use `expect`/`actual` to wrap platform schedulers behind a common interface
- ✓ Persist task state in Room so UI can resume observation after process death
- ✓ Use WorkManager constraints (network type, battery) on Android
- ✓ Register BGTask identifiers in iOS Info.plist at build time
- ✓ Use iOS background URLSession for large uploads (survives app termination)
- ✓ Emit progress via `Flow<BackgroundTaskStatus>` observed from ViewModel
- ✓ Support cancellation from both UI and system (quota exceeded)
- ✗ Do not use Android `Service` directly — WorkManager handles lifecycle
- ✗ Do not assume iOS background time > 30s for compute tasks
- ✗ Do not hold wake locks manually — let WorkManager/BGTaskScheduler manage
- ✗ Do not run CPU-intensive work in iOS BGAppRefreshTask (use BGProcessingTask)

## Android WorkManager Specifics

- `CoroutineWorker` for suspend function support
- `setForeground(ForegroundInfo(...))` for long uploads with notification
- Chain workers: initiate → chunk upload (repeated) → complete
- Use `WorkManager.getWorkInfoByIdLiveData()` or `.getWorkInfoByIdFlow()` for observation
- `ExistingWorkPolicy.KEEP` to prevent duplicate uploads of same file

## iOS Specifics

- **URLSession background transfers**: system-managed, survives app kill
  - Delegate receives callbacks on app relaunch
  - Best for upload/download of files
- **BGProcessingTask**: longer runtime (~minutes), requires device charging + Wi-Fi
  - Good for sync operations
- **BGAppRefreshTask**: ~30 sec, for lightweight checks
  - Good for checking if sync is needed, not for actual sync

## Koin Registration

```kotlin
// Android
actual val platformBackgroundModule = module {
    singleOf(::AndroidBackgroundTaskScheduler) bind BackgroundTaskScheduler::class
}

// iOS
actual val platformBackgroundModule = module {
    singleOf(::IosBackgroundTaskScheduler) bind BackgroundTaskScheduler::class
}
```

## Directory Structure

```
core/
  data/
    background/
      BackgroundTaskScheduler.kt     # expect
      BackgroundTaskStatus.kt        # shared
    androidMain/.../background/
      AndroidBackgroundTaskScheduler.kt
      UploadWorker.kt
    iosMain/.../background/
      IosBackgroundTaskScheduler.kt
      BackgroundURLSessionDelegate.kt
    desktopMain/.../background/
      DesktopBackgroundTaskScheduler.kt
  database/
    BackgroundTaskDao.kt
```

## Quick Start

| Task | File |
|---|---|
| Shared contract, models, DAO, ViewModel, Koin | `examples/shared-contract.md` |
| Android WorkManager implementation | `examples/android-workmanager.md` |
| iOS BGTaskScheduler implementation | `examples/ios-bgtask.md` |
| Desktop coroutine implementation | `examples/desktop-coroutine.md` |

## Related Skills

- **kmp-chunked-upload** — Upload logic that runs inside background workers
- **kmp-dispatcher-provider** — Controlling coroutine execution context in background tasks
- **kmp-platform-specific** — `expect`/`actual` pattern details for platform-specific schedulers
- **kmp-error-handling** — Custom `Result<D, E>` type used throughout
