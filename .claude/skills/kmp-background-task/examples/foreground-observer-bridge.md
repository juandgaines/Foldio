# Foreground notification + observer bridge

Three concerns that compose together for Flavor B Workers:

1. **Foreground notification posting** (Android `setForeground` + iOS `BGContinuedProcessingTask.updateTitle`) — visible work
2. **Permission discipline** — POST_NOTIFICATIONS on Android 13+, manifest gymnastics for FGS types on Android 14+
3. **Terminal-event observer bridge** — Worker → foreground VM snackbar pipeline

## 1. Android: foreground notification + FGS manifest gymnastics

### `setForeground` defensive wrapper

`Worker.setForeground` can throw three different exception classes depending on API level. Uncaught, the `IllegalArgumentException` variant crashes the host process via system_server IPC. Always wrap:

```kotlin
private suspend fun trySetForeground(progress: Int, total: Int) {
    try {
        setForeground(createForegroundInfo(progress, total))
    } catch (e: CancellationException) {
        throw e
    } catch (_: SecurityException) {
        // POST_NOTIFICATIONS denied on API 33+ — continue silently.
        // Plan §"Manual sad paths": denied notification = silent upload.
    } catch (_: IllegalStateException) {
        // API 34+ ForegroundServiceStartNotAllowedException (subclass of
        // IllegalStateException). OEM ROMs may also throw plain
        // IllegalStateException for background-from-background blocks.
    } catch (_: IllegalArgumentException) {
        // API 34+ InvalidForegroundServiceTypeException (subclass of
        // IllegalArgumentException) when targetSdk 36+ + FGS type doesn't
        // match the manifest. UNCAUGHT THIS CRASHES THE HOST PROCESS via
        // system_server IPC — far worse than the upload silently failing.
    }
}
```

Apply this wrapper to BOTH the initial `setForeground` and any `publishProgress` re-call.

### `createForegroundInfo`

```kotlin
private fun createForegroundInfo(progress: Int, total: Int): ForegroundInfo {
    ensureChannel()

    val tapIntent = applicationContext.packageManager
        .getLaunchIntentForPackage(applicationContext.packageName)
        ?.apply { addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP) }
    val contentIntent = tapIntent?.let {
        PendingIntent.getActivity(
            applicationContext, 0, it,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }

    val builder = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
        .setSmallIcon(android.R.drawable.stat_sys_upload)
        .setContentTitle("Uploading…")
        .setContentText(if (total > 0) "Chunk $progress of $total" else "Preparing…")
        .setPriority(NotificationCompat.PRIORITY_LOW)
        .setOngoing(true)
        .setOnlyAlertOnce(true)
        .apply {
            contentIntent?.let { setContentIntent(it) }
            if (total > 0) setProgress(total, progress, false)
            else setProgress(0, 0, true)
        }

    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        ForegroundInfo(
            NOTIFICATION_ID,
            builder.build(),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
        )
    } else {
        ForegroundInfo(NOTIFICATION_ID, builder.build())
    }
}

private fun ensureChannel() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
    val nm = ContextCompat.getSystemService(applicationContext, NotificationManager::class.java)
        ?: return
    if (nm.getNotificationChannel(CHANNEL_ID) != null) return
    nm.createNotificationChannel(
        NotificationChannel(CHANNEL_ID, "Uploads", NotificationManager.IMPORTANCE_LOW)
            .apply {
                description = "Progress for background file uploads"
                setShowBadge(false)
            },
    )
}
```

### `AndroidManifest.xml` — Android 14+ FGS manifest gymnastics

Three manifest entries required when using `FOREGROUND_SERVICE_TYPE_DATA_SYNC`:

```xml
<!-- Required since API 28 -->
<uses-permission android:name="android.permission.FOREGROUND_SERVICE" />

<!-- Required for FGS type DATA_SYNC on API 34+ -->
<uses-permission android:name="android.permission.FOREGROUND_SERVICE_DATA_SYNC" />

<!-- Required for the notification on API 33+ -->
<uses-permission android:name="android.permission.POST_NOTIFICATIONS" />

<application>
    <!-- WorkManager ships SystemForegroundService in its library manifest
         WITHOUT a foregroundServiceType. Android 14+ rejects setForeground
         with InvalidForegroundServiceTypeException if the service entry
         doesn't declare the type matching what ForegroundInfo carries.
         tools:replace overrides the library manifest's attribute (NOT
         tools:node="merge" — that's for whole-element merging and doesn't
         propagate attributes from a partial declaration). -->
    <service
        android:name="androidx.work.impl.foreground.SystemForegroundService"
        android:foregroundServiceType="dataSync"
        tools:replace="android:foregroundServiceType" />
</application>
```

Don't forget `xmlns:tools="http://schemas.android.com/tools"` on the `<manifest>` root.

### Instrumented test manifest replicates the override

