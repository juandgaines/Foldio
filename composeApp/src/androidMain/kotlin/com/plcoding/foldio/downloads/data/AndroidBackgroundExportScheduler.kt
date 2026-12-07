package com.plcoding.foldio.downloads.data

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.plcoding.foldio.core.domain.BackgroundExportScheduler
import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import com.plcoding.foldio.core.domain.crypto.PreparedDek
import com.plcoding.foldio.sync.domain.SyncPreferences
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

/**
 * WorkManager-backed Android [BackgroundExportScheduler] (#298). Enqueues a
 * [DownloadExportWorker] that decrypts a file and writes the plaintext into the
 * public `Download/Foldio/` folder.
 *
 * Each export is unique work keyed `export:$fileId:$versionId` with
 * [ExistingWorkPolicy.KEEP] — re-tapping the same file (e.g. an impatient double
 * tap) is a safe no-op. Distinct key prefix (`export:`) from the W5b download
 * unique key (`download-$fileId-$versionId`), so the two never collide.
 *
 * The network constraint is chosen per-enqueue from [SyncPreferences.syncWifiOnly]
 * (#145): UNMETERED when the user opted into Wi-Fi-only sync, else CONNECTED —
 * matching `AndroidBackgroundDownloadScheduler`.
 *
 * ADR-038: the DEK is sealed into a `localDek` here, in the foreground, and handed to the
 * Worker via [DownloadExportWorker.KEY_LOCAL_DEK]; the Worker never needs the master key.
 */
internal class AndroidBackgroundExportScheduler(
    private val context: Context,
    private val dispatchers: DispatcherProvider,
    private val syncPreferences: SyncPreferences,
    private val exportDekPreparer: ExportDekPreparer,
) : BackgroundExportScheduler {

    private val workManager: WorkManager
        get() = WorkManager.getInstance(context)

    override suspend fun enqueueExport(
        fileId: String,
        versionId: String,
        displayName: String,
        mimeType: String,
    ) = withContext(dispatchers.io) {
        val prepared: PreparedDek = exportDekPreparer.prepare(fileId, versionId)
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(resolveNetworkType())
            .setRequiresStorageNotLow(true)
            .build()

        val request = OneTimeWorkRequestBuilder<DownloadExportWorker>()
            .setInputData(
                workDataOf(
                    DownloadExportWorker.KEY_FILE_ID to fileId,
                    DownloadExportWorker.KEY_VERSION_ID to versionId,
                    DownloadExportWorker.KEY_DISPLAY_NAME to displayName,
                    DownloadExportWorker.KEY_MIME_TYPE to mimeType,
                    DownloadExportWorker.KEY_LOCAL_DEK to prepared.localDek,
                )
            )
            .addTag(DownloadExportWorker.TAG)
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

    private fun uniqueName(fileId: String, versionId: String): String =
        "export:$fileId:$versionId"

    /**
     * UNMETERED when the user opted into Wi-Fi-only sync (#145), else CONNECTED.
     * Read fresh per enqueue.
     */
    private suspend fun resolveNetworkType(): NetworkType =
        if (syncPreferences.syncWifiOnly.first()) NetworkType.UNMETERED else NetworkType.CONNECTED

    companion object {
        private const val BACKOFF_INITIAL_SECONDS = 30L
    }
}
