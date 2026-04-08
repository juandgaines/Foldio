## 3. Android — WorkManager Implementation

> **Note:** WorkManager's `CoroutineWorker.doWork()` returns `androidx.work.ListenableWorker.Result`
> (`Result.success()`, `Result.failure()`, `Result.retry()`). This is **not** the custom `Result<D, E>`
> from `core:domain`. The two types coexist — use fully qualified names if both are imported.

```kotlin
// core/data/androidMain/kotlin/background/AndroidBackgroundTaskScheduler.kt
package com.<yourcompany>.core.data.background

import android.content.Context
import androidx.work.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import com.<yourcompany>.core.database.BackgroundTaskDao

actual class BackgroundTaskScheduler(
    private val context: Context,
    private val taskDao: BackgroundTaskDao
) {
    private val workManager = WorkManager.getInstance(context)

    actual fun scheduleUpload(taskId: String, filePath: String, uploadUrl: String) {
        val inputData = workDataOf(
            UploadWorker.KEY_TASK_ID to taskId,
            UploadWorker.KEY_FILE_PATH to filePath,
            UploadWorker.KEY_UPLOAD_URL to uploadUrl
        )

        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        val uploadWork = OneTimeWorkRequestBuilder<UploadWorker>()
            .setInputData(inputData)
            .setConstraints(constraints)
            .setBackoffCriteria(
                BackoffPolicy.EXPONENTIAL,
                WorkRequest.MIN_BACKOFF_MILLIS,
                java.util.concurrent.TimeUnit.MILLISECONDS
            )
            .addTag("upload_$taskId")
            .build()

        workManager.enqueueUniqueWork(
            "upload_$taskId",
            ExistingWorkPolicy.KEEP, // Prevent duplicate uploads
            uploadWork
        )
    }

    actual fun scheduleSync(taskId: String) {
        val inputData = workDataOf(
            SyncWorker.KEY_TASK_ID to taskId
        )

        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        val syncWork = OneTimeWorkRequestBuilder<SyncWorker>()
            .setInputData(inputData)
            .setConstraints(constraints)
            .addTag("sync_$taskId")
            .build()

        workManager.enqueueUniqueWork(
            "sync_$taskId",
            ExistingWorkPolicy.REPLACE,
            syncWork
        )
    }

    actual fun cancelTask(taskId: String) {
        workManager.cancelUniqueWork("upload_$taskId")
        workManager.cancelUniqueWork("sync_$taskId")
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

```kotlin
// core/data/androidMain/kotlin/background/UploadWorker.kt
package com.<yourcompany>.core.data.background

import android.content.Context
import androidx.work.*
import com.<yourcompany>.core.data.uploads.UploadManager
import com.<yourcompany>.core.data.uploads.UploadProgress
import com.<yourcompany>.core.database.BackgroundTaskDao
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

class UploadWorker(
    context: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(context, workerParams), KoinComponent {

    private val uploadManager: UploadManager by inject()
    private val taskDao: BackgroundTaskDao by inject()

    companion object {
        const val KEY_TASK_ID = "task_id"
        const val KEY_FILE_PATH = "file_path"
        const val KEY_UPLOAD_URL = "upload_url"
    }

    override suspend fun doWork(): Result {
        val taskId = inputData.getString(KEY_TASK_ID) ?: return Result.failure()
        val filePath = inputData.getString(KEY_FILE_PATH) ?: return Result.failure()

        // Show foreground notification for long uploads
        setForeground(createForegroundInfo(taskId))

        taskDao.updateProgress(taskId, "RUNNING", 0f)

        var lastResult: Result = Result.failure()

        uploadManager.uploadFile(filePath).collect { progress ->
            when (progress) {
                is UploadProgress.Uploading -> {
                    val percent = progress.percentComplete / 100f
                    taskDao.updateProgress(taskId, "RUNNING", percent)

                    // Report progress to WorkManager observers
                    setProgress(workDataOf("progress" to percent))
                }
                is UploadProgress.Complete -> {
                    taskDao.updateProgress(taskId, "SUCCEEDED", 1f)
                    lastResult = Result.success()
                }
                is UploadProgress.Failed -> {
                    taskDao.markFailed(taskId, progress.error.toString())
                    lastResult = if (runAttemptCount < 3) Result.retry() else Result.failure()
                }
                else -> Unit
            }
        }

        return lastResult
    }

    private fun createForegroundInfo(taskId: String): ForegroundInfo {
        val notification = android.app.Notification.Builder(
            applicationContext,
            "uploads"
        )
            .setContentTitle("Uploading file")
            .setContentText("Upload in progress...")
            .setSmallIcon(android.R.drawable.ic_menu_upload)
            .setOngoing(true)
            .build()

        return ForegroundInfo(taskId.hashCode(), notification)
    }
}
```

```kotlin
// core/data/androidMain/kotlin/background/SyncWorker.kt
package com.<yourcompany>.core.data.background

import android.content.Context
import androidx.work.*
import com.<yourcompany>.core.data.sync.FullSyncManager
import com.<yourcompany>.core.data.sync.SyncEvent
import com.<yourcompany>.core.database.BackgroundTaskDao
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

class SyncWorker(
    context: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(context, workerParams), KoinComponent {

    private val syncManager: FullSyncManager by inject()
    private val taskDao: BackgroundTaskDao by inject()

    companion object {
        const val KEY_TASK_ID = "task_id"
    }

    override suspend fun doWork(): Result {
        val taskId = inputData.getString(KEY_TASK_ID) ?: return Result.failure()

        taskDao.updateProgress(taskId, "RUNNING", 0f)

        var lastResult: Result = Result.failure()

        syncManager.syncAllFiles().collect { event ->
            when (event) {
                is SyncEvent.SyncProgress -> {
                    // Approximate progress (unknown total, just track count)
                    taskDao.updateProgress(taskId, "RUNNING", 0.5f)
                }
                is SyncEvent.SyncComplete -> {
                    taskDao.updateProgress(taskId, "SUCCEEDED", 1f)
                    lastResult = Result.success()
                }
                is SyncEvent.Error -> {
                    taskDao.markFailed(taskId, event.message)
                    lastResult = if (runAttemptCount < 3) Result.retry() else Result.failure()
                }
                else -> Unit
            }
        }

        return lastResult
    }
}
```
