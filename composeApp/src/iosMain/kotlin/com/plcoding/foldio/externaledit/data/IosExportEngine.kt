package com.plcoding.foldio.externaledit.data

import com.plcoding.foldio.core.database.DownloadDao
import com.plcoding.foldio.core.database.ExportJobDao
import com.plcoding.foldio.core.database.ExportJobEntity
import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import com.plcoding.foldio.core.domain.crypto.DecryptionException
import com.plcoding.foldio.core.domain.crypto.FileDecryptor
import com.plcoding.foldio.core.domain.crypto.MasterKey
import com.plcoding.foldio.core.domain.crypto.MasterKeyStore
import com.plcoding.foldio.core.domain.util.Result as DomainResult
import com.plcoding.foldio.core.logging.FoldioLogger
import com.plcoding.foldio.downloads.data.DownloadApiService
import com.plcoding.foldio.downloads.domain.DownloadCacheStore
import com.plcoding.foldio.downloads.domain.DownloadState
import com.plcoding.foldio.externaledit.domain.ExportJobState
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import platform.Foundation.NSApplicationSupportDirectory
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSSearchPathDirectory
import platform.Foundation.NSURL
import platform.Foundation.NSUserDomainMask
import platform.Foundation.NSUUID
import platform.posix.FILE
import platform.posix.SEEK_END
import platform.posix.SEEK_SET
import platform.posix.fclose
import platform.posix.fopen
import platform.posix.fread
import platform.posix.fseek
import platform.posix.ftell
import platform.posix.fwrite
import platform.posix.remove
import platform.posix.size_t
import kotlin.time.Clock

/**
 * Brain of the #298 background-URLSession Files-Downloads export. Owns the
 * durable [ExportJobEntity] state machine and the decrypt-and-write step; the
 * [IosExportUrlSession] delegate forwards raw URLSession callbacks here, the
 * [com.plcoding.foldio.downloads.data.IosBackgroundExportScheduler] starts new
 * exports through here, and the foreground resume scan ([resumeInterrupted])
 * drains rows the background relaunch couldn't finish.
 *
 * ## Why a single process-wide engine
 *
 * A background `NSURLSession` (configured `background(withIdentifier:)`) can
 * complete while the app is suspended / terminated and relaunch the app. The
 * relaunched process recreates the SAME-identifier session, whose delegate is
 * THIS engine — so the engine must be a process singleton with no caller-supplied
 * state (everything it needs comes from the durable row keyed by the OS task id).
 *
 * ## Decrypt happens here, not in the delegate
 *
 * The URLSession delegate's `didFinishDownloadingTo` MUST move the temp file
 * synchronously before it returns (the OS deletes the temp afterwards). Decrypt
 * is CPU-bound (AES-256-GCM, up to the 30s background-relaunch budget) and
 * suspendable, so the delegate only moves bytes + flips the row to
 * AWAITING_DECRYPT, then kicks [decryptAndFinish] on a background scope. If that
 * can't finish within the budget, the row stays AWAITING_DECRYPT and the next
 * foreground launch finishes it.
 *
 * ## Memory bound (#298 OOM fix, parity with DownloadExportWorker)
 *
 * Decrypt is streamed: [FileDecryptor.decryptStream] reads the staged cipher
 * file chunk-by-chunk and writes each plaintext chunk straight into the
 * Downloads sink, so a multi-GB export never allocates the whole ciphertext or
 * plaintext in RAM. The cache-hit path copies the cached `.bin` into the staged
 * cipher temp in chunks too — never a whole-buffer `DownloadCacheStore.read()`.
 *
 * ## Crypto
 *
 * Reuses [FileDecryptor.decryptStream] with the ADR-011 worker key from
 * [MasterKeyStore.unwrapWorkerKey] (the foreground vault is empty after process
 * death). No crypto is re-implemented. A null worker key (logged out) leaves the
 * row AWAITING_DECRYPT for a later authenticated foreground attempt rather than
 * failing it.
 *
 * NEVER logs plaintext — only sizes / names / states.
 */