The composeApp test APK builds in isolation from `androidApp`. If you only declare the override in `androidApp/src/main/AndroidManifest.xml`, instrumented Worker tests will fail with `InvalidForegroundServiceTypeException: Starting FGS with type none... has been prohibited`. Copy the override into `<module>/src/androidDeviceTest/AndroidManifest.xml`:

```xml
<?xml version="1.0" encoding="utf-8"?>
<manifest xmlns:android="http://schemas.android.com/apk/res/android"
    xmlns:tools="http://schemas.android.com/tools">
    <uses-permission android:name="android.permission.FOREGROUND_SERVICE" />
    <uses-permission android:name="android.permission.FOREGROUND_SERVICE_DATA_SYNC" />
    <uses-permission android:name="android.permission.POST_NOTIFICATIONS" />
    <application>
        <service
            android:name="androidx.work.impl.foreground.SystemForegroundService"
            android:foregroundServiceType="dataSync"
            tools:replace="android:foregroundServiceType" />
    </application>
</manifest>
```

### POST_NOTIFICATIONS runtime prompt at the user-action boundary

Don't rely on a generic post-login rationale screen to grant POST_NOTIFICATIONS — many users skip it, and you'd never see the notification on the first upload. Prompt at the FAB tap (or whatever user action kicks off the work):

```kotlin
// expect in commonMain
@Composable
expect fun rememberPostNotificationsPermissionRequester(): PostNotificationsPermissionRequester

interface PostNotificationsPermissionRequester {
    fun requestIfNeeded()
}

// android actual
@Composable
actual fun rememberPostNotificationsPermissionRequester(): PostNotificationsPermissionRequester {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { /* result ignored — trySetForeground already silently degrades */ }
    return remember(launcher) {
        AndroidPostNotificationsPermissionRequester(
            isGranted = {
                Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                    PackageManager.PERMISSION_GRANTED
            },
            request = { launcher.launch(Manifest.permission.POST_NOTIFICATIONS) },
        )
    }
}

// ios actual — no-op (Control Center pill is OS-managed)
@Composable
actual fun rememberPostNotificationsPermissionRequester(): PostNotificationsPermissionRequester =
    remember { object : PostNotificationsPermissionRequester { override fun requestIfNeeded() = Unit } }
```

Call from the navigation graph composable that hosts the action button:

```kotlin
val notificationsRequester = rememberPostNotificationsPermissionRequester()
ObserveAsEvents(viewModel.uploadEvents) { event ->
    if (event is UploadEvent.OpenUploadPicker) {
        notificationsRequester.requestIfNeeded()  // fire-and-forget; dialog opens async
        pickerLauncher.launch()                    // picker opens immediately
    }
}
```

## 2. iOS: BGContinuedProcessingTask + Control Center pill

`BGContinuedProcessingTaskRequest` (iOS 26+) gives system-managed user-visible progress without a custom ActivityKit bundle.

```kotlin
// At enqueue time — set generic title/subtitle on the request
private fun submitRequest() {
    val request = BGContinuedProcessingTaskRequest(
        identifier = TASK_IDENTIFIER,
        title = "Uploading",
        subtitle = "Foldio is uploading your files",
    )
    memScoped {
        val errPtr = alloc<ObjCObjectVar<NSError?>>()
        BGTaskScheduler.sharedScheduler.submitTaskRequest(request, errPtr.ptr)
    }
}

// In the handler — set per-row title/subtitle so Control Center shows what's running
fun handle(task: BGContinuedProcessingTask) {
    // ...
    for ((idx, row) in pending.withIndex()) {
        task.updateTitle(
            title = row.displayName,
            subtitle = "Upload ${idx + 1} of ${pending.size}",
        )
        // ... resume the upload ...
    }
}
```

Swift registration:

```swift
init() {
    BGTaskScheduler.shared.register(
        forTaskWithIdentifier: "<your.identifier>",
        using: nil
    ) { task in
        guard let continuedTask = task as? BGContinuedProcessingTask else {
            task.setTaskCompleted(success: false)
            return
        }
        UploadBGTaskHandlerKt.handleUploadBackgroundTask(task: continuedTask)
    }
}
```

`Info.plist`:

```xml
<key>BGTaskSchedulerPermittedIdentifiers</key>
<array>
    <string>com.<yourapp>.upload</string>
</array>
```

## 3. Terminal-event observer bridge

### Common contract

```kotlin
// commonMain
interface UploadProgressSource {
    fun observe(): Flow<UploadTerminalEvent>
}

class UploadProgressObserver(private val source: UploadProgressSource) {
    fun observe(): Flow<UploadTerminalEvent> = source.observe()
}

sealed interface UploadTerminalEvent {
    val uploadId: String
    val displayName: String
    data class Completed(override val uploadId: String, override val displayName: String) : UploadTerminalEvent
    data class Failed(
        override val uploadId: String,
        override val displayName: String,
        val error: UploadError?,
    ) : UploadTerminalEvent
}
```

