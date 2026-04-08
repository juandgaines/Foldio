## 5. Desktop — Simple Coroutine Implementation

```kotlin
// core/data/desktopMain/kotlin/background/DesktopBackgroundTaskScheduler.kt
package com.<yourcompany>.core.data.background

import kotlinx.coroutines.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import com.<yourcompany>.core.data.uploads.UploadManager
import com.<yourcompany>.core.data.uploads.UploadProgress
import com.<yourcompany>.core.data.sync.FullSyncManager
import com.<yourcompany>.core.data.sync.SyncEvent
import com.<yourcompany>.core.database.BackgroundTaskDao

actual class BackgroundTaskScheduler(
    private val uploadManager: UploadManager,
    private val syncManager: FullSyncManager,
    private val taskDao: BackgroundTaskDao,
    private val scope: CoroutineScope
) {
    private val runningJobs = mutableMapOf<String, Job>()

    actual fun scheduleUpload(taskId: String, filePath: String, uploadUrl: String) {
        val job = scope.launch {
            taskDao.updateProgress(taskId, "RUNNING", 0f)

            uploadManager.uploadFile(filePath).collect { progress ->
                when (progress) {
                    is UploadProgress.Uploading -> {
                        taskDao.updateProgress(taskId, "RUNNING", progress.percentComplete / 100f)
                    }
                    is UploadProgress.Complete -> {
                        taskDao.updateProgress(taskId, "SUCCEEDED", 1f)
                    }
                    is UploadProgress.Failed -> {
                        taskDao.markFailed(taskId, progress.error.toString())
                    }
                    else -> Unit
                }
            }
        }
        runningJobs[taskId] = job
    }

    actual fun scheduleSync(taskId: String) {
        val job = scope.launch {
            taskDao.updateProgress(taskId, "RUNNING", 0f)

            syncManager.syncAllFiles().collect { event ->
                when (event) {
                    is SyncEvent.SyncComplete -> {
                        taskDao.updateProgress(taskId, "SUCCEEDED", 1f)
                    }
                    is SyncEvent.Error -> {
                        taskDao.markFailed(taskId, event.message)
                    }
                    else -> Unit
                }
            }
        }
        runningJobs[taskId] = job
    }

    actual fun cancelTask(taskId: String) {
        runningJobs[taskId]?.cancel()
        runningJobs.remove(taskId)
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
}
```