@OptIn(ExperimentalForeignApi::class)
internal class IosExportEngine(
    private val exportJobDao: ExportJobDao,
    private val downloadDao: DownloadDao,
    private val downloadCacheStore: DownloadCacheStore,
    private val apiService: DownloadApiService,
    private val fileDecryptor: FileDecryptor,
    private val masterKeyStore: MasterKeyStore,
    private val downloadsFolderWriter: ExportPlaintextSink,
    private val notifier: ExportNotifications,
    private val urlSession: ExportTransfer,
    private val applicationScope: CoroutineScope,
    private val dispatchers: DispatcherProvider,
    private val logger: FoldioLogger,
) {

    // Injected process-lifetime ApplicationScope (cancellable, test-substitutable)
    // for decrypt work kicked off from the URLSession delegate, which is not a
    // coroutine context. Launches dispatch onto io explicitly.
    private val scope = applicationScope

    // Serialises decrypt-and-finish for a given job so a background-relaunch
    // attempt and a foreground resume scan can't both decrypt the same row.
    private val decryptLocks = mutableMapOf<String, Mutex>()
    private val locksGuard = Mutex()

    // ─────────────────────── enqueue (foreground) ───────────────────────────

    /**
     * Foreground entry point. Cache-hit → stage the cached ciphertext into the
     * export dir and decrypt directly (no network). Else resolve the presigned
     * URL + wrappedDek, persist an AWAITING_BYTES row, and start a background
     * download task whose finished bytes the delegate routes back to
     * [onBytesLanded].
     */
    suspend fun enqueueExport(
        fileId: String,
        versionId: String,
        displayName: String,
        mimeType: String,
    ) = withContext(dispatchers.io) {
        val jobId = NSUUID().UUIDString()

        // Cache hit: an already-pinned / downloaded file for this exact version
        // with a usable DEK — skip the network entirely, stage the cipher into
        // the export dir, and decrypt straight away.
        val cacheHit = cacheHit(fileId, versionId)
        if (cacheHit != null) {
            val (cachePath, wrappedDek) = cacheHit
            val cipherPath = stageCipherFromCache(jobId, cachePath)
            if (cipherPath == null) {
                logger.warn(tag = TAG, message = "export $jobId: cache stage failed — falling back to network")
            } else {
                exportJobDao.upsert(
                    newRow(
                        jobId, fileId, versionId, displayName, mimeType, wrappedDek,
                        urlSessionTaskId = NO_TASK,
                        cipherPath = cipherPath,
                        state = ExportJobState.AWAITING_DECRYPT,
                    ),
                )
                logger.info(tag = TAG, message = "export $jobId: cache hit → decrypt directly")
                decryptAndFinish(jobId)
                return@withContext
            }
        }

        // Network path: get the presigned URL + wrappedDek now (foreground —
        // bearer auth is live), persist the row, hand the bare URL to the
        // background URLSession to download out of process.
        val urlInfo = when (val r = apiService.getDownloadUrl(fileId, versionId)) {
            is DomainResult.Success -> r.data
            is DomainResult.Failure -> {
                logger.warn(
                    tag = TAG,
                    message = "export $jobId: getDownloadUrl failed (${r.error}) — not enqueued",
                )
                return@withContext
            }
        }
        exportJobDao.upsert(
            newRow(
                jobId, fileId, versionId, displayName, mimeType, urlInfo.wrappedDek,
                urlSessionTaskId = NO_TASK,
                cipherPath = null,
                state = ExportJobState.AWAITING_BYTES,
            ),
        )
        // Start the background download; record the OS-assigned task id so the
        // delegate can map the finished task back to this row after a relaunch.
        // Create the task to get its id, persist it, THEN resume — so a fast
        // finish can't fire onBytesLanded against a row still holding NO_TASK.
        val taskId = urlSession.createDownload(urlInfo.url)
        if (taskId == NO_TASK) {
            markFailed(jobId, displayName, "URLSESSION_REJECTED")
            return@withContext
        }
        exportJobDao.byJobId(jobId)?.let {
            exportJobDao.upsert(it.copy(urlSessionTaskId = taskId))
        }
        urlSession.resume(taskId)
        notifier.postProgress(jobId, displayName, percent = 0)
        logger.info(tag = TAG, message = "export $jobId: started background download task=$taskId")
    }

    // ─────────────────────── URLSession delegate callbacks ──────────────────

    /** Throttled progress → in-progress notification %. Best-effort, fire-and-forget. */
    fun onProgress(taskId: Long, written: Long, total: Long) {
        if (total <= 0L) return
        val percent = ((written.toFloat() / total.toFloat()) * 100f).toInt().coerceIn(0, 100)
        scope.launch(dispatchers.io) {
            val row = exportJobDao.byTaskId(taskId) ?: return@launch
            notifier.postProgress(row.jobId, row.displayName, percent)
        }
    }

    /**
     * The download finished. The delegate has ALREADY moved the temp into
     * [cipherPath] synchronously (the OS deletes the temp once the delegate
     * returns), so here we only persist AWAITING_DECRYPT and kick the decrypt.
     */
    fun onBytesLanded(taskId: Long, cipherPath: String) {
        scope.launch(dispatchers.io) {
            val row = exportJobDao.byTaskId(taskId)
            if (row == null) {
                logger.warn(tag = TAG, message = "export: no row for finished task=$taskId — orphan; cleaning cipher")
                removeFile(cipherPath)
                return@launch
            }
            exportJobDao.upsert(
                row.copy(cipherPath = cipherPath, state = ExportJobState.AWAITING_DECRYPT.name),
            )
            decryptAndFinish(row.jobId)
        }
    }

    /**
     * The download task ended in error. Recoverable interruptions (background
     * task cancelled by force-quit / connection lost) leave the AWAITING_BYTES
     * row for the foreground resume scan to re-enqueue; non-recoverable errors
     * mark the row FAILED.
     */
    fun onTransferError(taskId: Long, recoverable: Boolean, reason: String) {
        scope.launch(dispatchers.io) {
            val row = exportJobDao.byTaskId(taskId) ?: return@launch
            if (recoverable) {
                logger.info(
                    tag = TAG,
                    message = "export ${row.jobId}: transfer interrupted ($reason) — " +
                        "leaving AWAITING_BYTES for foreground resume",
                )
            } else {
                markFailed(row.jobId, row.displayName, reason)
            }
        }
    }

    // ─────────────────────── decrypt + write ────────────────────────────────

    /**
     * Stream-decrypts the staged ciphertext for [jobId] with the ADR-011 worker
     * key and streams the plaintext into `Documents/Downloads/`. Idempotent +
     * serialised per job. NEVER flips to DONE until the plaintext is fully
     * written. One wire chunk + its plaintext in RAM at a time.
     *
     *  - null worker key (logged out) → leave AWAITING_DECRYPT, retry next foreground.
     *  - decrypt integrity / write failure → FAILED.
     */
    suspend fun decryptAndFinish(jobId: String) {
        lockFor(jobId).withLock {
            val row = exportJobDao.byJobId(jobId) ?: return
            if (row.state != ExportJobState.AWAITING_DECRYPT.name) return
            val cipherPath = row.cipherPath
            if (cipherPath == null) {
                logger.warn(tag = TAG, message = "export $jobId: AWAITING_DECRYPT but no cipherPath — FAILED")
                markFailed(jobId, row.displayName, "MISSING_CIPHER")
                return
            }

            val masterKey: MasterKey = masterKeyStore.unwrapWorkerKey()
                ?: run {
                    // Logged out / pre-first-unlock — keep the row, retry later.
                    logger.info(
                        tag = TAG,
                        message = "export $jobId: no worker key yet — staying AWAITING_DECRYPT",
                    )
                    return
                }

            val cipherSize = fileSize(cipherPath)
            if (cipherSize == null) {
                logger.warn(tag = TAG, message = "export $jobId: cipher temp gone — FAILED")
                markFailed(jobId, row.displayName, "MISSING_CIPHER")
                return
            }

            // Open the staged cipher once; decryptStream pulls it front-to-back.
            val cipherFile: CPointer<FILE> = fopen(cipherPath, "rb")
                ?: run {
                    logger.warn(tag = TAG, message = "export $jobId: cipher temp unreadable — FAILED")
                    markFailed(jobId, row.displayName, "MISSING_CIPHER")
                    return
                }

            val finalPath: String? = try {
                downloadsFolderWriter.writeStreaming(row.displayName) { appendPlaintext ->
                    fileDecryptor.decryptStream(
                        fileId = row.fileId,
                        versionId = row.versionId,
                        wrappedDek = row.wrappedDek,
                        masterKey = masterKey,
                        cipherSize = cipherSize,
                        readFully = { buf, len -> readFully(cipherFile, buf, len) },
                        write = { buf, len -> appendPlaintext(buf, len) },
                    )
                }
            } catch (e: CancellationException) {
                fclose(cipherFile)
                throw e
            } catch (e: DecryptionException) {
                fclose(cipherFile)
                logger.warn(
                    tag = TAG,
                    message = "export $jobId: decrypt failed reason=${e.reason}",
                    throwable = e,
                )
                removeFile(cipherPath)
                markFailed(jobId, row.displayName, "DECRYPT_${e.reason.name}")
                return
            } catch (e: Exception) {
                fclose(cipherFile)
                logger.warn(tag = TAG, message = "export $jobId: write failed", throwable = e)
                removeFile(cipherPath)
                markFailed(jobId, row.displayName, "WRITE_FAILED")
                return
            }
            fclose(cipherFile)

            if (finalPath == null) {
                removeFile(cipherPath)
                markFailed(jobId, row.displayName, "WRITE_FAILED")
                return
            }

            // Plaintext fully on disk → DONE. Wipe the encrypted temp.
            removeFile(cipherPath)
            exportJobDao.upsert(row.copy(state = ExportJobState.DONE.name, cipherPath = null))
            notifier.postCompletion(jobId, row.displayName)
            logger.info(tag = TAG, message = "export $jobId: DONE → Documents/Downloads")
        }
    }

    // ─────────────────────── foreground resume scan ─────────────────────────

    /**
     * Called on app-active (foreground) to finish exports the background
     * relaunch couldn't:
     *  - AWAITING_DECRYPT → finish the decrypt + write now (full CPU budget).
     *  - AWAITING_BYTES   → the transfer was interrupted by a force-quit/restart
     *    (background URLSession does NOT survive a user kill); re-start the
     *    download task with a fresh presigned URL.
     * Also prunes terminal rows so the table stays small.
     */
    suspend fun resumeInterrupted() = withContext(dispatchers.io) {
        try {
            exportJobDao.deleteTerminal()
            val pending = exportJobDao.pending()
            if (pending.isEmpty()) return@withContext
            logger.info(tag = TAG, message = "export resume: ${pending.size} pending row(s)")
            for (row in pending) {
                when (row.state) {
                    ExportJobState.AWAITING_DECRYPT.name -> decryptAndFinish(row.jobId)
                    ExportJobState.AWAITING_BYTES.name -> reEnqueueBytes(row)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            logger.warn(tag = TAG, message = "export resume scan threw", throwable = e)
        }
    }

    /** Re-request a fresh presigned URL and restart the background download for [row]. */
    private suspend fun reEnqueueBytes(row: ExportJobEntity) {
        val urlInfo = when (val r = apiService.getDownloadUrl(row.fileId, row.versionId)) {
            is DomainResult.Success -> r.data
            is DomainResult.Failure -> {
                logger.warn(
                    tag = TAG,
                    message = "export resume ${row.jobId}: URL refresh failed (${r.error}) — retry next launch",
                )
                return
            }
        }
        val taskId = urlSession.createDownload(urlInfo.url)
        if (taskId == NO_TASK) {
            markFailed(row.jobId, row.displayName, "URLSESSION_REJECTED")
            return
        }
        // Persist the id before resume (race guard); wrappedDek may have rotated
        // server-side between attempts — refresh it too.
        exportJobDao.upsert(row.copy(urlSessionTaskId = taskId, wrappedDek = urlInfo.wrappedDek))
        urlSession.resume(taskId)
        logger.info(tag = TAG, message = "export resume ${row.jobId}: re-enqueued task=$taskId")
    }

    // ─────────────────────── helpers ────────────────────────────────────────

    /** The cached cipher `.bin` path + its wrappedDek for a COMPLETED pin of this
     *  exact version, or null if not cached. */
    private suspend fun cacheHit(fileId: String, versionId: String): Pair<String, String>? {
        val cacheRow = downloadDao.byFileId(fileId)
        if (cacheRow != null &&
            cacheRow.state == DownloadState.COMPLETED.name &&
            cacheRow.versionId == versionId &&
            cacheRow.wrappedDek.isNotEmpty()
        ) {
            // Deterministic cache layout (mirrors IosFileDownloadCacheStore).
            val path = cachePathFor(fileId, versionId)
            if (downloadCacheStore.size(fileId, versionId) != null &&
                NSFileManager.defaultManager.fileExistsAtPath(path)
            ) {
                return path to cacheRow.wrappedDek
            }
        }
        return null
    }

    private suspend fun markFailed(jobId: String, displayName: String, reason: String) {
        val row = exportJobDao.byJobId(jobId) ?: return
        row.cipherPath?.let { removeFile(it) }
        exportJobDao.upsert(row.copy(state = ExportJobState.FAILED.name, errorReason = reason, cipherPath = null))
        notifier.postFailure(jobId, displayName)
        logger.warn(tag = TAG, message = "export $jobId: FAILED ($reason)")
    }

    private fun newRow(
        jobId: String,
        fileId: String,
        versionId: String,
        displayName: String,
        mimeType: String,
        wrappedDek: String,
        urlSessionTaskId: Long,
        cipherPath: String?,
        state: ExportJobState,
    ) = ExportJobEntity(
        jobId = jobId,
        fileId = fileId,
        versionId = versionId,
        displayName = displayName,
        mimeType = mimeType,
        wrappedDek = wrappedDek,
        urlSessionTaskId = urlSessionTaskId,
        cipherPath = cipherPath,
        state = state.name,
        createdAt = Clock.System.now().toEpochMilliseconds(),
        errorReason = null,
    )

    /**
     * Copies the cached cipher `.bin` at [cachePath] into the export staging
     * dir as `<jobId>.bin`, streaming in [COPY_CHUNK] windows so a large cached
     * file never loads whole. Returns the staged path, or null on I/O failure
     * (caller falls back to the network path). The staged copy is safely
     * deletable after decrypt — the original cache file (user's offline pin) is
     * read-only here and left untouched.
     */
    private fun stageCipherFromCache(jobId: String, cachePath: String): String? {
        val dest = "${ensureCipherDir()}/$jobId.bin"
        val manager = NSFileManager.defaultManager
        manager.createFileAtPath(dest, contents = null, attributes = null)
        val src: CPointer<FILE> = fopen(cachePath, "rb") ?: return null
        val out: CPointer<FILE> = fopen(dest, "wb") ?: run { fclose(src); return null }
        val buf = ByteArray(COPY_CHUNK)
        return try {
            while (true) {
                val read = buf.usePinned { pinned ->
                    fread(pinned.addressOf(0), 1.convert<size_t>(), COPY_CHUNK.convert<size_t>(), src)
                }.toInt()
                if (read <= 0) break
                val wrote = buf.usePinned { pinned ->
                    fwrite(pinned.addressOf(0), 1.convert<size_t>(), read.convert<size_t>(), out)
                }.toInt()
                if (wrote != read) error("short cache-stage write: $wrote of $read")
            }
            dest
        } catch (e: Exception) {
            remove(dest)
            null.also { logger.warn(tag = TAG, message = "export $jobId: cache stage I/O failed", throwable = e) }
        } finally {
            fclose(src)
            fclose(out)
        }
    }

    private fun ensureCipherDir(): String {
        // ApplicationSupport, NOT Documents — Documents is surfaced to the Files
        // app by this app's UIFileSharingEnabled, and durable (unlike Caches) so
        // the ciphertext survives a force-quit between bytes-land and decrypt.
        val base = directoryPath(NSApplicationSupportDirectory)
        val dir = "$base/$CIPHER_DIR"
        val manager = NSFileManager.defaultManager
        if (!manager.fileExistsAtPath(dir)) {
            manager.createDirectoryAtPath(dir, withIntermediateDirectories = true, attributes = null, error = null)
        }
        // Encrypted temp must not sync to iCloud (it's transient ciphertext).
        NSURL.fileURLWithPath(dir)
            .setResourceValue(true, forKey = "NSURLIsExcludedFromBackupKey", error = null)
        return dir
    }

    /** Deterministic download-cache path — mirrors IosFileDownloadCacheStore's layout. */
    private fun cachePathFor(fileId: String, versionId: String): String {
        val docs = directoryPath(NSDocumentDirectory)
        return "$docs/$CACHE_DIR/${fileId}_$versionId.bin"
    }

    private fun directoryPath(directory: NSSearchPathDirectory): String {
        val url = NSFileManager.defaultManager.URLForDirectory(
            directory = directory,
            inDomain = NSUserDomainMask,
            appropriateForURL = null,
            create = false,
            error = null,
        )?.path
        return requireNotNull(url) { "iOS directory path unavailable for $directory" }
    }

    /** Byte length of the file at [path], or null if absent. */
    private fun fileSize(path: String): Long? {
        if (!NSFileManager.defaultManager.fileExistsAtPath(path)) return null
        val file = fopen(path, "rb") ?: return null
        try {
            fseek(file, 0L.convert(), SEEK_END)
            val length = ftell(file)
            return if (length < 0L) null else length
        } finally {
            fclose(file)
        }
    }

    /**
     * Fills EXACTLY [len] bytes of [buf] from [file] starting where the previous
     * read left off, looping `fread` if a single call returns short (the
     * decryptStream `readFully` contract). Throws if the stream is exhausted early.
     */
    private fun readFully(file: CPointer<FILE>, buf: ByteArray, len: Int) {
        var off = 0
        buf.usePinned { pinned ->
            while (off < len) {
                val n = fread(
                    pinned.addressOf(off),
                    1.convert<size_t>(),
                    (len - off).convert<size_t>(),
                    file,
                ).toInt()
                if (n <= 0) error("cipher stream exhausted: needed $len, got $off")
                off += n
            }
        }
    }

    private fun removeFile(path: String) {
        remove(path)
    }

    private suspend fun lockFor(jobId: String): Mutex = locksGuard.withLock {
        decryptLocks.getOrPut(jobId) { Mutex() }
    }

    private companion object {
        const val TAG = "ExportEngine"

        // Encrypted-temp dir under ApplicationSupport: not surfaced by the app's
        // file sharing (unlike Documents) and durable (unlike Caches) so a
        // force-quit between bytes-land and decrypt can't lose the ciphertext
        // (feedback_persistent_temp_store_for_workers).
        const val CIPHER_DIR = "export_cipher"

        // Persistent download cache dir — mirrors IosFileDownloadCacheStore.
        const val CACHE_DIR = "download_cipher_cache"

        // Cache-stage file-copy window. Bounds the cache-hit staging to one
        // window in RAM (the decrypt loop has its own per-wire-chunk bound).
        const val COPY_CHUNK = 64 * 1024

        // Sentinel "no URLSession task yet" id. Real task identifiers are ≥ 0.
        const val NO_TASK = -1L
    }
}
