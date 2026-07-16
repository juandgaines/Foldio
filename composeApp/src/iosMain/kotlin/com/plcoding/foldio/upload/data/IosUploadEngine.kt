package com.plcoding.foldio.upload.data

import com.plcoding.foldio.core.data.transfer.TransferNotifier
import com.plcoding.foldio.core.database.PendingUploadDao
import com.plcoding.foldio.core.database.PendingUploadEntity
import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import com.plcoding.foldio.core.domain.crypto.ChunkCipher
import com.plcoding.foldio.core.domain.crypto.sha256Hex
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.core.logging.FoldioLogger
import com.plcoding.foldio.core.logging.bgLog
import com.plcoding.foldio.sync.data.WifiOnlySyncGate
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
 * continues without the app being foregrounded.
 *
 * SINGLE-FLIGHT (double-chain fix): a foreground return fires [resumeInterrupted], and the initial
 * user tap fires [enqueueUpload]; both re-enqueue from the durable cursor. Without a guard, a
 * foreground event DURING a live delegate-driven chain spawned a SECOND concurrent producer for the
 * same `uploadId` — two chains marching 0,1,2… in lockstep, each chunk PUT twice (server 409
 * WRONG_CHUNK_INDEX on the duplicate). The per-`uploadId` [lockFor] only serialises a single enqueue;
 * it does NOT stop two whole chains coexisting (between chunk N's completion and N+1's enqueue the
 * lock is free, so a resume slips in and starts its own chain). [activeChains] is the fix: exactly ONE
 * chain per `uploadId` may be reserved at a time. A chain is reserved when it STARTS ([enqueueUpload]
 * / [resumeInterrupted]) and released only when it TERMINATES (finalize) or STALLS (non-2xx left
 * IN_FLIGHT / transport error / no bearer). A foreground event while a chain is reserved is a NO-OP; a
 * cold relaunch has no in-memory chain, so [resumeInterrupted] starts exactly one from the cursor.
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
    // ADR-011 Worker-slot key source (prefers the hardware slot, falls back to the unlocked vault).
    private val workerMasterKeyProvider: WorkerMasterKeyProvider,
    private val uploadTransfer: UploadTransfer,
    private val chunkRequestFactory: ChunkRequestFactory,
    // Guards the delegate -> chunk-N+1 handoff so the app can't re-suspend before N+1 reaches nsurlsessiond.
    private val handoffCoordinator: UploadHandoffCoordinator,
    // Terminal OS notification for a suspended-then-completed upload (foreground-suppressed).
    private val notifier: TransferNotifier,
    // #145 Wi-Fi-only gate; reads the DataStore-backed preference reactively at enqueue time
    // (a background task freezes its config, so the current value must be read per enqueue).
    private val wifiOnlySyncGate: WifiOnlySyncGate,
    private val applicationScope: CoroutineScope,
    private val dispatchers: DispatcherProvider,
    private val logger: FoldioLogger,
) {

    private val locks = mutableMapOf<String, Mutex>()
    private val locksGuard = Mutex()

    // Single-flight: uploadIds with a chain currently running in THIS process. Reserved at chain
    // start, released at chain terminate/stall. A resume for a reserved id is skipped (no 2nd chain).
    private val activeChains = mutableSetOf<String>()
    private val chainsGuard = Mutex()

    // Scratch chunk files (handles) awaiting deletion once their task settles, keyed by "uploadId|index".
    private val scratchHandles = mutableMapOf<String, String>()
    private val scratchGuard = Mutex()

    // Last-emitted overall fraction per uploadId, so didSendBodyData is throttled (not per-byte).
    private val lastFraction = mutableMapOf<String, Float>()

    /**
     * Foreground-start [uploadId]'s transfer by enqueuing the next needed chunk NOW (rate-limiter
     * delay 0) — never relying on a BGTask to *start* it. Also the resume-from-cursor entry (starts
     * at `lastSuccessfulChunk + 1`). Single-flight: NO-OP if a chain is already reserved for [uploadId].
     */
    suspend fun enqueueUpload(uploadId: String) = withContext(dispatchers.io) {
        val row = pendingUploadDao.findById(uploadId) ?: return@withContext
        if (row.status != PendingUploadEntity.STATUS_IN_FLIGHT) return@withContext
        if (!wifiOnlySyncGate.isSyncAllowed()) {
            logger.info(tag = TAG, message = "Wi-Fi-only ON + metered — deferring upload $uploadId")
            return@withContext
        }
        if (!tryStartChain(uploadId)) {
            bgLog("enqueueUpload: uploadId=$uploadId SKIPPED (chain active)")
            return@withContext
        }
        bgLog("enqueueUpload: uploadId=$uploadId STARTING (no active chain)")
        driveChainStart(uploadId, row)
    }

    /**
     * Foreground / cold-start resume scan (§2.3). Single-flight: reserves a chain for each IN_FLIGHT
     * row that has NO chain running in this process, SKIPS any row whose chain is already live (the
     * double-chain fix — a foreground return during a live chain must NOT spawn a second producer).
     * Refreshes the token ONCE up-front (the §2.5 foreground 401-recovery) only when there is at least
     * one row to (re)start — so a foreground where everything is already running triggers no refresh.
     * Fire-and-forget; idempotent.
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
        if (!wifiOnlySyncGate.isSyncAllowed()) {
            logger.info(tag = TAG, message = "Wi-Fi-only ON + metered — deferring resume of ${rows.size} upload(s)")
            return@withContext
        }
        val toStart = mutableListOf<PendingUploadEntity>()
        for (row in rows) {
            if (tryStartChain(row.uploadId)) {
                bgLog("resumeUploads: uploadId=${row.uploadId} STARTING (no active chain)")
                toStart += row
            } else {
                bgLog("resumeUploads: uploadId=${row.uploadId} SKIPPED (chain active)")
            }
        }
        // No refresh when every row already has a live chain — avoids the auth/refresh storm on every
        // foreground while an upload is running (refresh is only needed for a chain we're about to start).
        if (toStart.isEmpty()) return@withContext
        chunkRequestFactory.refreshCredentials() // §2.5 — re-send background-401'd chunks with a fresh bearer
        toStart.forEach { row -> driveChainStart(row.uploadId, row) }
    }

    /**
     * Foreground return: clear the ongoing OS banner for every still-IN_FLIGHT upload — the in-app
     * progress bar now covers them, so a lingering "Uploading… 45%" banner would be stale. Called from
     * the [resumeUploads] scenePhase-active bridge. Cheap no-op when nothing is in flight.
     */
    suspend fun clearOngoingNotifications() = withContext(dispatchers.io) {
        val rows = try {
            pendingUploadDao.findAllByStatus(PendingUploadEntity.STATUS_IN_FLIGHT)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            logger.warn(tag = TAG, message = "clearOngoingNotifications scan threw", throwable = e)
            return@withContext
        }
        rows.forEach { notifier.clearUploadOngoing(it.uploadId) }
    }

    /**
     * Foreground -> background transition (the INVERSE edge of [clearOngoingNotifications]): force ONE
     * ongoing OS banner post for every still-IN_FLIGHT upload at the moment the app backgrounds. This is
     * the fix for "the ongoing notification never appears": per-chunk `didSendBodyData` callbacks don't
     * fire while the app is suspended, so without this the banner would never make its FIRST (alerting)
     * lock-screen delivery. Uses the last sampled fraction so the body reads a real percent. Cheap no-op
     * when nothing is in flight. Called from the [postUploadOngoingForBackground] scenePhase-background bridge.
     */
    suspend fun postOngoingForBackground() = withContext(dispatchers.io) {
        val rows = try {
            pendingUploadDao.findAllByStatus(PendingUploadEntity.STATUS_IN_FLIGHT)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            logger.warn(tag = TAG, message = "postOngoingForBackground scan threw", throwable = e)
            return@withContext
        }
        rows.forEach { row ->
            val fraction = lastFraction[row.uploadId]?.coerceIn(0f, 1f) ?: 0f
            bgLog("notif ONGOING on-background post id=${row.uploadId}")
            notifier.postUploadProgress(row.uploadId, row.displayName, fraction)
        }
    }

    /** Chunk task finished with NO transport error; [httpStatus] is the backend's HTTP status. */
    fun onChunkCompleted(uploadId: String, chunkIndex: Int, httpStatus: Int?) {
        // Take the background-execution assertion + register the pending handoff SYNCHRONOUSLY here, on
        // the delegate thread, BEFORE launching — so the app can't re-suspend (and [onBackgroundEventsFinished]
        // can't release the URLSession completion handler) until chunk N+1's resume() has reached nsurlsessiond.
        val handoffToken = handoffCoordinator.begin("upload-chunk-handoff-$uploadId")
        applicationScope.launch(dispatchers.io) {
            var chainAlive = false
            try {
                // Cold-relaunch guard: a jetsam kill mid-upload → iOS relaunches into background → Koin
                // rebuilds a FRESH engine (empty [activeChains]) → the daemon delivers this completion here.
                // Reserve the slot BEFORE driving N+1 so a concurrent foreground [resumeInterrupted] for the
                // same id becomes a NO-OP instead of spawning a second producer from the stale cursor.
                reserveChain(uploadId)
                deleteScratch(uploadId, chunkIndex)
                chainAlive = lockFor(uploadId).withLock {
                    val row = pendingUploadDao.findById(uploadId) ?: return@withLock false
                    // 2xx = normal accept. 409 = server already has this chunk (a pre-fix duplicate task, or a
                    // retried-after-timeout chunk the server already stored) — reconcile the cursor forward and
                    // keep marching instead of stalling IN_FLIGHT (which used to strand the upload on a dup 409).
                    val accepted = httpStatus != null && (httpStatus in 200..299 || httpStatus == 409)
                    if (accepted) {
                        // maxOf guards against a 409 for an already-passed index regressing the durable cursor.
                        val cursor = maxOf(chunkIndex, row.lastSuccessfulChunk)
                        if (cursor != row.lastSuccessfulChunk) pendingUploadDao.setLastSuccessfulChunk(uploadId, cursor)
                        val next = cursor + 1
                        if (next < row.chunkCount) {
                            enqueueChunk(row.copy(lastSuccessfulChunk = cursor), next) // Boolean: task outstanding?
                        } else {
                            finalize(uploadId, row.displayName)
                            false // terminal — chain done, release the single-flight slot
                        }
                    } else {
                        // Non-2xx (incl. 401 = token expired at daemon-send time). Leave IN_FLIGHT, do NOT
                        // advance; releasing the slot lets the next foreground [resumeInterrupted] refresh the
                        // token + restart exactly one chain from the durable cursor.
                        logger.warn(tag = TAG, message = "chunk $chunkIndex http=$httpStatus for $uploadId — leaving IN_FLIGHT")
                        false
                    }
                }
            } finally {
                if (!chainAlive) endChain(uploadId) // chain terminated or stalled — free the slot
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

    /** Chunk task ended with a TRANSPORT error (no HTTP response). Leaves the row IN_FLIGHT + frees the
     *  single-flight slot so the next foreground [resumeInterrupted] restarts exactly one chain. */
    fun onChunkFailed(uploadId: String, chunkIndex: Int, httpStatus: Int?, recoverable: Boolean) {
        applicationScope.launch(dispatchers.io) {
            // Same cold-relaunch guard as [onChunkCompleted]: reserve idempotently before releasing so a
            // concurrent [resumeInterrupted] can't slip a second chain in during this window; the endChain
            // below then frees the slot as before, leaving the row IN_FLIGHT for the next foreground restart.
            reserveChain(uploadId)
            deleteScratch(uploadId, chunkIndex)
            endChain(uploadId) // chain stalled on a transport error — let a later resume restart it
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
            // Ongoing OS banner (in-place, per-chunk %) — compensates for the weak pill on non-Dynamic-
            // Island hardware. Foreground-suppressed + %-throttled inside the notifier.
            notifier.postUploadProgress(uploadId, row.displayName, overall)
        }
    }

    suspend fun cancelTransfer(uploadId: String) {
        endChain(uploadId) // a cancelled chain must free its slot so it isn't wrongly re-skipped
        notifier.clearUploadOngoing(uploadId) // no stale "Uploading…" banner for a cancelled transfer
        uploadTransfer.cancel(uploadId)
    }

    suspend fun cancelAllTransfers() {
        clearAllChains()
        uploadTransfer.cancelAll()
    }

    // ---------- internals ----------

    /** Start the reserved chain for [uploadId] at its durable cursor, releasing the single-flight slot
     *  again if the first enqueue can't put a task in flight (stall) or immediately finalises. */
    private suspend fun driveChainStart(uploadId: String, row: PendingUploadEntity) {
        var alive = false
        try {
            alive = lockFor(uploadId).withLock { enqueueChunk(row, row.lastSuccessfulChunk + 1) }
        } finally {
            if (!alive) endChain(uploadId)
        }
    }

    /** Materialize chunk [index] as its own file (mandatory `uploadTask(fromFile:)`), build the authed
     *  request, then create + resume the background task. Must run under [lockFor]. Returns `true` when a
     *  task is now outstanding (chain alive → keep the slot), `false` on finalize or any stall (release). */
    private suspend fun enqueueChunk(row: PendingUploadEntity, index: Int): Boolean {
        if (index >= row.chunkCount) {
            finalize(row.uploadId, row.displayName)
            return false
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
            return false
        }
        val checksum = sha256Hex(bytes)
        // Write the slice to its own backup-excluded file under Application Support (reuses
        // IosFileTempCipherStore's persistence) so the daemon can point a fromFile task at it.
        val scratchHandle = tempCipherStore.allocate(scratchName(uploadId, index))
        tempCipherStore.append(scratchHandle, bytes)
        rememberScratch(uploadId, index, scratchHandle)

        val request = chunkRequestFactory.requestFor(uploadId, index, checksum)
        if (request == null) {
            deleteScratch(uploadId, index) // no bearer (logged out) — leave IN_FLIGHT
            return false
        }
        val taskId = uploadTransfer.createUpload(request, scratchHandle.removePrefix("file://"), uploadId, index)
        if (taskId == UploadTransfer.NO_TASK) {
            deleteScratch(uploadId, index)
            logger.warn(tag = TAG, message = "URLSession rejected chunk $index for $uploadId")
            return false
        }
        uploadTransfer.resume(taskId)
        logger.info(tag = TAG, message = "enqueued chunk $index/${row.chunkCount} for $uploadId (task=$taskId)")
        return true
    }

    /** All chunks server-side — reuse [UploadRepository.resumeUpload] for `/complete` + Phase-E
     *  promotion + terminal mapping, then bridge the terminal onto the buses. Must run under [lockFor]. */
    private suspend fun finalize(uploadId: String, displayName: String) {
        val masterKey = workerMasterKeyProvider.unwrapWorkerKey()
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
        // Drop the ongoing progress banner; the terminal complete/failed banner (below) supersedes it.
        notifier.clearUploadOngoing(uploadId)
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

    /** Idempotently reserve the single-flight slot on a DELEGATE-DRIVEN continuation ([onChunkCompleted] /
     *  [onChunkFailed]). After a cold background relaunch iOS delivers the delegate callback to a fresh
     *  engine whose [activeChains] is empty; reserving here makes a concurrent [resumeInterrupted] for the
     *  same id a NO-OP. A Set add is naturally idempotent, so [endChain] still releases the slot exactly once. */
    private suspend fun reserveChain(uploadId: String) = chainsGuard.withLock {
        if (activeChains.add(uploadId)) bgLog("chain RESERVED slot (delegate relaunch) uploadId=$uploadId")
    }

    /** Reserve the single-flight slot for [uploadId]. Returns `false` if a chain is already running. */
    private suspend fun tryStartChain(uploadId: String): Boolean = chainsGuard.withLock {
        if (uploadId in activeChains) {
            false
        } else {
            activeChains += uploadId
            bgLog("chain RESERVED slot uploadId=$uploadId")
            true
        }
    }

    /** Release the single-flight slot for [uploadId] (idempotent). */
    private suspend fun endChain(uploadId: String) = chainsGuard.withLock {
        if (activeChains.remove(uploadId)) bgLog("chain RELEASED slot uploadId=$uploadId")
    }

    private suspend fun clearAllChains() = chainsGuard.withLock {
        if (activeChains.isNotEmpty()) {
            activeChains.clear()
            bgLog("chain RELEASED all slots")
        }
    }

    private suspend fun rememberScratch(uploadId: String, index: Int, handle: String) =
        scratchGuard.withLock { scratchHandles[UploadTransfer.key(uploadId, index)] = handle }

    private suspend fun deleteScratch(uploadId: String, index: Int) {
        // On a fresh-process relaunch the in-memory map is empty, so reconstruct the deterministic scratch
        // handle from the durable row and delete NOW — otherwise the encrypted slice lingers until the
        // UploadTempCipherSweeper reclaims it (>1h). Best-effort: skip if the row itself is already gone.
        val handle = scratchGuard.withLock { scratchHandles.remove(UploadTransfer.key(uploadId, index)) }
            ?: reconstructScratchHandle(uploadId, index)
            ?: return
        try {
            tempCipherStore.delete(handle)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            logger.warn(tag = TAG, message = "scratch delete failed for ${UploadTransfer.key(uploadId, index)}", throwable = e)
        }
    }

    /** Deterministic scratch name (mirrors [enqueueChunk]'s `allocate` call). */
    private fun scratchName(uploadId: String, index: Int) = "$uploadId.chunk$index"

    /** Rebuild a scratch handle without the in-memory map: same directory as the durable temp-cipher blob +
     *  the [scratchName] the store allocated under, with its `.bin` extension. Null if the row is gone. */
    private suspend fun reconstructScratchHandle(uploadId: String, index: Int): String? {
        val row = pendingUploadDao.findById(uploadId) ?: return null
        val dir = row.temporaryCipherFilePath.substringBeforeLast('/')
        return "$dir/${scratchName(uploadId, index)}.bin"
    }

    private suspend fun lockFor(uploadId: String): Mutex = locksGuard.withLock { locks.getOrPut(uploadId) { Mutex() } }

    private companion object {
        const val TAG = "IosUploadEngine"
        const val PROGRESS_STEP = 0.02f
    }
}
