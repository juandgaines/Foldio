package com.plcoding.foldio.downloads.data

import android.app.DownloadManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import com.plcoding.foldio.core.database.DownloadDao
import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import com.plcoding.foldio.core.domain.crypto.DecryptionException
import com.plcoding.foldio.core.domain.crypto.FileDecryptor
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.Result as DomainResult
import com.plcoding.foldio.core.logging.FoldioLogger
import com.plcoding.foldio.downloads.domain.DownloadCacheStore
import com.plcoding.foldio.downloads.domain.DownloadState
import com.plcoding.foldio.externaledit.domain.DownloadsFolderWriter
import com.plcoding.foldio.upload.data.WorkerMasterKeyProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

/**
 * Foreground Worker that exports a decrypted file copy to the device's public
 * `Download/Foldio/` folder (#298). Replaces the in-process copy that used to
 * run on the ViewModel scope inside `AndroidExternalEditor.download` — this
 * survives backgrounding / app-kill, shows a progress + completion notification,
 * and reuses the persistent download cache when the file is already on disk.
 *
 * Constructed by WorkManager via reflection — Koin dependencies are resolved
 * with `KoinComponent.by inject()` because [CoroutineWorker] requires a
 * `(Context, WorkerParameters)` constructor.
 *
 * Reads the master key from [WorkerMasterKeyProvider] (ADR-011 Worker slot — the
 * foreground [com.plcoding.foldio.core.domain.crypto.MasterKeyVault] is empty in
 * a Worker after process death). A `null` key is a permanent failure: the user
 * is logged out or the device has not unlocked since boot.
 *
 * This is a TRANSIENT export — it never writes a `downloads` pin row, so no
 * Offline-list entry is created. The only durable artifact is the plaintext file
 * the user sees in Downloads.
 */
internal class DownloadExportWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params), KoinComponent {

    private val workerMasterKeyProvider: WorkerMasterKeyProvider by inject()
    private val apiService: DownloadApiService by inject()
    private val fileDecryptor: FileDecryptor by inject()
    private val downloadDao: DownloadDao by inject()
    private val downloadCacheStore: DownloadCacheStore by inject()
    private val downloadsFolderWriter: DownloadsFolderWriter by inject()
    private val dispatchers: DispatcherProvider by inject()
    private val logger: FoldioLogger by inject()

    private var displayName: String = ""

    override suspend fun doWork(): Result {
        val fileId = inputData.getString(KEY_FILE_ID)?.takeIf { it.isNotBlank() }
            ?: return Result.failure()
        val versionId = inputData.getString(KEY_VERSION_ID)?.takeIf { it.isNotBlank() }
            ?: return Result.failure()
        displayName = inputData.getString(KEY_DISPLAY_NAME).orEmpty()
        val mimeType = inputData.getString(KEY_MIME_TYPE)
            ?.takeIf { it.isNotBlank() } ?: WILDCARD_MIME

        // null key ⇒ logged out / pre-first-unlock ⇒ permanent failure. No
        // notification spam: retrying without a key would never succeed.
        val masterKey = workerMasterKeyProvider.unwrapWorkerKey()
            ?: run {
                logger.warn(
                    tag = TAG,
                    message = "export: no worker master key (logged out?) for $fileId",
                )
                return Result.failure()
            }

        // Indeterminate foreground notification — a whole-file decrypt has no
        // fine-grained progress; the determinate switch happens during the
        // OutputStream write below (bytesWritten / total).
        trySetForeground(written = 0L, total = 0L, complete = false, completedDisplayName = null)

        // Resolve ciphertext + wrappedDek: prefer the persistent download cache
        // (an already-pinned / downloaded file isn't re-fetched), else fetch
        // from the server with the one-shot URL-refresh-on-expiry pattern.
        val envelope = when (val r = resolveEnvelope(fileId, versionId)) {
            is DomainResult.Success -> r.data
            is DomainResult.Failure ->
                return if (r.error.isTransient()) {
                    Result.retry()
                } else {
                    postTerminalFailure()
                    Result.failure()
                }
        }

        // Create a PENDING Downloads entry (no picker). Null = MediaStore insert
        // failed → terminal failure.
        val destination: Uri = downloadsFolderWriter
            .newDownloadDestination(displayNameOrFallback(), mimeType)
            ?: run {
                logger.warn(
                    tag = TAG,
                    message = "export: could not create Downloads destination for $fileId",
                )
                postTerminalFailure()
                return Result.failure()
            }

        return withContext(dispatchers.io) {
            try {
                // Decrypt with the worker key (the foreground vault is empty
                // here). Never log plaintext.
                val plaintext = fileDecryptor.decrypt(
                    fileId = fileId,
                    versionId = versionId,
                    wrappedDek = envelope.wrappedDek,
                    ciphertext = envelope.ciphertext,
                    masterKey = masterKey,
                )
                writePlaintext(destination, plaintext)
                downloadsFolderWriter.finalizePending(destination)
                logger.info(
                    tag = TAG,
                    message = "export: saved $fileId → Downloads (mime=$mimeType, " +
                        "plaintext=${plaintext.size})",
                )
                postCompletion()
                Result.success()
            } catch (e: CancellationException) {
                downloadsFolderWriter.abandon(destination)
                throw e
            } catch (e: DecryptionException) {
                downloadsFolderWriter.abandon(destination)
                logger.warn(
                    tag = TAG,
                    message = "export: decrypt failed reason=${e.reason} for $fileId",
                    throwable = e,
                )
                postTerminalFailure()
                Result.failure()
            } catch (e: Exception) {
                downloadsFolderWriter.abandon(destination)
                logger.warn(
                    tag = TAG,
                    message = "export: write failed for $fileId → $destination",
                    throwable = e,
                )
                postTerminalFailure()
                Result.failure()
            }
        }
    }

