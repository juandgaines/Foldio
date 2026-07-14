package com.plcoding.foldio.downloads.data

import com.plcoding.foldio.core.data.transfer.TransferNotifier
import com.plcoding.foldio.core.database.DownloadDao
import com.plcoding.foldio.core.database.DownloadEntity
import com.plcoding.foldio.core.domain.DiskSpaceProbe
import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import com.plcoding.foldio.core.domain.crypto.ChunkCipher
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.core.logging.FoldioLogger
import com.plcoding.foldio.core.logging.bgLog
import com.plcoding.foldio.downloads.domain.DownloadCacheStore
import com.plcoding.foldio.downloads.domain.DownloadState
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Brain of the offline-download background-URLSession transfer (PR2). Owns the durable `downloads`
 * state machine; [IosDownloadUrlSession] forwards its delegate callbacks here. Ciphertext at rest
 * (ADR-019) → NO crypto: completion is just `promotePartial` + a COMPLETED upsert. Process-wide
 * singleton, no caller state — a relaunched delegate finds everything on the row by `fileId`
 * (carried in the task's `taskDescription`; no `urlSessionTaskId` column / migration).
 */
@OptIn(ExperimentalForeignApi::class)
internal class IosDownloadEngine(
    private val downloadDao: DownloadDao,
    private val cacheStore: DownloadCacheStore,
    private val apiService: DownloadApiService,
    private val diskSpaceProbe: DiskSpaceProbe,
    private val urlSession: DownloadTransfer,
    // Terminal OS notification for a suspended-then-completed download (foreground-suppressed).
    private val notifier: TransferNotifier,
    private val applicationScope: CoroutineScope,
    private val dispatchers: DispatcherProvider,
    private val logger: FoldioLogger,
) {

    // Serialises per-file completion so duplicate delegate callbacks can't interleave
    // promote/upsert for the same fileId.
    private val locks = mutableMapOf<String, Mutex>()
    private val locksGuard = Mutex()

    // Serialises the resume scan so two concurrent invocations can't double-start a row (CRIT-002).
    private val resumeScanMutex = Mutex()

    // In-memory last-reported byte cursor per fileId for the progress throttle (WARN-006).
    private val lastReportedBytes = mutableMapOf<String, Long>()

    /**
     * Start the background download of [fileId]'s [versionId]. Resolves the presigned S3 URL in the
     * FOREGROUND (bearer live), persists a DOWNLOADING row with wrappedDek + total (so a relaunch
     * delegate has everything off the row), then creates + resumes the task. Gating is upstream.
     */
    suspend fun enqueueDownload(fileId: String, versionId: String) = withContext(dispatchers.io) {
        val row = downloadDao.byFileId(fileId) ?: return@withContext
        if (row.state == DownloadState.COMPLETED.name && row.localCiphertextPath != null) {
            return@withContext // already cached — idempotent
        }
        // CRIT-001 in-flight guard: a DOWNLOADING row has a live task — a re-tap self-heal must NOT
        // start a second (the resume scan resets to QUEUED to re-drive a force-quit orphan).
        if (row.state == DownloadState.DOWNLOADING.name) return@withContext
        val urlInfo = when (val r = apiService.getDownloadUrl(fileId, versionId)) {
            is Result.Success -> r.data
            is Result.Failure -> { // transient — leave QUEUED for the next wake to retry
                logger.warn(tag = TAG, message = "getDownloadUrl failed (${r.error}) for $fileId — will retry")
                return@withContext
            }
        }
        val expectedEnvelope =
            (urlInfo.chunkSize.toLong() + ChunkCipher.OVERHEAD_BYTES) * urlInfo.chunkCount
        if (diskSpaceProbe.availableBytes() < expectedEnvelope + DISK_HEADROOM_BYTES) {
            markFailed(row, "DISK_FULL")
            return@withContext
        }
        downloadDao.upsert( // DOWNLOADING + dek + total persisted BEFORE resume (relaunch reads the row)
            row.copy(
                state = DownloadState.DOWNLOADING.name,
                totalBytes = expectedEnvelope,
                wrappedDek = urlInfo.wrappedDek,
                errorReason = null,
            ),
        )
        val taskId = urlSession.createDownload(urlInfo.url, fileId, versionId)
        if (taskId == DownloadTransfer.NO_TASK) {
            markFailed(row, "URLSESSION_REJECTED")
            return@withContext
        }
        urlSession.resume(taskId)
        // Ongoing OS banner for a download started while backgrounded (e.g. from the BGTask wake);
        // foreground-suppressed inside the notifier. No live % — iOS gives no callbacks while suspended.
        notifier.postDownloadOngoing(fileId, row.displayName, 0f)
        logger.info(tag = TAG, message = "started background download task=$taskId for $fileId")
    }

    /**
     * Live progress → durable `bytesDownloaded` for the Sync feed bar. Throttled to a
     * [PROGRESS_UPDATE_BYTES] delta (mirrors Android/ADR-029) via an in-memory last-reported cursor,
     * so most `didWriteData` callbacks don't launch a DB write; and monotonic — an out-of-order
     * smaller `written` never overwrites a larger persisted value (WARN-006, no backward jump).
     */
    fun onProgress(key: String, written: Long, total: Long) {
        if (total <= 0L) return
        val fileId = key.substringBefore('|')
        val last = lastReportedBytes[fileId] ?: 0L
        if (written <= last) return // never backward
        if (written - last < PROGRESS_UPDATE_BYTES && written < total) return // throttle (always take the final)
        lastReportedBytes[fileId] = written
        applicationScope.launch(dispatchers.io) {
            val row = downloadDao.byFileId(fileId) ?: return@launch
            // Reflect live progress into the BGContinuedProcessingTask pill's cold-readable signal
            // (observer-only — the bytes are carried by nsurlsessiond, not by the pill).
            if (row.state == DownloadState.DOWNLOADING.name) {
                val fraction = written.toFloat() / total.toFloat()
                IosDownloadRunningProgressBus.emit(fileId, row.displayName, fraction)
                // Best-effort: if nsurlsessiond wakes the app in the background to deliver progress, refresh
                // the ongoing banner (with the now-known %). Foreground-suppressed inside the notifier.
                notifier.postDownloadOngoing(fileId, row.displayName, fraction)
            }
            if (row.state != DownloadState.DOWNLOADING.name || written <= row.bytesDownloaded) return@launch
            downloadDao.upsert(row.copy(bytesDownloaded = written.coerceAtMost(total), totalBytes = total))
        }
    }

    /** Download finished — the delegate already moved the temp into `.part`; promote → `.bin` and
     *  settle COMPLETED (dek persisted at enqueue; plaintext is produced lazily on access). */
    fun onBytesLanded(fileId: String, versionId: String) {
        applicationScope.launch(dispatchers.io) {
            lockFor(fileId).withLock {
                val row = downloadDao.byFileId(fileId) ?: run {
                    cacheStore.deletePartial(fileId, versionId) // orphan
                    return@withLock
                }
                if (row.state == DownloadState.COMPLETED.name && row.localCiphertextPath != null) {
                    return@withLock // idempotent (duplicate delegate / restart race)
                }
                val envelopeSize = cacheStore.partialSize(fileId, versionId)
                val handle = try {
                    cacheStore.promotePartial(fileId, versionId)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    logger.warn(tag = TAG, message = "promotePartial failed for $fileId", throwable = e)
                    markFailed(row, "PROMOTE_FAILED")
                    return@withLock
                }
                downloadDao.upsert(
                    row.copy(
                        state = DownloadState.COMPLETED.name,
                        bytesDownloaded = envelopeSize,
                        totalBytes = envelopeSize,
                        localCiphertextPath = handle,
                        sizeBytes = plaintextSizeFromEnvelope(envelopeSize),
                        errorReason = null,
                        partialPath = null,
                    ),
                )
                urlSession.clearResumeData(fileId) // done — drop any stale resume-data blob (CRIT-001)
                lastReportedBytes.remove(fileId)
                IosDownloadRunningProgressBus.clear(fileId) // settle the pill's active signal
                notifier.clearDownloadOngoing(fileId) // drop the ongoing banner; the "complete" banner supersedes it

                logger.info(tag = TAG, message = "download COMPLETED for $fileId ($envelopeSize bytes)")
                bgLog("download PROMOTED + COMPLETED fileId=$fileId ($envelopeSize bytes) -> notifying")
                // Terminal OS banner for a suspended-then-completed download; suppressed when foreground.
                notifier.notifyDownloadComplete(row.displayName)
            }
        }
    }

    /** Task ended in error: recoverable (force-quit / connection lost) leaves the row DOWNLOADING
     *  for the resume scan; non-recoverable marks FAILED. */
    fun onTransferError(fileId: String, recoverable: Boolean, reason: String) {
        applicationScope.launch(dispatchers.io) {
            val row = downloadDao.byFileId(fileId) ?: return@launch
            if (recoverable) {
                logger.info(tag = TAG, message = "transfer interrupted ($reason) for $fileId — leaving DOWNLOADING")
            } else {
                markFailed(row, reason)
            }
        }
    }

    /**
     * Drive pending rows a background wake or a force-quit left un-finished (app-active + the
     * download BGTask). Skips rows a live task still carries (activeKeys), then RESUMES-FROM-OFFSET
     * via the persisted resume-data blob where one exists, else a fresh restart. A force-quit-
     * orphaned DOWNLOADING row is reset to QUEUED first so the [enqueueDownload] in-flight guard
     * (CRIT-001) lets the restart through.
     *
     * CRIT-002: the whole scan runs under [resumeScanMutex] so two concurrent invocations (rapid
     * scenePhase flips, or scene + BGTask) can't both snapshot activeKeys before either creates its
     * task and double-start the same row — the second waits, then sees the now-live tasks and skips.
     */
    suspend fun resumeInterrupted() = withContext(dispatchers.io) {
        resumeScanMutex.withLock {
            try {
                val active = urlSession.activeKeys()
                downloadDao.observeAll().first()
                    .filter { it.state == DownloadState.DOWNLOADING.name || it.state == DownloadState.QUEUED.name }
                    .filter { DownloadTransfer.key(it.fileId, it.versionId) !in active }
                    .forEach { row ->
                        val resumedId = urlSession.resumeWithData(row.fileId, row.versionId)
                        if (resumedId != DownloadTransfer.NO_TASK) {
                            urlSession.resume(resumedId) // continue at the byte offset
                        } else {
                            if (row.state == DownloadState.DOWNLOADING.name) {
                                downloadDao.upsert(row.copy(state = DownloadState.QUEUED.name)) // let the guard re-drive
                            }
                            enqueueDownload(row.fileId, row.versionId) // no blob → fresh restart
                        }
                    }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                logger.warn(tag = TAG, message = "resume scan threw", throwable = e)
            }
        }
    }

    /**
     * Foreground return: clear the ongoing OS banner for every active download — the in-app Sync bar now
     * covers them. Called from the [resumeDownloads] scenePhase-active bridge. Cheap no-op when idle.
     */
    suspend fun clearOngoingNotifications() = withContext(dispatchers.io) {
        try {
            downloadDao.observeAll().first()
                .filter { it.state == DownloadState.DOWNLOADING.name || it.state == DownloadState.QUEUED.name }
                .forEach { notifier.clearDownloadOngoing(it.fileId) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            logger.warn(tag = TAG, message = "clearOngoingNotifications scan threw", throwable = e)
        }
    }

    /**
     * Foreground -> background transition (the INVERSE edge of [clearOngoingNotifications]): force ONE
     * ongoing OS banner post for every active (DOWNLOADING/QUEUED) download at the moment the app
     * backgrounds. This is the fix for "the ongoing notification never appears" on downloads: iOS gives
     * NO progress callbacks while the single background task runs suspended, and the only prior post
     * (in [enqueueDownload]) happened while foregrounded and was suppressed — so the banner would never
     * make its FIRST (alerting) lock-screen delivery. Cheap no-op when idle. Called from the
     * [postDownloadOngoingForBackground] scenePhase-background bridge.
     */
    suspend fun postOngoingForBackground() = withContext(dispatchers.io) {
        try {
            downloadDao.observeAll().first()
                .filter { it.state == DownloadState.DOWNLOADING.name || it.state == DownloadState.QUEUED.name }
                .forEach { row ->
                    val total = row.totalBytes ?: 0L
                    val fraction = if (total > 0L) (row.bytesDownloaded.toFloat() / total.toFloat()) else 0f
                    bgLog("notif ONGOING on-background post id=${row.fileId}")
                    notifier.postDownloadOngoing(row.fileId, row.displayName, fraction)
                }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            logger.warn(tag = TAG, message = "postOngoingForBackground scan threw", throwable = e)
        }
    }

    suspend fun cancelTransfer(fileId: String) = urlSession.cancel(fileId)

    suspend fun cancelAllTransfers() = urlSession.cancelAll()

    private suspend fun markFailed(row: DownloadEntity, reason: String) {
        cacheStore.deletePartial(row.fileId, row.versionId)
        urlSession.clearResumeData(row.fileId) // CRIT-001 — no stale blob survives a terminal failure
        lastReportedBytes.remove(row.fileId)
        IosDownloadRunningProgressBus.clear(row.fileId) // settle the pill's active signal
        notifier.clearDownloadOngoing(row.fileId) // drop the ongoing banner; the "failed" banner supersedes it
        downloadDao.upsert(
            row.copy(
                state = DownloadState.FAILED.name,
                errorReason = reason,
                localCiphertextPath = null,
                partialPath = null,
            ),
        )
        logger.warn(tag = TAG, message = "download FAILED ($reason) for ${row.fileId}")
        notifier.notifyDownloadFailed(row.displayName)
    }

    private suspend fun lockFor(fileId: String): Mutex = locksGuard.withLock {
        locks.getOrPut(fileId) { Mutex() }
    }

    private companion object {
        const val TAG = "IosDownloadEngine"

        /** Free-space headroom beyond the download's own size (matches DownloadRepositoryImpl). */
        const val DISK_HEADROOM_BYTES = 50L * 1024 * 1024

        /** Progress DB-write throttle — one row update per ~4 MiB (matches DownloadRepositoryImpl / ADR-029). */
        const val PROGRESS_UPDATE_BYTES = 4L * 1024 * 1024

        /** Plaintext byte count from the envelope size — same formula as DownloadRepositoryImpl. */
        fun plaintextSizeFromEnvelope(envelopeSize: Long): Long {
            if (envelopeSize <= 0L) return 0L
            val wireFull = (ChunkCipher.CHUNK_SIZE_BYTES + ChunkCipher.OVERHEAD_BYTES).toLong()
            val fullChunks = envelopeSize / wireFull
            val remainder = envelopeSize - fullChunks * wireFull
            val lastPlain = if (remainder > 0L) remainder - ChunkCipher.OVERHEAD_BYTES else 0L
            return fullChunks * ChunkCipher.CHUNK_SIZE_BYTES + lastPlain.coerceAtLeast(0L)
        }
    }
}
