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
import com.plcoding.foldio.core.data.paging.DataErrorException
import com.plcoding.foldio.core.database.DownloadDao
import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import com.plcoding.foldio.core.domain.crypto.DecryptionException
import com.plcoding.foldio.core.domain.crypto.FileDecryptor
import com.plcoding.foldio.core.domain.crypto.LocalDekSealer
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.Result as DomainResult
import com.plcoding.foldio.core.logging.FoldioLogger
import com.plcoding.foldio.downloads.domain.DownloadState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.withContext
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID

/**
 * Foreground Worker that exports a decrypted file copy to the device's public
 * `Download/Foldio/` folder (#298). Replaces the in-process copy that used to
 * run on the ViewModel scope inside `AndroidExternalEditor.download` — this
 * survives backgrounding / app-kill, shows a progress + completion notification,
 * and reuses the persistent download cache when the file is already on disk.
 *
 * ## Memory bound (#298 OOM fix)
 *
 * The export is streamed end-to-end so RAM stays bounded to ~one wire chunk
 * regardless of file size — a ~105 MB file no longer allocates a 105 MB
 * ciphertext `ByteArray` (the old `fetchCiphertext` whole-body read) plus a
 * 105 MB plaintext `ByteArray` (the old whole-buffer `decrypt`). Instead:
 *
 *  1. The ciphertext is materialised to a temp cipher FILE under
 *     `filesDir/export_cipher/<uuid>.bin` — either copied from the persistent
 *     download cache file (cache hit) or streamed from S3 in 64 KiB windows
 *     ([DownloadApiService.fetchCiphertextRangeStreaming], never the whole-body
 *     [DownloadApiService.fetchCiphertext]).
 *  2. [FileDecryptor.decryptStream] reads that cipher file chunk-by-chunk and
 *     writes each decrypted plaintext chunk straight into the MediaStore
 *     Downloads `OutputStream`. Only one chunk is ever in memory.
 *
 * The temp cipher file is always deleted in a `finally`; the plaintext only
 * ever lands in the MediaStore destination.
 *
 * Constructed by WorkManager via reflection — Koin dependencies are resolved
 * with `KoinComponent.by inject()` because [CoroutineWorker] requires a
 * `(Context, WorkerParameters)` constructor.
 *
 * Decrypts with the DEK sealed in [KEY_LOCAL_DEK] (ADR-038), opened via
 * [LocalDekSealer] just before the decrypt; the fetched `wrappedDek` is ignored and
 * the master key is never needed. A missing or unopenable `localDek` (work queued
 * before the upgrade, or logout cleared the device key) is a terminal failure.
 *
 * This is a TRANSIENT export — it never writes a `downloads` pin row, so no
 * Offline-list entry is created. The only durable artifact is the plaintext file
 * the user sees in Downloads.
 */
internal class DownloadExportWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params), KoinComponent {

    private val sealer: LocalDekSealer by inject()
    private val apiService: DownloadApiService by inject()
    private val fileDecryptor: FileDecryptor by inject()
    private val downloadDao: DownloadDao by inject()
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

        // Work queued before ADR-038 carries no localDek; retrying can't help.
        val localDek = inputData.getString(KEY_LOCAL_DEK)?.takeIf { it.isNotBlank() }
            ?: run {
                logger.warn(tag = TAG, message = "export: no localDek in work data for $fileId")
                postTerminalFailure()
                return Result.failure()
            }

        // Indeterminate foreground notification — switches to a determinate bar
        // as fetched/written bytes flow below.
        trySetForeground(written = 0L, total = 0L, complete = false, completedDisplayName = null)