    /**
     * Streams [plaintext] into the pending Downloads [destination], updating the
     * foreground notification to a determinate bar as bytes flow. Never logs the
     * bytes.
     */
    private suspend fun writePlaintext(
        destination: Uri,
        plaintext: ByteArray,
    ) {
        val output = applicationContext.contentResolver.openOutputStream(destination)
            ?: error("openOutputStream returned null for $destination")
        output.use { writer ->
            val total = plaintext.size.toLong()
            var written = 0
            while (written < plaintext.size) {
                val end = minOf(written + WRITE_BUFFER_SIZE, plaintext.size)
                writer.write(plaintext, written, end - written)
                written = end
                trySetForeground(
                    written = written.toLong(),
                    total = total,
                    complete = false,
                    completedDisplayName = null,
                )
            }
            writer.flush()
        }
    }

    /** Ciphertext envelope + its per-version wrapped DEK. */
    private data class Envelope(val ciphertext: ByteArray, val wrappedDek: String)

    private suspend fun resolveEnvelope(
        fileId: String,
        versionId: String,
    ): DomainResult<Envelope, DataError> {
        // Cache hit: a COMPLETED pin for this exact version with a usable DEK.
        val row = downloadDao.byFileId(fileId)
        if (row != null &&
            row.state == DownloadState.COMPLETED.name &&
            row.versionId == versionId &&
            row.wrappedDek.isNotEmpty()
        ) {
            val cached = downloadCacheStore.read(fileId, versionId)
            if (cached != null) {
                logger.info(tag = TAG, message = "export: cache hit for $fileId/$versionId")
                return DomainResult.Success(Envelope(cached, row.wrappedDek))
            }
        }
        return fetchWithUrlRefresh(fileId, versionId)
    }

    /**
     * Fetches the ciphertext from the presigned S3 URL, re-requesting the URL
     * ONCE if the first fetch reports it expired (FORBIDDEN / NOT_FOUND) — the
     * 15-min TTL can lapse before the fetch starts. Mirrors
     * [DefaultFileContentResolver.fetchWithUrlRefresh].
     */
    private suspend fun fetchWithUrlRefresh(
        fileId: String,
        versionId: String,
    ): DomainResult<Envelope, DataError> {
        val firstUrl = when (val r = apiService.getDownloadUrl(fileId, versionId)) {
            is DomainResult.Success -> r.data
            is DomainResult.Failure -> return DomainResult.Failure(r.error)
        }
        when (val r = apiService.fetchCiphertext(firstUrl.url)) {
            is DomainResult.Success ->
                return DomainResult.Success(Envelope(r.data, firstUrl.wrappedDek))
            is DomainResult.Failure -> {
                val expired = r.error == DataError.Remote.FORBIDDEN ||
                    r.error == DataError.Remote.NOT_FOUND
                if (!expired) return DomainResult.Failure(r.error)
                // Fall through to one re-request + retry.
            }
        }
        val freshUrl = when (val r = apiService.getDownloadUrl(fileId, versionId)) {
            is DomainResult.Success -> r.data
            is DomainResult.Failure -> return DomainResult.Failure(r.error)
        }
        return when (val r = apiService.fetchCiphertext(freshUrl.url)) {
            is DomainResult.Success -> DomainResult.Success(Envelope(r.data, freshUrl.wrappedDek))
            is DomainResult.Failure -> DomainResult.Failure(r.error)
        }
    }