`interface` not `expect class` — lets `commonTest` substitute a fake.

### Android: WorkManager flow with first-emission flush

```kotlin
internal class WorkManagerUploadProgressSource(
    private val context: Context,
    private val pendingUploadDao: PendingUploadDao,
) : UploadProgressSource {

    override fun observe(): Flow<UploadTerminalEvent> {
        val emittedWorkIds = mutableSetOf<String>()
        var firstEmission = true
        return WorkManager.getInstance(context)
            .getWorkInfosByTagFlow(UploadWorker.TAG)
            .distinctUntilChanged()
            .transform { workInfos ->
                val isHistoricalFlush = firstEmission
                firstEmission = false

                for (info in workInfos) {
                    if (!info.state.isFinished) continue
                    if (!emittedWorkIds.add(info.id.toString())) continue

                    // Critical: first emission contains every terminal in
                    // WorkManager's ~24h retention. Register their ids for
                    // future dedup but DON'T emit — the event happened
                    // before this subscription started. Without this guard,
                    // every cold start fires a snackbar storm for every
                    // historical upload that ever failed.
                    if (isHistoricalFlush) continue

                    val uploadId = info.tags.firstOrNull { it != UploadWorker.TAG } ?: continue
                    val displayName = pendingUploadDao.findById(uploadId)?.displayName ?: continue

                    val event = when (info.state) {
                        WorkInfo.State.SUCCEEDED -> UploadTerminalEvent.Completed(uploadId, displayName)
                        WorkInfo.State.FAILED, WorkInfo.State.CANCELLED ->
                            UploadTerminalEvent.Failed(uploadId, displayName, error = null)
                        else -> null
                    }
                    if (event != null) emit(event)
                }
            }
    }
}
```

See `feedback_first_emission_flush_workinfos_flow` for the full reasoning.

### iOS: in-process bus

```kotlin
// iosMain — singleton bus written by the BGTask handler, read by the source
internal object IosUploadTerminalEventBus {
    private val _events = MutableSharedFlow<UploadTerminalEvent>(
        replay = 0,                  // ← critical, see below
        extraBufferCapacity = 16,
    )
    val events: Flow<UploadTerminalEvent> = _events.asSharedFlow()
    fun emit(event: UploadTerminalEvent) { _events.tryEmit(event) }
}

internal class IosUploadProgressSource : UploadProgressSource {
    override fun observe(): Flow<UploadTerminalEvent> = IosUploadTerminalEventBus.events
}
```

### Why `replay = 0` on the iOS bus

Same contract as Android's first-emission flush: if the BGTask completes while the foreground app isn't subscribed (user killed app, scene backgrounded), the event drops. The user sees the file via SSE on next browse — the snackbar is informational, not actionable, so missing one beats firing a storm of stale ones.

Lock the contract in with a test:

```kotlin
@Test
fun late_subscriber_misses_pre_subscription_emissions() = runTest {
    val source = IosUploadProgressSource()
    val observer = UploadProgressObserver(source)

    // Emit BEFORE anyone subscribes — must be dropped.
    IosUploadTerminalEventBus.emit(
        UploadTerminalEvent.Completed(uploadId = "missed", displayName = "dropped.bin"),
    )

    observer.observe().test {
        IosUploadTerminalEventBus.emit(
            UploadTerminalEvent.Completed(uploadId = "received", displayName = "kept.bin"),
        )
        assertEquals("received", awaitItem().uploadId)   // "missed" must not appear
        cancelAndIgnoreRemainingEvents()
    }
}
```

### Wire to the ViewModel

```kotlin
class FileBrowserViewModel(
    private val uploadProgressObserver: UploadProgressObserver,
    // ...
) : ViewModel() {

    val state: StateFlow<FileBrowserState> = _state
        .onStart { observeUploadTerminalEvents() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), FileBrowserState())

    private suspend fun observeUploadTerminalEvents() {
        uploadProgressObserver.observe().collect { event ->
            when (event) {
                is UploadTerminalEvent.Completed -> uploadEventChannel.send(
                    FileBrowserUploadEvent.UploadCompleted(event.displayName)
                )
                is UploadTerminalEvent.Failed -> uploadEventChannel.send(
                    FileBrowserUploadEvent.UploadFailed(
                        displayName = event.displayName,
                        reason = event.error?.toUploadUiText(),
                    )
                )
            }
        }
    }
}
```

Collect in `onStart()` per `feedback_vm_onstart_pattern` — never in `init {}`.

## Cross-references

- `feedback_try_set_foreground_defensive_wrapper`
- `feedback_first_emission_flush_workinfos_flow`
- ADR-014 (iOS BGContinuedProcessingTask + bus)
- `kmp-encryption` — for the master-key slot the Worker reads BEFORE posting the notification
- `kmp-observe-events` — for the `ObserveAsEvents` pattern the ViewModel uses to fan terminal events to snackbars
