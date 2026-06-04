package com.plcoding.foldio.upload.data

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
import androidx.work.workDataOf
import com.plcoding.foldio.core.domain.util.Result as DomainResult
import com.plcoding.foldio.upload.domain.UploadError
import com.plcoding.foldio.upload.domain.UploadProgress
import com.plcoding.foldio.upload.domain.UploadRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

/**
 * Background runner for chunked uploads. Constructed by WorkManager via
 * reflection — Koin dependencies are resolved with `KoinComponent.by inject()`
 * because [CoroutineWorker] requires a `(Context, WorkerParameters)`
 * constructor.
 *
 * Reads the master key from [WorkerMasterKeyProvider] (R5.2b Worker slot —
 * see ADR-011). A `null` key is a permanent failure: the user is logged out
 * or the device has not yet unlocked since boot, and retrying without a key
 * would spin forever.
 *
 * Maps [UploadError] to WorkManager's three-state result:
 *  - [UploadError.Network] → [Result.retry] (transient transport)
 *  - everything else (auth, ciphertext mismatch, malformed session) → [Result.failure]
 */
internal class UploadWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params), KoinComponent {

    private val workerMasterKeyProvider: WorkerMasterKeyProvider by inject()
    private val uploadRepository: UploadRepository by inject()
    private val pendingUploadDao: com.plcoding.foldio.upload.data.database.PendingUploadDao by inject()

    private var displayName: String = ""

