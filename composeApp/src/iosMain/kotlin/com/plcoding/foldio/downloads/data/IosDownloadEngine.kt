package com.plcoding.foldio.downloads.data

import com.plcoding.foldio.core.database.DownloadDao
import com.plcoding.foldio.core.database.DownloadEntity
import com.plcoding.foldio.core.domain.DiskSpaceProbe
import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import com.plcoding.foldio.core.domain.crypto.ChunkCipher
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.core.logging.FoldioLogger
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
    private val applicationScope: CoroutineScope,
    private val dispatchers: DispatcherProvider,
    private val logger: FoldioLogger,
) {

    // Serialises per-file completion so duplicate delegate callbacks can't interleave
    // promote/upsert for the same fileId.
    private val locks = mutableMapOf<String, Mutex>()
    private val locksGuard = Mutex()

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
        logger.info(tag = TAG, message = "started background download task=$taskId for $fileId")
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
                logger.info(tag = TAG, message = "download COMPLETED for $fileId ($envelopeSize bytes)")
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

    /** Start QUEUED rows a background wake found un-started (enqueued while backgrounded). QUEUED
     *  only — a QUEUED row has no live task, so no double-start. DOWNLOADING recovery = follow-up PR. */
    suspend fun startQueued() = withContext(dispatchers.io) {
        try {
            downloadDao.observeAll().first()
                .filter { it.state == DownloadState.QUEUED.name }
                .forEach { enqueueDownload(it.fileId, it.versionId) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            logger.warn(tag = TAG, message = "startQueued scan threw", throwable = e)
        }
    }

    suspend fun cancelTransfer(fileId: String) = urlSession.cancel(fileId)

    suspend fun cancelAllTransfers() = urlSession.cancelAll()

    private suspend fun markFailed(row: DownloadEntity, reason: String) {
        cacheStore.deletePartial(row.fileId, row.versionId)
        downloadDao.upsert(
            row.copy(
                state = DownloadState.FAILED.name,
                errorReason = reason,
                localCiphertextPath = null,
                partialPath = null,
            ),
        )
        logger.warn(tag = TAG, message = "download FAILED ($reason) for ${row.fileId}")
    }

    private suspend fun lockFor(fileId: String): Mutex = locksGuard.withLock {
        locks.getOrPut(fileId) { Mutex() }
    }

    private companion object {
        const val TAG = "IosDownloadEngine"

        /** Free-space headroom beyond the download's own size (matches DownloadRepositoryImpl). */
        const val DISK_HEADROOM_BYTES = 50L * 1024 * 1024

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
