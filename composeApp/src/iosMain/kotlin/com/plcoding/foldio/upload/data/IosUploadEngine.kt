package com.plcoding.foldio.upload.data

import com.plcoding.foldio.core.data.transfer.TransferNotifier
import com.plcoding.foldio.core.database.PendingUploadDao
import com.plcoding.foldio.core.database.PendingUploadEntity
import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import com.plcoding.foldio.core.domain.crypto.ChunkCipher
import com.plcoding.foldio.core.domain.crypto.MasterKey
import com.plcoding.foldio.core.domain.crypto.sha256Hex
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.core.logging.FoldioLogger
import com.plcoding.foldio.upload.domain.UploadRunningProgress
import com.plcoding.foldio.upload.domain.UploadRepository
import com.plcoding.foldio.upload.domain.UploadTerminalEvent
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Brain of the upload chunk-transfer background-URLSession state machine (PR4a). Owns the durable
 * `pending_uploads` cursor; [IosUploadUrlSession] forwards its delegate callbacks here. Replaces the
 * in-process Ktor chunk `for` loop (which dies on suspend / process death).
 *
 * Chunks are strictly ordered (server 409 on wrong index): upload chunk N, wait for its delegate
 * 2xx, then enqueue N+1 — DELEGATE-DRIVEN, not an in-process loop. `lastSuccessfulChunk` is the
 * canonical cursor, durable across death; on a background relaunch the daemon delivers chunk N's
 * completion (via the ARCH-001 `handleEvents` bridge) → [onChunkCompleted] → N+1, so the chain
 * continues without the app being foregrounded. Per-`uploadId` [lockFor] stops a delegate relaunch
 * double-enqueuing.
 *
 * Once the LAST chunk is confirmed, finalize hands off to [UploadRepository.resumeUpload] — with
 * `lastSuccessfulChunk == chunkCount-1` its `streamResume` skips the loop and runs `finalize`
 * (`/uploads/{id}/complete` + the ADR-026 Phase-E promotion + conflict handling + row/temp cleanup),
 * so none of that is duplicated here; the engine only maps the terminal onto the same buses the
 * BGTask handler used ([IosUploadTerminalEventBus] / [IosUploadRunningProgressBus]).
 *
 * Auth (PR4b): the chunk `PUT` request is built by the swappable [ChunkRequestFactory] seam so the
 * engine never depends on concrete auth. A background 401 (token expired at daemon-send time) is NOT
 * refreshed in the delegate window — the row stays IN_FLIGHT and the next foreground [resumeInterrupted]
 * scan refreshes the token then re-enqueues from the durable cursor (§2.5 defer-to-foreground).
 */
