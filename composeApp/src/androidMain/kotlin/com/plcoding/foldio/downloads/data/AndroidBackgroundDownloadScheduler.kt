package com.plcoding.foldio.downloads.data

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import com.plcoding.foldio.downloads.domain.BackgroundDownloadScheduler
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

/**
 * WorkManager-backed Android implementation of [BackgroundDownloadScheduler]
 * (W5b / Gap B). Mirrors
 * [com.plcoding.foldio.upload.data.AndroidBackgroundUploadScheduler].
 *
 * Each download is enqueued as a unique [androidx.work.OneTimeWorkRequest]
 * keyed on `download-$fileId-$versionId` with [ExistingWorkPolicy.KEEP] —
 * re-enqueueing the same (fileId, versionId) pair (e.g. a duplicate queue from
 * a transient ViewModel re-binding, or five concurrent taps) is a safe no-op:
 * exactly one Worker runs.
 *
 * The Worker is tagged `"download"` so [cancelAllDownloads] (and any future
 * logout hook) can drop every in-flight download in one call.
 */
internal class AndroidBackgroundDownloadScheduler(
    private val context: Context,
    private val dispatchers: DispatcherProvider,
) : BackgroundDownloadScheduler {

    private val workManager: WorkManager
        get() = WorkManager.getInstance(context)

    override suspend fun enqueueDownload(
        fileId: String,
        versionId: String,
    ) = withContext(dispatchers.io) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .setRequiresStorageNotLow(true)
            .build()

        val request = OneTimeWorkRequestBuilder<DownloadWorker>()
            .setInputData(
                workDataOf(
                    DownloadWorker.KEY_FILE_ID to fileId,
                    DownloadWorker.KEY_VERSION_ID to versionId,
                )
            )
            .addTag(DownloadWorker.TAG)
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, BACKOFF_INITIAL_SECONDS, TimeUnit.SECONDS)
            .build()

        workManager.enqueueUniqueWork(
            uniqueName(fileId, versionId),
            ExistingWorkPolicy.KEEP,
            request,
        ).result.get()
        Unit
    }

    override suspend fun cancelDownload(
        fileId: String,
        versionId: String,
    ) = withContext(dispatchers.io) {
        workManager.cancelUniqueWork(uniqueName(fileId, versionId)).result.get()
        Unit
    }

    override suspend fun cancelAllDownloads() = withContext(dispatchers.io) {
        workManager.cancelAllWorkByTag(DownloadWorker.TAG).result.get()
        Unit
    }

    private fun uniqueName(fileId: String, versionId: String): String =
        "download-$fileId-$versionId"

    companion object {
        private const val BACKOFF_INITIAL_SECONDS = 30L
    }
}
