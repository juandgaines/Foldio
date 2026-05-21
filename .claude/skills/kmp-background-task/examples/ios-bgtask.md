## iOS — BGTaskScheduler

### Default for iOS 26+: `BGContinuedProcessingTaskRequest`

If `ios.deploymentTarget >= 26.0` in your `cocoapods` DSL, prefer `BGContinuedProcessingTaskRequest` over the legacy `BGProcessingTaskRequest`. Key wins:

- Renders the work in Control Center / Live Activity rail via `task.updateTitle(title:subtitle:)` set per-row by the handler. No custom ActivityKit bundle needed — the OS handles the UI.
- More generous execution budget than `BGProcessingTask`'s opaque ~30s (justified by user visibility).
- User can see and (eventually) cancel from system UI.

```kotlin
// iosMain — submit a BGContinuedProcessingTaskRequest
internal class IosBackgroundUploadScheduler(
    private val dispatchers: DispatcherProvider,
    private val logger: FoldioLogger,
) : BackgroundUploadScheduler {

    override suspend fun enqueueUpload(uploadId: String) = withContext(dispatchers.io) {
        val request = BGContinuedProcessingTaskRequest(
            identifier = TASK_IDENTIFIER,
            title = "Uploading",                                  // shown in Control Center
            subtitle = "Foldio is uploading your files",          // handler can update per-row
        )
        memScoped {
            val errPtr = alloc<ObjCObjectVar<NSError?>>()
            BGTaskScheduler.sharedScheduler.submitTaskRequest(request, errPtr.ptr)
        }
    }

    override suspend fun cancelUpload(uploadId: String) = withContext(dispatchers.io) {
        BGTaskScheduler.sharedScheduler.cancelTaskRequestWithIdentifier(TASK_IDENTIFIER)
    }

    override suspend fun cancelAllUploads() = withContext(dispatchers.io) {
        BGTaskScheduler.sharedScheduler.cancelTaskRequestWithIdentifier(TASK_IDENTIFIER)
    }

    companion object {
        const val TASK_IDENTIFIER = "com.<yourapp>.upload"
    }
}
```

### Handler (Swift-callable) — updates Control Center per-row

```kotlin
// iosMain — UploadBGTaskHandler.kt
@OptIn(ExperimentalForeignApi::class)
object UploadBGTaskHandler {

    fun handle(task: BGContinuedProcessingTask) {
        val koin = KoinPlatformTools.defaultContext().getOrNull() ?: run {
            task.setTaskCompletedWithSuccess(false); return
        }
        val keyProvider = koin.get<WorkerMasterKeyProvider>()
        val repository = koin.get<UploadRepository>()
        val pendingDao = koin.get<PendingUploadDao>()

        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val completed = CompletableDeferred<Boolean>()

        task.expirationHandler = {
            scope.cancel("expired")
            completed.complete(false)
        }

        scope.launch {
            val key = keyProvider.get() ?: run { completed.complete(false); return@launch }
            val pending = pendingDao.findAll()
            for ((idx, row) in pending.withIndex()) {
                if (!isActive) break
                // Update Control Center pill so user sees what's currently uploading
                task.updateTitle(
                    title = row.displayName,
                    subtitle = "Upload ${idx + 1} of ${pending.size}",
                )
                runCatching { repository.resumeUpload(row.uploadId, key) }
                // Emit terminal event to the in-process bus so foreground VM gets it
                // (see examples/foreground-observer-bridge.md)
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

@OptIn(ExperimentalForeignApi::class)
fun handleUploadBackgroundTask(task: BGContinuedProcessingTask) =
    UploadBGTaskHandler.handle(task)
```

### Swift registration (`iOSApp.swift`)

