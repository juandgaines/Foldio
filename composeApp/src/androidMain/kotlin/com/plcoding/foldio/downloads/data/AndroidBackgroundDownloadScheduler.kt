package com.plcoding.foldio.downloads.data

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.plcoding.foldio.core.database.DownloadDao
import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import com.plcoding.foldio.downloads.domain.BackgroundDownloadScheduler
import com.plcoding.foldio.downloads.domain.DownloadState
import com.plcoding.foldio.sync.domain.SyncPreferences
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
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
 *
 * The network constraint is chosen per-enqueue from [SyncPreferences.syncWifiOnly]
 * (#145): UNMETERED when the user opted into Wi-Fi-only sync, else CONNECTED.
 */
internal class AndroidBackgroundDownloadScheduler(
    private val context: Context,
    private val dispatchers: DispatcherProvider,
    private val syncPreferences: SyncPreferences,
    private val downloadDao: DownloadDao,
) : BackgroundDownloadScheduler {

    private val workManager: WorkManager
        get() = WorkManager.getInstance(context)

    override suspend fun enqueueDownload(
        fileId: String,
        versionId: String,
    ) = withContext(dispatchers.io) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(resolveNetworkType())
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

    /**
     * #145 — re-enqueue every active download so a Wi-Fi-only toggle flip takes
     * effect on work already queued. Re-enqueues QUEUED / DOWNLOADING rows with
     * [ExistingWorkPolicy.REPLACE] (the only policy that swaps the frozen
     * NetworkType constraint). Resume-safe: a download resumes from its durable
     * `.part` + row cursor, so cancelling and re-enqueuing a mid-stream Worker
     * just continues the ranged fetch. Driven from [WifiOnlyRequeueCoordinator].
     */
    override suspend fun rescheduleActiveWork() = withContext(dispatchers.io) {
        val networkType = resolveNetworkType()
        val active = downloadDao.observeAll().first().filter {
            it.state == DownloadState.QUEUED.name || it.state == DownloadState.DOWNLOADING.name
        }
        // Each enqueue's Operation.result.get() blocks until WorkManager commits;
        // re-enqueue the rows concurrently rather than serially (review #336).
        coroutineScope {
            active.map { row ->
                async {
                    val constraints = Constraints.Builder()
                        .setRequiredNetworkType(networkType)
                        .setRequiresStorageNotLow(true)
                        .build()
                    val request = OneTimeWorkRequestBuilder<DownloadWorker>()
                        .setInputData(
                            workDataOf(
                                DownloadWorker.KEY_FILE_ID to row.fileId,
                                DownloadWorker.KEY_VERSION_ID to row.versionId,
                            )
                        )
                        .addTag(DownloadWorker.TAG)
                        .setConstraints(constraints)
                        .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, BACKOFF_INITIAL_SECONDS, TimeUnit.SECONDS)
                        .build()
                    workManager.enqueueUniqueWork(
                        uniqueName(row.fileId, row.versionId),
                        ExistingWorkPolicy.REPLACE,
                        request,
                    ).result.get()
                }
            }.awaitAll()
        }
        Unit
    }

    private fun uniqueName(fileId: String, versionId: String): String =
        "download-$fileId-$versionId"

    /**
     * UNMETERED when the user opted into Wi-Fi-only sync (#145), else CONNECTED.
     * Read fresh per enqueue; existing work is re-driven by [rescheduleActiveWork].
     */
    private suspend fun resolveNetworkType(): NetworkType =
        if (syncPreferences.syncWifiOnly.first()) NetworkType.UNMETERED else NetworkType.CONNECTED

    companion object {
        private const val BACKOFF_INITIAL_SECONDS = 30L
    }
}