@OptIn(ExperimentalForeignApi::class)
internal class IosUploadEngine(
    private val pendingUploadDao: PendingUploadDao,
    private val tempCipherStore: TempCipherStore,
    private val uploadRepository: UploadRepository,
    // ADR-011 Worker-slot key (`WorkerMasterKeyProvider.unwrapWorkerKey`), lambda-seamed for testability.
    private val unwrapWorkerKey: suspend () -> MasterKey?,
    private val uploadTransfer: UploadTransfer,
    private val chunkRequestFactory: ChunkRequestFactory,
    // Guards the delegate -> chunk-N+1 handoff so the app can't re-suspend before N+1 reaches nsurlsessiond.
    private val handoffCoordinator: UploadHandoffCoordinator,
    // Terminal OS notification for a suspended-then-completed upload (foreground-suppressed).
    private val notifier: TransferNotifier,
    // #145 Wi-Fi-only gate, evaluated at enqueue time (a background task freezes its config).
    private val isSyncAllowed: suspend () -> Boolean,
    private val applicationScope: CoroutineScope,
    private val dispatchers: DispatcherProvider,
    private val logger: FoldioLogger,
) {

    private val locks = mutableMapOf<String, Mutex>()
    private val locksGuard = Mutex()

    // Scratch chunk files (handles) awaiting deletion once their task settles, keyed by "uploadId|index".
    private val scratchHandles = mutableMapOf<String, String>()
    private val scratchGuard = Mutex()

    // Last-emitted overall fraction per uploadId, so didSendBodyData is throttled (not per-byte).
    private val lastFraction = mutableMapOf<String, Float>()

    /**
     * Foreground-start [uploadId]'s transfer by enqueuing the next needed chunk NOW (rate-limiter
     * delay 0) — never relying on a BGTask to *start* it. Also the resume-from-cursor entry (starts
     * at `lastSuccessfulChunk + 1`).
     */
    suspend fun enqueueUpload(uploadId: String) = withContext(dispatchers.io) {
        val row = pendingUploadDao.findById(uploadId) ?: return@withContext
        if (row.status != PendingUploadEntity.STATUS_IN_FLIGHT) return@withContext
        if (!isSyncAllowed()) {
            logger.info(tag = TAG, message = "Wi-Fi-only ON + metered — deferring upload $uploadId")
            return@withContext
        }
        lockFor(uploadId).withLock { enqueueChunk(row, row.lastSuccessfulChunk + 1) }
    }

    /**
     * Foreground / cold-start resume scan (§2.3). Refreshes the token ONCE up-front (the §2.5
     * foreground 401-recovery), then re-enqueues each IN_FLIGHT row from its durable
     * `lastSuccessfulChunk + 1`. Fire-and-forget; idempotent per [lockFor].
     */
    suspend fun resumeInterrupted() = withContext(dispatchers.io) {
        val rows = try {
            pendingUploadDao.findAllByStatus(PendingUploadEntity.STATUS_IN_FLIGHT)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            logger.warn(tag = TAG, message = "resume scan findAllByStatus threw", throwable = e)
            return@withContext
        }
        if (rows.isEmpty()) return@withContext
        if (!isSyncAllowed()) {
            logger.info(tag = TAG, message = "Wi-Fi-only ON + metered — deferring resume of ${rows.size} upload(s)")
            return@withContext
        }
        chunkRequestFactory.refreshCredentials() // §2.5 — re-send background-401'd chunks with a fresh bearer
        rows.forEach { row -> lockFor(row.uploadId).withLock { enqueueChunk(row, row.lastSuccessfulChunk + 1) } }
    }

    /** Chunk task finished with NO transport error; [httpStatus] is the backend's HTTP status. */
    fun onChunkCompleted(uploadId: String, chunkIndex: Int, httpStatus: Int?) {
        // Take the background-execution assertion + register the pending handoff SYNCHRONOUSLY here, on
        // the delegate thread, BEFORE launching — so the app can't re-suspend (and [onBackgroundEventsFinished]
        // can't release the URLSession completion handler) until chunk N+1's resume() has reached nsurlsessiond.
        val handoffToken = handoffCoordinator.begin("upload-chunk-handoff-$uploadId")
        applicationScope.launch(dispatchers.io) {
            try {
                deleteScratch(uploadId, chunkIndex)
                lockFor(uploadId).withLock {
                    val row = pendingUploadDao.findById(uploadId) ?: return@withLock
                    if (httpStatus != null && httpStatus in 200..299) {
                        pendingUploadDao.setLastSuccessfulChunk(uploadId, chunkIndex)
                        val next = chunkIndex + 1
                        if (next < row.chunkCount) {
                            enqueueChunk(row.copy(lastSuccessfulChunk = chunkIndex), next)
                        } else {
                            finalize(uploadId, row.displayName)
                        }
                    } else {
                        // Non-2xx (incl. 401 = token expired at daemon-send time). Leave IN_FLIGHT, do NOT
                        // advance; the next foreground [resumeInterrupted] refreshes the token + re-enqueues.
                        logger.warn(tag = TAG, message = "chunk $chunkIndex http=$httpStatus for $uploadId — leaving IN_FLIGHT")
                    }
                }
            } finally {
                // Handoff settled (N+1 resumed, finalized, or deferred) — release the assertion; when the
                // last handoff drains this flushes any deferred completion handler and lets iOS re-suspend.
                handoffCoordinator.end(handoffToken)
            }
        }
    }

    /** The upload background-URLSession delivered all queued events (app about to re-suspend). Release the
     *  Swift completion handler ONLY once any in-flight chunk handoff has resumed N+1 — else iOS re-suspends
     *  before N+1 reaches nsurlsessiond, stalling the upload until the next foreground resume. */
    fun onBackgroundEventsFinished(finish: () -> Unit) = handoffCoordinator.onFinishEvents(finish)

    /** Chunk task ended with a TRANSPORT error (no HTTP response). Leaves the row IN_FLIGHT. */
    fun onChunkFailed(uploadId: String, chunkIndex: Int, httpStatus: Int?, recoverable: Boolean) {
        applicationScope.launch(dispatchers.io) {
            deleteScratch(uploadId, chunkIndex)
            logger.info(tag = TAG, message = "chunk $chunkIndex transport-failed for $uploadId (recoverable=$recoverable)")
        }
    }

    /** didSendBodyData → throttled overall-fraction sample onto the running-progress bus. */
    fun onChunkProgress(uploadId: String, chunkIndex: Int, totalBytesSent: Long, totalBytesExpected: Long) {
        applicationScope.launch(dispatchers.io) {
            val row = pendingUploadDao.findById(uploadId) ?: return@launch
            if (row.chunkCount <= 0) return@launch
            val chunkFraction = (totalBytesSent.toFloat() / totalBytesExpected.toFloat()).coerceIn(0f, 1f)
            val overall = ((chunkIndex + chunkFraction) / row.chunkCount.toFloat()).coerceIn(0f, 1f)
            val prev = lastFraction[uploadId] ?: -1f
            if (overall < 1f && overall - prev < PROGRESS_STEP) return@launch // throttle to ≥2% moves
            lastFraction[uploadId] = overall
            IosUploadRunningProgressBus.emit(
                UploadRunningProgress(uploadId, row.displayName, overall, row.plaintextSize, row.parentId),
            )
        }
    }

    suspend fun cancelTransfer(uploadId: String) = uploadTransfer.cancel(uploadId)

    suspend fun cancelAllTransfers() = uploadTransfer.cancelAll()

    // ---------- internals ----------

    /** Materialize chunk [index] as its own file (mandatory `uploadTask(fromFile:)`), build the authed
     *  request, then create + resume the background task. Must run under [lockFor]. */
    private suspend fun enqueueChunk(row: PendingUploadEntity, index: Int) {
        if (index >= row.chunkCount) {
            finalize(row.uploadId, row.displayName)
            return
        }
        val uploadId = row.uploadId
        val chunkSize = row.chunkSize.toLong()
        val offset = index.toLong() * (chunkSize + ChunkCipher.OVERHEAD_BYTES)
        val length = if (index == row.chunkCount - 1) {
            (row.plaintextSize - index.toLong() * chunkSize).toInt() + ChunkCipher.OVERHEAD_BYTES
        } else {
            row.chunkSize + ChunkCipher.OVERHEAD_BYTES
        }
        val bytes = try {
            tempCipherStore.read(row.temporaryCipherFilePath, offset, length)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            logger.warn(tag = TAG, message = "read chunk $index failed for $uploadId — leaving IN_FLIGHT", throwable = e)
            return
        }
        val checksum = sha256Hex(bytes)
        // Write the slice to its own backup-excluded file under NSDocumentDirectory (reuses
        // IosFileTempCipherStore's persistence) so the daemon can point a fromFile task at it.
        val scratchHandle = tempCipherStore.allocate("$uploadId.chunk$index")
        tempCipherStore.append(scratchHandle, bytes)
        rememberScratch(uploadId, index, scratchHandle)

        val request = chunkRequestFactory.requestFor(uploadId, index, checksum)
        if (request == null) {
            deleteScratch(uploadId, index) // no bearer (logged out) — leave IN_FLIGHT
            return
        }
        val taskId = uploadTransfer.createUpload(request, scratchHandle.removePrefix("file://"), uploadId, index)
        if (taskId == UploadTransfer.NO_TASK) {
            deleteScratch(uploadId, index)
            logger.warn(tag = TAG, message = "URLSession rejected chunk $index for $uploadId")
            return
        }
        uploadTransfer.resume(taskId)
        logger.info(tag = TAG, message = "enqueued chunk $index/${row.chunkCount} for $uploadId (task=$taskId)")
    }

    /** All chunks server-side — reuse [UploadRepository.resumeUpload] for `/complete` + Phase-E
     *  promotion + terminal mapping, then bridge the terminal onto the buses. Must run under [lockFor]. */
    private suspend fun finalize(uploadId: String, displayName: String) {
        val masterKey = unwrapWorkerKey()
        if (masterKey == null) {
            logger.info(tag = TAG, message = "worker key absent — deferring finalize of $uploadId")
            return
        }
        val outcome = try {
            uploadRepository.resumeUpload(uploadId, masterKey)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            logger.warn(tag = TAG, message = "finalize threw for $uploadId — leaving for retry", throwable = e)
            return
        }
        lastFraction.remove(uploadId)
        IosUploadRunningProgressBus.clearActive()
        when (outcome) {
            is Result.Success -> {
                IosUploadTerminalEventBus.emit(UploadTerminalEvent.Completed(uploadId, displayName))
                // Terminal OS banner for a suspended-then-completed upload; suppressed when foreground
                // (the in-app snackbar off the terminal bus already shows it).
                notifier.notifyUploadComplete(displayName)
            }
            is Result.Failure -> {
                // Persist the mapped code before the terminal so a surviving Failed row shows the real
                // reason in the durable feed (success deletes the row; only a Failure keeps it).
                try {
                    pendingUploadDao.setLastErrorCode(uploadId, outcome.error.toErrorCode())
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    logger.warn(tag = TAG, message = "setLastErrorCode failed for $uploadId", throwable = e)
                }
                IosUploadTerminalEventBus.emit(UploadTerminalEvent.Failed(uploadId, displayName, outcome.error))
                notifier.notifyUploadFailed(displayName)
            }
        }
    }

    private suspend fun rememberScratch(uploadId: String, index: Int, handle: String) =
        scratchGuard.withLock { scratchHandles[UploadTransfer.key(uploadId, index)] = handle }

    private suspend fun deleteScratch(uploadId: String, index: Int) {
        val handle = scratchGuard.withLock { scratchHandles.remove(UploadTransfer.key(uploadId, index)) } ?: return
        runCatching { tempCipherStore.delete(handle) }
    }

    private suspend fun lockFor(uploadId: String): Mutex = locksGuard.withLock { locks.getOrPut(uploadId) { Mutex() } }

    private companion object {
        const val TAG = "IosUploadEngine"
        const val PROGRESS_STEP = 0.02f
    }
}
