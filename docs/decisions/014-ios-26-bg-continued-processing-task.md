# ADR-014: iOS 26 `BGContinuedProcessingTask` + in-process terminal-event bus

**Status:** Accepted (R5.2c PR #105 — landed via post-review hotfixes `acb3d16` + `2bd9688`)
**Date:** 2026-05-21
**Context PR:** #105 (R5.2c — UploadWorker + BGTaskScheduler)
**Companion ADRs:** [ADR-011](./011-worker-accessible-master-key.md) (Worker-accessible master key), [ADR-013](./013-persistent-temp-cipher-store.md) (Persistent temp cipher store)

---

## Context

R5.2c shipped the iOS upload background runtime as `BGProcessingTaskRequest` + a `[FUTURE-PHASE] STUB` `IosUploadProgressSource` that returned `emptyFlow()`. Two real gaps surfaced in PR #105 review (juandgaines, comment 3281326529):

1. **iOS users had no visibility into background uploads.** Android shows the Worker's foreground notification with progress; iOS BGTask runs silently — the user picks a file, the app goes to background, the upload happens (or doesn't), and the user has no way to tell.
2. **Foreground terminal-state snackbars don't fire on iOS.** Android wires `WorkManagerUploadProgressSource` → `getWorkInfosByTagFlow("upload")` → `FileBrowserViewModel.observeUploadTerminalEvents`. iOS had no equivalent — the BGTask handler ran terminal-state side effects (delete `PendingUploadEntity` on success, leave on failure) but never signaled the foreground VM. Users who returned to the app after a background upload saw the file via SSE refresh but no "Uploaded" snackbar.

The R5.2c code-review reply deferred both with: *"BGContinuedProcessingTask would be ideal but it's iOS 26+ only — way beyond our minSdk reality."* User then approved the minSdk bump to unblock both fixes in one PR.

## Decision