    /**
     * Transient transport errors → [Result.retry] (WorkManager exponential
     * backoff). Everything else (auth, not-found, malformed) → terminal failure.
     * Same mapping as [DownloadWorker].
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

    private fun displayNameOrFallback(): String =
        displayName.takeIf { it.isNotEmpty() } ?: "file"

    /**
     * ERR-007 + post-merge hardening: `setForeground` can throw across the
     * notification + FGS lifecycle on API 33+ / 34+. Degrade to a silent export
     * rather than crashing the host process. Same defensive shape as
     * [com.plcoding.foldio.upload.data.UploadWorker] / [DownloadWorker]:
     *
     *  - `SecurityException` — POST_NOTIFICATIONS denied (API 33+).
     *  - `IllegalStateException` — `ForegroundServiceStartNotAllowedException`
     *    on API 34+, or OEM ROMs blocking foreground-service starts.
     *  - `IllegalArgumentException` — `InvalidForegroundServiceTypeException`
     *    on API 34+ (targetSdk 36) when the FGS type doesn't match the manifest.
     */
    private suspend fun trySetForeground(
        written: Long,
        total: Long,
        complete: Boolean,
        completedDisplayName: String?,
    ) {
        try {
            setForeground(
                createForegroundInfo(written, total, complete, completedDisplayName),
            )
        } catch (e: CancellationException) {
            throw e
        } catch (_: SecurityException) {
            // POST_NOTIFICATIONS denied — continue silently.
        } catch (_: IllegalStateException) {
            // API 34+ ForegroundServiceStartNotAllowedException / OEM block.
        } catch (_: IllegalArgumentException) {
            // API 34+ InvalidForegroundServiceTypeException — never crash.
        }
    }

    private fun createForegroundInfo(
        written: Long,
        total: Long,
        complete: Boolean,
        completedDisplayName: String?,
    ): ForegroundInfo {
        ensureChannel()
        val builder = if (complete) completionNotification(completedDisplayName)
        else progressNotification(written, total)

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

    private fun progressNotification(written: Long, total: Long): NotificationCompat.Builder {
        val name = displayNameOrFallback()
        val pct = if (total > 0L) {
            ((written.toFloat() / total.toFloat()) * 100f).toInt().coerceIn(0, 100)
        } else {
            0
        }
        return NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("Downloading $name…")
            .setContentText(if (total > 0L) "$pct%" else "Saving to Downloads")
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .apply {
                if (total > 0L) setProgress(100, pct, false) else setProgress(0, 0, true)
            }
    }

    private fun completionNotification(name: String?): NotificationCompat.Builder {
        // Tap opens the system Downloads UI so the user lands on the saved file.
        val viewDownloads = Intent(DownloadManager.ACTION_VIEW_DOWNLOADS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val contentIntent = PendingIntent.getActivity(
            applicationContext,
            0,
            viewDownloads,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val label = name?.takeIf { it.isNotEmpty() } ?: "file"
        return NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle("Saved to Downloads")
            .setContentText("Saved $label to Downloads")
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setOngoing(false)
            .setContentIntent(contentIntent)
    }

    /**
     * Post the terminal "Saved to Downloads" notification as an INDEPENDENT
     * notification, NOT a foreground promotion. WorkManager cancels the
     * foreground notification ([NOTIFICATION_ID]) the instant [doWork] returns
     * success, so a completion shown via `setForeground` would vanish
     * immediately — invisible on a fast export. A distinct id survives the
     * foreground-service teardown (same shape as [postTerminalFailure]).
     * Best-effort.
     */
    private fun postCompletion() {
        ensureChannel()
        val nm = ContextCompat.getSystemService(applicationContext, NotificationManager::class.java)
            ?: return
        try {
            nm.notify(COMPLETION_NOTIFICATION_ID, completionNotification(displayName).build())
        } catch (_: SecurityException) {
            // POST_NOTIFICATIONS denied — the VM ack already informed the user.
        }
    }

    /**
     * Post a one-off failure notification (not a foreground promotion — the
     * Worker is about to return failure, so it must not stay ongoing). Best-effort.
     */
    private fun postTerminalFailure() {
        ensureChannel()
        val nm = ContextCompat.getSystemService(applicationContext, NotificationManager::class.java)
            ?: return
        val name = displayNameOrFallback()
        val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_notify_error)
            .setContentTitle("Download failed")
            .setContentText("Couldn't save $name to Downloads")
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setOngoing(false)
            .build()
        try {
            nm.notify(FAILURE_NOTIFICATION_ID, notification)
        } catch (_: SecurityException) {
            // POST_NOTIFICATIONS denied — the failure surfaces via the VM ack
            // instead. Never crash the host process over a notification.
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
            description = "Progress for files saved to your Downloads folder"
            setShowBadge(false)
        }
        nm.createNotificationChannel(channel)
    }

    companion object {
        internal const val KEY_FILE_ID = "fileId"
        internal const val KEY_VERSION_ID = "versionId"
        internal const val KEY_DISPLAY_NAME = "displayName"
        internal const val KEY_MIME_TYPE = "mimeType"
        internal const val TAG = "export"

        private const val WILDCARD_MIME = "*/*"
        private const val WRITE_BUFFER_SIZE = 64 * 1024

        // Distinct channel from upload ("upload_progress") / download
        // ("download_progress") so users control the export notification
        // independently.
        internal const val CHANNEL_ID = "export_progress"

        // Distinct from upload (0xF01D10) / download (0xF01D20).
        private const val NOTIFICATION_ID = 0xF01D30
        private const val FAILURE_NOTIFICATION_ID = 0xF01D31

        // Independent of the foreground [NOTIFICATION_ID] so the terminal "Saved"
        // notification survives WorkManager tearing down the foreground service
        // on success.
        private const val COMPLETION_NOTIFICATION_ID = 0xF01D32
    }
}