        return withContext(dispatchers.io) {
            // The temp cipher file materialised by a streaming fetch (null on a
            // cache hit — the cache file is the source and must NOT be deleted).
            var tempCipher: File? = null
            // The pending MediaStore entry — abandoned on any failure path.
            var destination: Uri? = null
            try {
                // Resolve the cipher SOURCE without loading it whole: a cache
                // file path (no re-fetch), else a streaming fetch to a temp file.
                val source = when (val r = resolveCipherSource(fileId, versionId)) {
                    is DomainResult.Success -> r.data
                    is DomainResult.Failure ->
                        return@withContext if (r.error.isTransient()) {
                            Result.retry()
                        } else {
                            postTerminalFailure()
                            Result.failure()
                        }
                }
                tempCipher = source.tempFile

                // Opened only after the fetch so a logout meanwhile (sealer cleared)
                // still fails. The PENDING Downloads entry is created after this too,
                // so a fetch or key failure never leaves an orphan pending row.
                val dek = sealer.open(localDek)
                    ?: run {
                        logger.warn(tag = TAG, message = "export: localDek unopenable for $fileId")
                        postTerminalFailure()
                        return@withContext Result.failure()
                    }
                try {
                    destination = downloadsFolderWriter
                        .newDownloadDestination(displayNameOrFallback(), mimeType)
                        ?: run {
                            logger.warn(
                                tag = TAG,
                                message = "export: could not create Downloads destination for $fileId",
                            )
                            postTerminalFailure()
                            return@withContext Result.failure()
                        }

                    // Stream-decrypt the cipher file straight into the MediaStore
                    // output — one chunk in RAM at a time. Never log plaintext.
                    streamDecryptToDestination(
                        fileId = fileId,
                        versionId = versionId,
                        cipherFile = source.file,
                        destination = destination,
                        dek = dek,
                    )
                } finally {
                    dek.fill(0)
                }
                downloadsFolderWriter.finalizePending(destination)
                logger.info(
                    tag = TAG,
                    message = "export: saved $fileId → Downloads (mime=$mimeType, " +
                        "cipherSize=${source.file.length()})",
                )
                postCompletion()
                Result.success()
            } catch (e: CancellationException) {
                destination?.let { downloadsFolderWriter.abandon(it) }
                throw e
            } catch (e: DecryptionException) {
                destination?.let { downloadsFolderWriter.abandon(it) }
                logger.warn(
                    tag = TAG,
                    message = "export: decrypt failed reason=${e.reason} for $fileId",
                    throwable = e,
                )
                postTerminalFailure()
                Result.failure()
            } catch (e: Exception) {
                destination?.let { downloadsFolderWriter.abandon(it) }
                logger.warn(
                    tag = TAG,
                    message = "export: write failed for $fileId → $destination",
                    throwable = e,
                )
                postTerminalFailure()
                Result.failure()
            } finally {
                // Always remove the temp cipher file (plaintext only ever lives
                // in the MediaStore entry). NonCancellable so cleanup completes
                // even on a WorkManager stop. A cache-hit source has no temp file.
                tempCipher?.let { f ->
                    withContext(NonCancellable) { f.delete() }
                }
            }
        }
    }

    /**
     * Stream-decrypts [cipherFile] into the pending Downloads [destination] via
     * [FileDecryptor.decryptStream] — at most one wire chunk + its plaintext in
     * memory. The cipher `InputStream` feeds `readFully`; the MediaStore
     * `OutputStream` is the plaintext sink. Drives the determinate notification
     * off plaintext bytes written, throttled. Never logs the bytes.
     */
    private suspend fun streamDecryptToDestination(
        fileId: String,
        versionId: String,
        cipherFile: File,
        destination: Uri,
        dek: ByteArray,
    ) {
        val cipherSize = cipherFile.length()
        val input: InputStream = cipherFile.inputStream()
        val output: OutputStream = applicationContext.contentResolver.openOutputStream(destination)
            ?: error("openOutputStream returned null for $destination")
        // Plaintext total ≈ cipherSize minus per-chunk overhead; close enough for
        // a progress bar (the decrypt loop knows the exact size internally).
        var written = 0L
        var lastNotifiedPct = -1
        input.use { cipherIn ->
            output.use { plaintextOut ->
                fileDecryptor.decryptStream(
                    fileId = fileId,
                    versionId = versionId,
                    dek = dek,
                    cipherSize = cipherSize,
                    readFully = { buf, len ->
                        // Fill EXACTLY len bytes, looping the stream if a single
                        // read returns short (the decryptStream contract).
                        var off = 0
                        while (off < len) {
                            val n = cipherIn.read(buf, off, len - off)
                            if (n < 0) error("cipher stream exhausted: needed $len, got $off")
                            off += n
                        }
                    },
                    write = { buf, len ->
                        plaintextOut.write(buf, 0, len)
                        written += len
                        // Throttle to whole-percent changes against cipherSize so
                        // the bar advances without a setForeground per chunk.
                        val pct = if (cipherSize > 0L) {
                            ((written.toFloat() / cipherSize.toFloat()) * 100f).toInt().coerceIn(0, 100)
                        } else {
                            0
                        }
                        if (pct != lastNotifiedPct) {
                            lastNotifiedPct = pct
                            trySetForeground(
                                written = written,
                                total = cipherSize,
                                complete = false,
                                completedDisplayName = null,
                            )
                        }
                    },
                )
                plaintextOut.flush()
            }
        }
    }

    /** A cipher source: a [file] to read and the [tempFile] to delete afterwards
     *  (null when [file] is the persistent cache file). */
    private class CipherSource(
        val file: File,
        val tempFile: File?,
    )

    /**
     * Resolves the cipher SOURCE as a FILE — never as a whole `ByteArray`.
     *
     * Cache hit: a COMPLETED pin for this exact version with a usable DEK AND
     * the persistent cache `.bin` actually on disk. The worker reads that file
     * directly (it lives in the same package as [AndroidFileDownloadCacheStore],
     * so the deterministic path is reconstructed here without inflating the
     * envelope through `DownloadCacheStore.read(): ByteArray` — which would OOM
     * on a big file). The cache file is read-only here and must not be deleted.
     *
     * Cache miss: stream the presigned S3 URL to a temp cipher file (deleted by
     * the caller's `finally`), honouring the one-shot URL-refresh-on-expiry.
     */
    private suspend fun resolveCipherSource(
        fileId: String,
        versionId: String,
    ): DomainResult<CipherSource, DataError> {
        val row = downloadDao.byFileId(fileId)
        if (row != null &&
            row.state == DownloadState.COMPLETED.name &&
            row.versionId == versionId &&
            row.wrappedDek.isNotEmpty()
        ) {
            val cacheFile = cacheFileFor(fileId, versionId)
            if (cacheFile.exists() && cacheFile.length() > 0L) {
                logger.info(tag = TAG, message = "export: cache hit for $fileId/$versionId")
                return DomainResult.Success(
                    CipherSource(file = cacheFile, tempFile = null),
                )
            }
        }
        return fetchToTempFile(fileId, versionId)
    }

    /**
     * Streams the ciphertext from the presigned S3 URL into a temp cipher file
     * under `filesDir/export_cipher/<uuid>.bin`, re-requesting the URL ONCE if
     * the first fetch reports it expired (FORBIDDEN / NOT_FOUND) — the 15-min
     * TTL can lapse before the fetch starts. Uses the resumable ranged stream
     * (`startByte = 0`) the pin [DownloadWorker] uses so bytes are appended in
     * 64 KiB windows, never buffered whole. On failure the partial temp file is
     * deleted before returning so it isn't mistaken for a complete cipher.
     */
    private suspend fun fetchToTempFile(
        fileId: String,
        versionId: String,
    ): DomainResult<CipherSource, DataError> {
        val temp = newTempCipherFile()

        suspend fun attempt(url: String): DomainResult<Unit, DataError> {
            // Truncate any prior partial before this attempt's bytes land.
            if (temp.exists()) temp.delete()
            return try {
                temp.outputStream().use { out ->
                    apiService.fetchCiphertextRangeStreaming(url, startByte = 0).collect { event ->
                        currentCoroutineContext().ensureActive()
                        when (event) {
                            is RangeEvent.Header -> {
                                // A 200/full-restart Header truncates the .bin; here
                                // we're already writing from offset 0 so nothing to do.
                                val totalLength = event.totalLength
                                if (totalLength != null) {
                                    trySetForeground(
                                        written = 0L,
                                        total = totalLength,
                                        complete = false,
                                        completedDisplayName = null,
                                    )
                                }
                            }
                            is RangeEvent.Chunk -> {
                                out.write(event.bytes)
                                trySetForeground(
                                    written = temp.length(),
                                    total = 0L,
                                    complete = false,
                                    completedDisplayName = null,
                                )
                            }
                        }
                    }
                }
                DomainResult.Success(Unit)
            } catch (e: CancellationException) {
                throw e
            } catch (e: DataErrorException) {
                DomainResult.Failure(e.dataError)
            } catch (e: Exception) {
                // Mid-stream socket drop etc. — treat as a transient transport error
                // so WorkManager retries; the temp file is wiped below.
                logger.warn(tag = TAG, message = "export: fetch stream failed for $fileId", throwable = e)
                DomainResult.Failure(DataError.Remote.REQUEST_TIMEOUT)
            }
        }

        val firstUrl = when (val r = apiService.getDownloadUrl(fileId, versionId)) {
            is DomainResult.Success -> r.data
            is DomainResult.Failure -> { temp.delete(); return DomainResult.Failure(r.error) }
        }
        when (val r = attempt(firstUrl.url)) {
            is DomainResult.Success ->
                return DomainResult.Success(
                    CipherSource(file = temp, tempFile = temp),
                )
            is DomainResult.Failure -> {
                val expired = r.error == DataError.Remote.FORBIDDEN ||
                    r.error == DataError.Remote.NOT_FOUND
                if (!expired) { temp.delete(); return DomainResult.Failure(r.error) }
                // Fall through to one URL re-request + retry.
            }
        }
        val freshUrl = when (val r = apiService.getDownloadUrl(fileId, versionId)) {
            is DomainResult.Success -> r.data
            is DomainResult.Failure -> { temp.delete(); return DomainResult.Failure(r.error) }
        }
        return when (val r = attempt(freshUrl.url)) {
            is DomainResult.Success ->
                DomainResult.Success(
                    CipherSource(file = temp, tempFile = temp),
                )
            is DomainResult.Failure -> { temp.delete(); DomainResult.Failure(r.error) }
        }
    }

    /** Deterministic path of the persistent download cache `.bin` for this key —
     *  mirrors [AndroidFileDownloadCacheStore]'s layout (same package). */
    private fun cacheFileFor(fileId: String, versionId: String): File =
        File(File(applicationContext.filesDir, CACHE_DIR_NAME), cacheFileName(fileId, versionId))

    /** A fresh temp cipher file under `filesDir/export_cipher/` (persistent, not
     *  cacheDir, so the OS can't reclaim it mid-fetch). */
    private fun newTempCipherFile(): File {
        val dir = File(applicationContext.filesDir, TEMP_DIR_NAME)
        if (!dir.exists()) dir.mkdirs()
        return File(dir, "${UUID.randomUUID()}.bin")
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

        // ADR-038: the DEK sealed under the device key by the foreground scheduler.
        internal const val KEY_LOCAL_DEK = "localDek"
        internal const val TAG = "export"

        private const val WILDCARD_MIME = "*/*"

        // Temp cipher staging dir — filesDir (persistent), NOT cacheDir, so the
        // OS can't reclaim it mid-fetch. Each export uses a fresh <uuid>.bin
        // deleted in doWork's finally. That finally can't survive hard process
        // death, so ExportCipherSweeper reaps what's orphaned.
        private const val TEMP_DIR_NAME = AndroidExportCipherStore.DIR_NAME

        private const val CACHE_DIR_NAME = AndroidFileDownloadCacheStore.DIR_NAME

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