    override suspend fun doWork(): Result = coroutineScope {
        val uploadId = inputData.getString(KEY_UPLOAD_ID)?.takeIf { it.isNotBlank() }
            ?: return@coroutineScope Result.failure()

        val masterKey = workerMasterKeyProvider.unwrapWorkerKey()
            ?: return@coroutineScope Result.failure()

        // ADR-025 — early-exit if this row was quarantined for user
        // conflict resolution. The Worker MUST NOT touch the temp blob
        // for these rows (Keep Mine / Save As New will re-upload from
        // it); a Result.success() drops the unique work entry so
        // WorkManager won't retry. The row stays in the DB until the
        // user resolves via ConflictRepository.
        val pending = pendingUploadDao.findById(uploadId)
        if (pending?.status ==
            com.plcoding.foldio.upload.data.database.PendingUploadEntity
                .STATUS_AWAITING_CONFLICT_RESOLUTION
        ) {
            return@coroutineScope Result.success()
        }

        // R5.2d fix-loop — resolve displayName at Worker start so the
        // notification can show the filename + percentage. Held in a
        // member so both publishProgress and createForegroundInfo can
        // read it without re-querying. The DAO row exists here because
        // the Worker hasn't yet called complete (which deletes the row
        // on success).
        displayName = pending?.displayName.orEmpty()

        trySetForeground(progress = 0, total = 0)

        // Mirror UploadRepository progress emissions into WorkManager's
        // setProgress so UI observers (getWorkInfosByTagFlow("upload")) and
        // the foreground notification both reflect live chunk progress.
        val progressJob = launch {
            uploadRepository.observeProgress(uploadId)
                .onEach { snapshot -> publishProgress(snapshot) }
                .collect()
        }

        try {
            when (val r = uploadRepository.resumeUpload(uploadId, masterKey)) {
                is DomainResult.Success -> Result.success()
                is DomainResult.Failure -> when (r.error) {
                    is UploadError.Network -> Result.retry()
                    // ChunkRetryExhausted means the chunk-loop's bounded
                    // retry (3 attempts) burned out — typical cause is a
                    // bandwidth-constrained tunnel (ngrok / mobile) where
                    // each PUT exceeds the per-request timeout. Hand back
                    // to WorkManager's exponential backoff (default 30s,
                    // doubling) — by the next attempt the network may
                    // have recovered, and the chunk loop will resume from
                    // pending_uploads.lastSuccessfulChunk (no wasted
                    // re-uploads of already-PUT chunks).
                    is UploadError.ChunkRetryExhausted -> Result.retry()
                    // W5a (ADR-017) — terminal, non-retryable failure
                    // (auth / ciphertext mismatch / malformed session). The
                    // `pending_uploads` row is RETAINED on terminal failure,
                    // so persist the mapped error code BEFORE returning
                    // `Result.failure()`: a row restored on the next cold
                    // start surfaces the real reason in the durable Sync
                    // feed (observeActivity) instead of a bare "Failed".
                    // Network / ChunkRetryExhausted take the retry branches
                    // above and intentionally persist no terminal code —
                    // they're still trying, not failed.
                    else -> {
                        pendingUploadDao.setLastErrorCode(uploadId, r.error.toErrorCode())
                        Result.failure()
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } finally {
            progressJob.cancel()
        }
    }

    private suspend fun publishProgress(snapshot: UploadProgress) {
        setProgress(
            workDataOf(
                KEY_PROGRESS_COMPLETED to snapshot.completedChunks,
                KEY_PROGRESS_TOTAL to snapshot.totalChunks,
            )
        )
        trySetForeground(snapshot.completedChunks, snapshot.totalChunks)
    }

    /**
     * ERR-007 + post-merge hardening: `setForeground` can throw across the
     * full notification + FGS lifecycle, especially on API 33+ and 34+:
     *
     *  - `SecurityException` — POST_NOTIFICATIONS denied (API 33+).
     *  - `IllegalStateException` — `ForegroundServiceStartNotAllowedException`
     *    on API 34+, or OEM ROMs blocking foreground-service starts.
     *  - `IllegalArgumentException` — `InvalidForegroundServiceTypeException`
     *    on API 34+ (targetSdk 36) when the FGS type doesn't match the
     *    manifest. Should never happen in production (the manifest is
     *    correct), but uncaught it crashes the whole app process — far
     *    worse than the upload silently failing.
     *
     * Plan §"Manual sad paths": notification-permission denial degrades to
     * a silent upload, not a failed one. The UI still sees the terminal
     * snackbar via the WorkInfo observer.
     */
    private suspend fun trySetForeground(progress: Int, total: Int) {
        try {
            setForeground(createForegroundInfo(progress = progress, total = total))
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

    private fun createForegroundInfo(progress: Int, total: Int): ForegroundInfo {
        ensureChannel()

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

        val title = if (displayName.isNotEmpty()) {
            "Uploading $displayName"
        } else {
            "Uploading…"
        }
        val builder = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_upload)
            .setContentTitle(title)
            .setContentText(progressLabel(progress, total))
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .apply {
                if (contentIntent != null) setContentIntent(contentIntent)
                if (total > 0) {
                    setProgress(total, progress, false)
                } else {
                    setProgress(0, 0, true)
                }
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

    private fun progressLabel(progress: Int, total: Int): String =
        if (total > 0) {
            val pct = ((progress.toFloat() / total.toFloat()) * 100f).toInt().coerceIn(0, 100)
            "$pct%"
        } else {
            "Preparing…"
        }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = ContextCompat.getSystemService(applicationContext, NotificationManager::class.java)
            ?: return
        if (nm.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Uploads",
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = "Progress for background file uploads"
            setShowBadge(false)
        }
        nm.createNotificationChannel(channel)
    }

    companion object {
        internal const val KEY_UPLOAD_ID = "uploadId"
        internal const val KEY_PROGRESS_COMPLETED = "completedChunks"
        internal const val KEY_PROGRESS_TOTAL = "totalChunks"
        internal const val TAG = "upload"

        // Prefix-tagged uploadId. WorkManager auto-adds the Worker class's
        // fully-qualified name as a tag (e.g. "com.plcoding.foldio.upload.
        // data.UploadWorker"), so filtering WorkInfo.tags with
        // "anything that isn't TAG" non-deterministically picked the FQN
        // tag whenever HashSet iteration landed on it first (R5.2d device
        // bug: one of four uploads silently failed to wire its row).
        // Recovering the uploadId via this explicit prefix is the only
        // shape that survives WorkManager auto-tagging and any future tag
        // that anyone adds.
        internal const val UPLOAD_ID_TAG_PREFIX = "uploadId:"

        internal const val CHANNEL_ID = "upload_progress"
        private const val NOTIFICATION_ID = 0xF01D10
    }
}
