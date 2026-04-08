## 4. iOS — BGTaskScheduler + Background URLSession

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