Bump iOS minimum deployment target from 18.2 → 26.0 (iOS 19–25 don't exist; Apple skipped to 26 in 2025 to align numbering across macOS/iPadOS/watchOS/visionOS, so this drops nobody currently on iOS 18.x — it requires Fall-2025+ iPhones). Use the bump to fix both gaps:

- **(A) `BGContinuedProcessingTaskRequest`** replaces `BGProcessingTaskRequest` for the upload background runtime. Surfaces upload progress in Control Center / the Live Activity rail via title + subtitle the Kotlin handler sets per-row.
- **(B) `IosUploadTerminalEventBus`** is an in-process `MutableSharedFlow<UploadTerminalEvent>` singleton in `iosMain`. The BGTask handler writes after each `resumeUpload` settles; `IosUploadProgressSource` reads. Same `Flow<UploadTerminalEvent>` shape Android's WorkManager observer emits, so `FileBrowserViewModel` is platform-uniform.

## (A) `BGContinuedProcessingTask` over `BGProcessingTask`

### Trade-off matrix

| Property | `BGProcessingTaskRequest` (iOS 13+) | `BGContinuedProcessingTaskRequest` (iOS 26+) |
|---|---|---|
| Execution budget | ~30s opaque, system-decided | More generous, justified by user visibility |
| User visibility | None — silent background work | Control Center pill + Live Activity rail |
| User control | None | User can see + (eventually) cancel from system UI |
| Title / subtitle | N/A | `request.title` / `request.subtitle` at submit; `task.updateTitle(_:subtitle:)` per-row at runtime |
| Custom Live Activity bundle needed | N/A | No — OS renders the pill |

The iOS UX gain here mirrors the Android foreground notification's purpose: tell the user "we're working on it" so they don't think the app forgot. On iOS we now get that for free from the OS, no custom `ActivityKit` bundle required.

### Implementation

- **`IosBackgroundUploadScheduler.submitRequest()`** submits a `BGContinuedProcessingTaskRequest(identifier:, title:, subtitle:)` with generic copy ("Uploading" / "Foldio is uploading your files"). Per-file titles are set at runtime by the handler.
- **`UploadBGTaskHandler.handle(task:)`** signature changed from `BGProcessingTask` → `BGContinuedProcessingTask`. Before each `resumeUpload`, the handler calls `task.updateTitle(title = row.displayName, subtitle = "Upload N of M")` so the Control Center pill names the current file.
- **`iosApp/iosApp/iOSApp.swift`** registration casts to `BGContinuedProcessingTask` (was `BGProcessingTask`).
- **`Info.plist`** `BGTaskSchedulerPermittedIdentifiers` entry is unchanged — same identifier string `com.plcoding.foldio.upload`.
- **Single shared identifier** preserved from R5.2c (iOS caps registered identifiers; per-uploadId isn't viable). The `PendingUploadEntity` row is still the canonical queue; the BGTask is just a "wake me when there's work" signal.

### Self-rescheduling

`BGContinuedProcessingTaskRequest` still doesn't auto-reschedule — iOS executes one launch and stops. The handler's `completed.invokeOnCompletion { ... }` block (unchanged from R5.2c) re-submits a fresh request when `pendingUploadDao.findAll()` returns a non-empty list at completion, so multi-row drains that span more than one OS launch keep going.

## (B) `IosUploadTerminalEventBus` design

### Why an in-process bus, not NSNotificationCenter or DataStore

Three candidates considered:

| Option | Why rejected |
|---|---|
| **`NSNotificationCenter`** | String-typed payloads; loses the `UploadTerminalEvent` sealed-class shape that Android emits. Adds a cinterop indirection for zero functional benefit — both writer and reader live in the same KMP `iosMain` source set. |
| **DataStore-backed terminal-event log** | Persistent across process death, which we don't want — sticky historical terminals are exactly the bug Android's `WorkManagerUploadProgressSource` first-emission-flush fix (commit `2ef4fbe`) had to undo. Adds a Room/DataStore schema decision for no UX win. |
| **In-process `MutableSharedFlow<UploadTerminalEvent>` singleton** ✅ | Strongly typed via the existing `UploadTerminalEvent` sealed class. Zero serialization overhead. Same `Flow<...>` shape Android's observer already produces, so `FileBrowserViewModel.observeUploadTerminalEvents` is platform-uniform. The handler and the observer both live in `iosMain` and resolve to the same Kotlin/Native singleton — no IPC. |

### Shape

```kotlin
internal object IosUploadTerminalEventBus {
    private val _events = MutableSharedFlow<UploadTerminalEvent>(
        replay = 0,
        extraBufferCapacity = 16,
    )
    val events: Flow<UploadTerminalEvent> = _events.asSharedFlow()
    fun emit(event: UploadTerminalEvent) { _events.tryEmit(event) }
}
```

### Why `replay = 0`

This is the crux of the bus's UX contract and matches Android's first-emission-flush fix from commit `2ef4fbe`.

If the BGTask completes while the foreground app is **not subscribed** (the user truly killed the app, the scene backgrounded without an active VM), the terminal event is **dropped**. The user does NOT see a snackbar on next launch.

That sounds wrong at first read. The reasoning:

- Terminal upload snackbars are **informational, not actionable** — they tell the user "the upload you started succeeded / failed". They don't unlock any user action.
- The file is **already in the user's list** by the time they return to the app (server SSE updates the Room cache; `FileBrowserViewModel`'s paged flow re-renders).
- The alternative (`replay = 1` or persistent backlog) creates "snackbar storms on cold start" — Android had this bug pre-`2ef4fbe`. Every WorkManager-retained historical terminal re-fired as a fresh `UploadFailed` event on each app launch, multiplying as terminals accumulated in WorkManager's 24-hour retention.

Missing one informational snackbar beats firing several stale ones. The contract is now locked in by `IosUploadProgressObserverTest.late_subscriber_misses_pre_subscription_emissions` so a future "bump replay to 1" change trips a unit test.

### `extraBufferCapacity = 16`

Covers a handler invocation draining a batch of pending uploads while the observer is briefly resubscribing across a configuration change. 16 is generous — typical batch sizes are 1–5 uploads.

### `tryEmit` vs `emit`

The handler uses `tryEmit(event)` (non-suspending) so terminal emission can't suspend the BGTask's drain loop. Buffer overflow returns `false` and drops the event — only possible under pathological observer back-pressure, which doesn't happen for one-event-per-upload cardinality. Documented in the bus's KDoc.

## How the bridge composes with `UploadProgressObserver` (commonMain)

`FileBrowserViewModel` resolves a single `UploadProgressObserver` from Koin. The wrapper class is in `commonMain` and takes a platform `UploadProgressSource`:

```kotlin
class UploadProgressObserver(private val source: UploadProgressSource) {
    fun observe(): Flow<UploadTerminalEvent> = source.observe()
}
```

`PlatformModule.android.kt` binds `WorkManagerUploadProgressSource`; `PlatformModule.ios.kt` binds `IosUploadProgressSource`. Both produce `Flow<UploadTerminalEvent>` — the VM doesn't branch on platform.

iOS path:
```
UploadBGTaskHandler.handle(task: BGContinuedProcessingTask)
  → uploadRepository.resumeUpload(row.uploadId, masterKey) — settles
  → IosUploadTerminalEventBus.emit(UploadTerminalEvent.{Completed,Failed})
  → (foreground app subscribed)
  → IosUploadProgressSource.observe() collects from the bus
  → UploadProgressObserver.observe() passes it through
  → FileBrowserViewModel.observeUploadTerminalEvents() in onStart() dispatches the snackbar
```

## Consequences

- **Pro:** iOS users now see uploads happening (Control Center pill) — same UX guarantee Android gets from the foreground notification.
- **Pro:** Terminal snackbars fire on iOS for users who stay foregrounded during the upload — same UX guarantee Android already provided.
- **Pro:** Platform-uniform observation surface — `FileBrowserViewModel` has zero platform branching for terminal events.
- **Pro:** No custom Live Activity bundle required for iOS upload visibility — the OS renders the pill from `task.title` + `task.subtitle`.
- **Con:** Drops iOS 18 support. Acceptable per the user-approved scope (iOS 19–25 don't exist; impact is "requires Fall-2025+ iPhones").
- **Con:** Terminal events dropped if foreground app isn't subscribed. Intentional per the `replay = 0` reasoning above; documented in `late_subscriber_misses_pre_subscription_emissions` test.
- **Con:** iOS test runtime can't execute today due to the pre-existing `ld: framework 'Clibsodium' not found` env issue (per `feedback_ios_build_hygiene` memory). The 5 new `IosUploadProgressObserverTest` cases compile cleanly via `:composeApp:compileTestKotlinIosSimulatorArm64` and will run when the link env is fixed.

## Alternatives considered

| Option | Why rejected |
|---|---|
| Stay on `BGProcessingTask`; defer iOS UX to W5b/W8 progress sheet | Keeps the "iOS users have no visibility" gap open through W8. User explicitly chose to bump minSdk to fix this now. |
| Custom `ActivityKit` Live Activity for upload progress | Significant SwiftUI surface + iOS-specific design + Info.plist Activity attributes. `BGContinuedProcessingTask`'s built-in title/subtitle UI gets us the same outcome for free. |
| `NSNotificationCenter` for the terminal-event bridge | Loses sealed-class shape, adds cinterop indirection, zero functional benefit (same-process). |
| Persistent DataStore-backed event log | Sticky historical events on cold-start = ghost-snackbar storm bug (the exact problem Android had to undo in `2ef4fbe`). |
| Bump replay to 1 on the bus to cover the "user backgrounds during upload" case | Reintroduces the cold-start ghost-snackbar bug. Net UX worse than dropping one informational snackbar. |
| Use `BGContinuedProcessingTaskRequest.Strategy.queue` | iOS docs unclear on what this changes vs the default; default behavior matches our "drain one batch per launch" pattern. Worth revisiting if BGTasks start being dropped mid-batch. |

## Testing

`composeApp/src/iosTest/kotlin/.../IosUploadProgressObserverTest.kt` — 5 cases using Turbine:

1. `observer_surfaces_completed_emitted_to_bus` — bus emit → observer fires `Completed` with same `uploadId` + `displayName`.
2. `observer_surfaces_failed_with_error_passthrough` — `Failed` with populated `UploadError` passes through unchanged.
3. `observer_surfaces_failed_with_null_error` — `Failed` with `error = null` (current Worker emission shape per DEV-R5-2c-003) is also surfaced.
4. `multiple_emissions_preserve_order` — sequential emits arrive in order (validates per-row BGTask drain produces in-order snackbars).
5. `late_subscriber_misses_pre_subscription_emissions` — locks in the `replay = 0` contract.

All tests wrap the source in the commonMain `UploadProgressObserver` wrapper so future shape drift between platform source and wrapper trips the unit test.

## References

- `composeApp/src/iosMain/kotlin/.../upload/data/BackgroundUploadScheduler.ios.kt` — `BGContinuedProcessingTaskRequest` submission
- `composeApp/src/iosMain/kotlin/.../upload/data/UploadBGTaskHandler.kt` — handler signature change + `task.updateTitle` + bus emission
- `composeApp/src/iosMain/kotlin/.../upload/data/IosUploadTerminalEventBus.kt` — the bus
- `composeApp/src/iosMain/kotlin/.../upload/data/UploadProgressObserver.ios.kt` — reads the bus
- `composeApp/src/iosTest/kotlin/.../upload/data/IosUploadProgressObserverTest.kt` — coverage
- `iosApp/iosApp/iOSApp.swift` — registration cast
- `composeApp/build.gradle.kts`, `iosApp/Podfile`, `iosApp/iosApp.xcodeproj/project.pbxproj` — minSdk 18.2 → 26.0
- [ADR-011](./011-worker-accessible-master-key.md) — Worker-accessible master key
- [ADR-013](./013-persistent-temp-cipher-store.md) — Persistent temp cipher store
- PR #105 comment 3281326529 — the "what's the alternative on iOS?" question that prompted this
- Android sibling implementation: `composeApp/src/androidMain/kotlin/.../upload/data/UploadProgressObserver.android.kt` (`WorkManagerUploadProgressSource`) and its first-emission-flush fix in R5.2c commit `2ef4fbe`