```swift
import SwiftUI
import BackgroundTasks
import ComposeApp

@main
struct iOSApp: App {
    init() {
        // BGTaskScheduler requires registration BEFORE
        // application:didFinishLaunchingWithOptions: returns. The App
        // init runs at that point — registering here beats the cutoff.
        BGTaskScheduler.shared.register(
            forTaskWithIdentifier: "com.<yourapp>.upload",
            using: nil
        ) { task in
            guard let continuedTask = task as? BGContinuedProcessingTask else {
                task.setTaskCompleted(success: false); return
            }
            UploadBGTaskHandlerKt.handleUploadBackgroundTask(task: continuedTask)
        }
    }
    var body: some Scene { WindowGroup { ContentView() } }
}
```

### `Info.plist`

```xml
<key>BGTaskSchedulerPermittedIdentifiers</key>
<array>
    <string>com.<yourapp>.upload</string>
</array>
```

### Self-rescheduling drain

`BGContinuedProcessingTaskRequest` does NOT auto-reschedule. If the handler exits with rows remaining in `pending_uploads`, the handler must submit a fresh request before calling `setTaskCompletedWithSuccess`. Pattern shown above in `completed.invokeOnCompletion`.

### Single shared identifier

Don't register a per-uploadId identifier. `BGTaskScheduler` caps registered identifiers (Info.plist whitelist); per-id isn't viable. The `pending_uploads` Room table is the canonical queue; the BGTask is just the "wake me when there's work" signal. `enqueueUpload(uploadId)` and `cancelUpload(uploadId)` both manipulate the same shared request.

### Logging discipline

Never log uploadId, file path, display name, or any master-key bytes from inside the handler. Log counts + terminal states only (the file-name etc. are path-derived per spec 015 §security).

---

### Fallback: `BGProcessingTaskRequest` (iOS ≤25, deprecated for new work)

