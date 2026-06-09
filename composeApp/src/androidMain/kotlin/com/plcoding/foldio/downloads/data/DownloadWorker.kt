package com.plcoding.foldio.downloads.data

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.Result as DomainResult
import com.plcoding.foldio.downloads.domain.DownloadRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.launch
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

/**
 * Background runner for resumable offline downloads (W5b / Gap B). Constructed
 * by WorkManager via reflection — Koin dependencies are resolved with
 * `KoinComponent.by inject()` because [CoroutineWorker] requires a
 * `(Context, WorkerParameters)` constructor.
 *
 * Mirrors [com.plcoding.foldio.upload.data.UploadWorker] but is intentionally
 * leaner:
 *  - **No master key.** Downloads store ciphertext at rest and decrypt on
 *    access (ADR-019 / ADR-023), so the cache coordinate is cryptographically
 *    inert — the Worker never unwraps a key.
 *  - **No duplicate disk guard.** [DownloadRepository.resumeDownload] does its
 *    own size-aware free-space pre-flight internally; the Worker just delegates.
 *
 * Maps [DataError] to WorkManager's three-state result:
 *  - transient transport (`Remote.NO_INTERNET` / `REQUEST_TIMEOUT` /
 *    `SERVER_ERROR` / `SERVICE_UNAVAILABLE` / `TOO_MANY_REQUESTS`,
 *    `Connection.NOT_CONNECTED`) → [Result.retry] (WorkManager exponential
 *    backoff resumes from the partial `.part`).
 *  - everything else (auth, not-found, disk-full, malformed) → [Result.failure];
 *    the repository has already marked the durable row FAILED.
 */
internal class DownloadWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params), KoinComponent {

    private val downloadRepository: DownloadRepository by inject()

    override suspend fun doWork(): Result = coroutineScope {
        val fileId = inputData.getString(KEY_FILE_ID)?.takeIf { it.isNotBlank() }
            ?: return@coroutineScope Result.failure()

        trySetForeground(fraction = 0f)

        // Mirror the durable row's progressFraction into the foreground
        // notification so a multi-MB download shows a live % instead of a frozen
        // indeterminate bar — resumeDownload updates bytesDownloaded as chunks
        // stream onto the .part. Same observe-and-publish shape as UploadWorker.
        val progressJob = launch {
            downloadRepository.observeDownloads()
                .mapNotNull { rows -> rows.firstOrNull { it.fileId == fileId }?.progressFraction }
                .distinctUntilChanged()
                .collect { fraction -> trySetForeground(fraction) }
        }

        // resumeDownload returns Result<Unit, DataError> for every outcome — it
        // catches its own I/O + crypto internally and marks the row FAILED on
        // terminal errors. The only thing that propagates is CancellationException
        // (a WorkManager stop), which coroutineScope rethrows as-is.
        try {
            when (val r = downloadRepository.resumeDownload(fileId)) {
                is DomainResult.Success -> Result.success()
                is DomainResult.Failure ->
                    if (r.error.isTransient()) Result.retry() else Result.failure()
            }
        } finally {
            progressJob.cancel()
        }
    }

    /**
     * Transient transport errors leave the `.part` + the durable
     * QUEUED/DOWNLOADING row in place so WorkManager's exponential backoff
     * resumes the ranged fetch. Everything else is terminal — the repository
     * has already marked the row FAILED.
     */
    private fun DataError.isTransient(): Boolean = when (this) {
        DataError.Remote.NO_INTERNET,
        DataError.Remote.REQUEST_TIMEOUT,
        DataError.Remote.SERVER_ERROR,
        DataError.Remote.SERVICE_UNAVAILABLE,
        DataError.Remote.TOO_MANY_REQUESTS,
        DataError.Connection.NOT_CONNECTED,
        -> true

        else -> false
    }

    /**
     * Same defensive shape as [com.plcoding.foldio.upload.data.UploadWorker]:
     * `setForeground` can throw across the notification + FGS lifecycle on
     * API 33+ / 34+. Degrade to a silent download rather than crashing the
     * host process.
     *
     *  - `SecurityException` — POST_NOTIFICATIONS denied (API 33+).
     *  - `IllegalStateException` — `ForegroundServiceStartNotAllowedException`
     *    on API 34+, or OEM ROMs blocking foreground-service starts.
     *  - `IllegalArgumentException` — `InvalidForegroundServiceTypeException`
     *    on API 34+ (targetSdk 36) when the FGS type doesn't match the manifest.
     */
    private suspend fun trySetForeground(fraction: Float) {
        try {
            setForeground(createForegroundInfo(fraction))
        } catch (e: CancellationException) {
            throw e
        } catch (_: SecurityException) {
            // POST_NOTIFICATIONS denied — continue silently.
        } catch (_: IllegalStateException) {
            // API 34+ ForegroundServiceStartNotAllowedException / OEM
            // foreground-service block — continue silently.
        } catch (_: IllegalArgumentException) {
            // API 34+ InvalidForegroundServiceTypeException (targetSdk 36
            // enforces manifest declaration) — continue silently rather
            // than crashing the host process.
        }
    }

    private fun createForegroundInfo(fraction: Float): ForegroundInfo {
        ensureChannel()
        val pct = (fraction * 100f).toInt().coerceIn(0, 100)

        val tapIntent = applicationContext.packageManager
            .getLaunchIntentForPackage(applicationContext.packageName)
            ?.apply { addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP) }
        val contentIntent = tapIntent?.let {
            PendingIntent.getActivity(
                applicationContext,
                0,
                it,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        }

        val builder = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("Downloading…")
            .setContentText(if (fraction > 0f) "$pct%" else "Saving for offline access")
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .apply {
                // Determinate bar once we have real progress; indeterminate until
                // the first bytesDownloaded update lands.
                if (fraction > 0f) setProgress(100, pct, false) else setProgress(0, 0, true)
                if (contentIntent != null) setContentIntent(contentIntent)
            }

        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(
                NOTIFICATION_ID,
                builder.build(),
                android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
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
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Downloads",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Progress for background offline downloads"
            setShowBadge(false)
        }
        nm.createNotificationChannel(channel)
    }

    companion object {
        internal const val KEY_FILE_ID = "fileId"
        internal const val KEY_VERSION_ID = "versionId"
        internal const val TAG = "download"

        // Distinct from the upload channel ("upload_progress") so downloads
        // get their own user-controllable notification channel.
        internal const val CHANNEL_ID = "download_progress"
        private const val NOTIFICATION_ID = 0xF01D20
    }
}