If your project still supports iOS < 26 (Foldio bumped to iOS 26 in PR #105 — see ADR-014), `BGProcessingTaskRequest` is the legacy path:

```kotlin
val request = BGProcessingTaskRequest(identifier = TASK_IDENTIFIER).apply {
    requiresNetworkConnectivity = true
    requiresExternalPower = false
}
BGTaskScheduler.sharedScheduler.submitTaskRequest(request, null)
```

Handler signature is `BGProcessingTask` (not `BGContinuedProcessingTask`). No `updateTitle` — work is silent (no Control Center pill). Same self-rescheduling discipline.

---

### Background URLSession (for large file transfers, both iOS 26+ and earlier)

For uploads/downloads that need to survive the entire process lifecycle (not just a BGTask handler invocation window), use `URLSession` with a background configuration. The OS manages the transfer; delegate callbacks fire on app relaunch.

Original BGTaskScheduler+URLSession example below — keep for non-Foldio projects that don't use the iOS 26 BGContinuedProcessingTask pattern:

## 4. iOS — BGTaskScheduler + Background URLSession (legacy / non-key-required)

```kotlin
// core/data/iosMain/kotlin/background/IosBackgroundTaskScheduler.kt
package com.<yourcompany>.core.data.background

import kotlinx.coroutines.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import platform.BackgroundTasks.*
import platform.Foundation.*
import com.<yourcompany>.core.database.BackgroundTaskDao

actual class BackgroundTaskScheduler(
    private val taskDao: BackgroundTaskDao,
    private val scope: CoroutineScope
) {
    companion object {
        // Must match Info.plist BGTaskSchedulerPermittedIdentifiers
        const val UPLOAD_TASK_ID = "com.<yourcompany>.upload"
        const val SYNC_TASK_ID = "com.<yourcompany>.sync"
    }

    /**
     * Call once at app launch to register BGTask handlers.
     */
    fun registerTaskHandlers(
        uploadHandler: suspend (String, String) -> Unit,
        syncHandler: suspend () -> Unit
    ) {
        BGTaskScheduler.sharedScheduler.registerForTaskWithIdentifier(
            identifier = UPLOAD_TASK_ID,
            usingQueue = null
        ) { task ->
            handleUploadTask(task as BGProcessingTask, uploadHandler)
        }

        BGTaskScheduler.sharedScheduler.registerForTaskWithIdentifier(
            identifier = SYNC_TASK_ID,
            usingQueue = null
        ) { task ->
            handleSyncTask(task as BGProcessingTask, syncHandler)
        }
    }

    actual fun scheduleUpload(taskId: String, filePath: String, uploadUrl: String) {
        // Persist task info for handler to pick up
        scope.launch {
            taskDao.upsertTask(
                BackgroundTaskEntity(
                    taskId = taskId,
                    type = "UPLOAD",
                    status = "PENDING",
                    payload = "{\"filePath\":\"$filePath\",\"uploadUrl\":\"$uploadUrl\"}"
                )
            )
        }

        val request = BGProcessingTaskRequest(identifier = UPLOAD_TASK_ID)
        request.requiresNetworkConnectivity = true
        request.requiresExternalPower = false

        try {
            BGTaskScheduler.sharedScheduler.submitTaskRequest(request, error = null)
        } catch (e: Exception) {
            // Handle scheduling error
        }
    }

    actual fun scheduleSync(taskId: String) {
        scope.launch {
            taskDao.upsertTask(
                BackgroundTaskEntity(
                    taskId = taskId,
                    type = "SYNC",
                    status = "PENDING",
                    payload = "{}"
                )
            )
        }

        val request = BGProcessingTaskRequest(identifier = SYNC_TASK_ID)
        request.requiresNetworkConnectivity = true

        try {
            BGTaskScheduler.sharedScheduler.submitTaskRequest(request, error = null)
        } catch (e: Exception) {
            // Handle scheduling error
        }
    }

    actual fun cancelTask(taskId: String) {
        BGTaskScheduler.sharedScheduler.cancelAllTaskRequests()
        scope.launch {
            taskDao.updateProgress(taskId, "CANCELLED", 0f)
        }
    }

    actual fun observeTaskStatus(taskId: String): Flow<BackgroundTaskStatus> {
        return taskDao.observeTask(taskId).map { entity ->
            when (entity?.status) {
                "PENDING" -> BackgroundTaskStatus.Pending
                "RUNNING" -> BackgroundTaskStatus.Running(entity.progress)
                "SUCCEEDED" -> BackgroundTaskStatus.Succeeded
                "FAILED" -> BackgroundTaskStatus.Failed(entity.errorMessage ?: "Unknown error")
                "CANCELLED" -> BackgroundTaskStatus.Cancelled
                else -> BackgroundTaskStatus.Pending
            }
        }
    }

    private fun handleUploadTask(
        task: BGProcessingTask,
        handler: suspend (String, String) -> Unit
    ) {
        val job = scope.launch {
            val pendingTask = taskDao.observePendingTasks()
            // Process first pending upload task
            // ... invoke handler with filePath and uploadUrl
        }

        task.expirationHandler = {
            job.cancel()
        }

        job.invokeOnCompletion { error ->
            task.setTaskCompletedWithSuccess(error == null)
        }
    }

    private fun handleSyncTask(
        task: BGProcessingTask,
        handler: suspend () -> Unit
    ) {
        val job = scope.launch {
            handler()
        }

        task.expirationHandler = {
            job.cancel()
        }

        job.invokeOnCompletion { error ->
            task.setTaskCompletedWithSuccess(error == null)
        }
    }
}
```

### iOS Background URLSession (for large uploads)

```kotlin
// core/data/iosMain/kotlin/background/BackgroundURLSessionDelegate.kt
package com.<yourcompany>.core.data.background

import kotlinx.coroutines.*
import platform.Foundation.*

/**
 * For large file uploads that must survive app termination,
 * use a background NSURLSession instead of BGTaskScheduler.
 *
 * Key setup:
 * 1. Create session with background configuration
 * 2. System manages upload even after app is killed
 * 3. App relaunched with delegate callbacks on completion
 */
class BackgroundUploadSessionManager(
    private val taskDao: BackgroundTaskDao,
    private val scope: CoroutineScope
) {
    companion object {
        const val SESSION_ID = "com.<yourcompany>.background-upload"
    }

    private val session: NSURLSession by lazy {
        val config = NSURLSessionConfiguration
            .backgroundSessionConfigurationWithIdentifier(SESSION_ID)
        config.allowsCellularAccess = true
        config.sessionSendsLaunchEvents = true

        NSURLSession.sessionWithConfiguration(
            configuration = config,
            delegate = UploadSessionDelegate(taskDao, scope),
            delegateQueue = NSOperationQueue.mainQueue
        )
    }

    /**
     * Schedule a background upload.
     * The file at filePath will be uploaded even if app is terminated.
     */
    fun scheduleBackgroundUpload(
        taskId: String,
        filePath: String,
        uploadUrl: String
    ) {
        val url = NSURL(string = uploadUrl) ?: return
        val request = NSMutableURLRequest(uRL = url).apply {
            setHTTPMethod("POST")
            setValue("application/octet-stream", forHTTPHeaderField = "Content-Type")
            setValue(taskId, forHTTPHeaderField = "X-Task-Id")
        }

        val fileUrl = NSURL.fileURLWithPath(filePath)
        session.uploadTaskWithRequest(request, fromFile = fileUrl).resume()
    }

    /**
     * Call from AppDelegate.application(_:handleEventsForBackgroundURLSession:completionHandler:)
     * to reconnect to the background session on app relaunch.
     */
    fun reconnectSession(completionHandler: () -> Unit) {
        // Accessing `session` lazy property recreates it with delegate
        // Store completion handler for delegate to call when all events delivered
        (session.delegate as? UploadSessionDelegate)?.systemCompletionHandler = completionHandler
    }
}

/**
 * Delegate receives upload progress/completion callbacks,
 * including when app was terminated and relaunched by system.
 */
class UploadSessionDelegate(
    private val taskDao: BackgroundTaskDao,
    private val scope: CoroutineScope
) : NSObject(), NSURLSessionTaskDelegateProtocol, NSURLSessionDelegateProtocol {

    var systemCompletionHandler: (() -> Unit)? = null

    // Called as upload progresses
    override fun URLSession(
        session: NSURLSession,
        task: NSURLSessionTask,
        didSendBodyData: Long,
        totalBytesSent: Long,
        totalBytesExpectedToSend: Long
    ) {
        val taskId = task.currentRequest?.valueForHTTPHeaderField("X-Task-Id") ?: return
        val progress = totalBytesSent.toFloat() / totalBytesExpectedToSend.toFloat()

        scope.launch {
            taskDao.updateProgress(taskId, "RUNNING", progress)
        }
    }

    // Called when upload completes (success or failure)
    override fun URLSession(
        session: NSURLSession,
        task: NSURLSessionTask,
        didCompleteWithError: NSError?
    ) {
        val taskId = task.currentRequest?.valueForHTTPHeaderField("X-Task-Id") ?: return

        scope.launch {
            if (didCompleteWithError != null) {
                taskDao.markFailed(taskId, didCompleteWithError.localizedDescription)
            } else {
                taskDao.updateProgress(taskId, "SUCCEEDED", 1f)
            }
        }
    }

    // Called when all background events have been delivered (app relaunch scenario)
    override fun URLSessionDidFinishEventsForBackgroundURLSession(session: NSURLSession) {
        systemCompletionHandler?.invoke()
        systemCompletionHandler = null
    }
}
```

## 8. iOS Info.plist Setup

```xml
<!-- Add to Info.plist -->
<key>BGTaskSchedulerPermittedIdentifiers</key>
<array>
    <string>com.<yourcompany>.upload</string>
    <string>com.<yourcompany>.sync</string>
</array>
<key>UIBackgroundModes</key>
<array>
    <string>fetch</string>
    <string>processing</string>
</array>
```
