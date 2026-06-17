package com.plcoding.foldio.upload.data

import com.plcoding.foldio.upload.domain.UploadTerminalEvent

import com.plcoding.foldio.upload.domain.UploadRunningProgress

import com.plcoding.foldio.upload.domain.UploadProgressSource

import com.plcoding.foldio.upload.domain.BackgroundUploadScheduler

import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import com.plcoding.foldio.core.domain.util.Result as DomainResult
import com.plcoding.foldio.core.logging.FoldioLogger
import com.plcoding.foldio.core.database.PendingUploadDao
import com.plcoding.foldio.upload.domain.UploadRepository
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.koin.mp.KoinPlatformTools
import platform.BackgroundTasks.BGContinuedProcessingTask
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue

/**
 * Swift → Kotlin entry point for the upload `BGContinuedProcessingTask`
 * launch handler. Invoked from `iosApp/iosApp/iOSApp.swift` after the OS
 * hands us the `BGContinuedProcessingTask` instance registered against
 * [IosBackgroundUploadScheduler.TASK_IDENTIFIER].
 *
 * ## Contract
 *
 * 1. Resolve [WorkerMasterKeyProvider]; if no Worker slot is enrolled
 *    (user logged out / pre-first-unlock), complete the task with
 *    `success = false` and return without touching the queue.
 * 2. Drain `pending_uploads` by calling
 *    [UploadRepository.resumeUpload] for each row, passing the
 *    Worker-slot master key as a parameter (NEVER reading from
 *    `MasterKeyVault` — the in-memory vault is empty after process death;
 *    see ADR-011).
 * 3. Install [BGContinuedProcessingTask.expirationHandler] up-front so
 *    the OS watchdog can cancel the in-flight coroutine if our wall-clock
 *    budget runs out. With `BGContinuedProcessingTask` the budget is more
 *    generous than `BGProcessingTask` (the user can see the task running
 *    in Control Center, which justifies the extra time) — but expiration
 *    still fires on system pressure.
 * 4. On each upload settle, post the matching
 *    [UploadTerminalEvent] to [IosUploadTerminalEventBus] so the
 *    foreground [IosUploadProgressSource] observer can fire the
 *    snackbar when the user returns to the app.
 * 5. On completion (clean or expired) call
 *    `BGContinuedProcessingTask.setTaskCompletedWithSuccess(_)` exactly
 *    once. Skipping this prevents future BGTask launches.
 * 6. If rows remain in `pending_uploads` after the budget expires (any
 *    cause), re-submit a fresh `BGContinuedProcessingTaskRequest` via
 *    [BackgroundUploadScheduler.enqueueUpload] so iOS knows to schedule
 *    us again. iOS does NOT auto-reschedule.
 *
 * The handler runs on a dedicated [SupervisorJob] scope so a single
 * upload failure does not tear down the rest of the drain pass. Per-row
 * exceptions are caught + logged.
 *
 * ## Logging discipline
 *
 * Per `feedback_ios_build_hygiene` / R5.2b security gate, we NEVER log the
 * master-key bytes or full upload IDs (the latter are path-derived). We
 * log only counts and terminal states.
 */
@OptIn(ExperimentalForeignApi::class, ExperimentalCoroutinesApi::class)
object UploadBGTaskHandler {

    private const val TAG = "UploadBGTask"

    /**
     * Called from Swift inside the `BGTaskScheduler.shared.register`
     * launch handler. Returns immediately — the actual draining work runs
     * on a coroutine; `setTaskCompletedWithSuccess` is invoked when the
     * work settles or the OS calls [BGContinuedProcessingTask.expirationHandler],
     * whichever happens first.
     */
    fun handle(task: BGContinuedProcessingTask) {
        val koin = KoinPlatformTools.defaultContext().getOrNull()
        if (koin == null) {
            // Koin not initialised — shouldn't happen post-App.onAppear,
            // but completing the task ensures iOS doesn't penalise future
            // launches.
            task.setTaskCompletedWithSuccess(false)
            return
        }

        val dispatchers = koin.get<DispatcherProvider>()
        val logger = koin.get<FoldioLogger>()
        val pendingUploadDao = koin.get<PendingUploadDao>()
        val workerMasterKeyProvider = koin.get<WorkerMasterKeyProvider>()
        val uploadRepository = koin.get<UploadRepository>()
        val scheduler = koin.get<BackgroundUploadScheduler>()
        // #145 — runtime Wi-Fi-only gate (BGContinuedProcessingTask has no
        // metered flag, so enforce it here before spending bytes).
        val wifiOnlySyncGate = koin.get<com.plcoding.foldio.sync.domain.WifiOnlySyncGate>()

        val scope = CoroutineScope(SupervisorJob() + dispatchers.io)
        val completed = CompletableDeferred<Boolean>()

        // Install expiration handler BEFORE launching work — iOS may invoke
        // it at any moment after we've been resumed.
        task.expirationHandler = {
            scope.cancel("BGContinuedProcessingTask expirationHandler fired")
            logger.warn(tag = TAG, message = "BGTask expired before drain completed")
            completed.complete(false)
        }

        val job: Job = scope.launch {
            val masterKey = workerMasterKeyProvider.unwrapWorkerKey()
            if (masterKey == null) {
                logger.info(
                    tag = TAG,
                    message = "Worker master key absent — skipping drain (logged out?)",
                )
                completed.complete(false)
                return@launch
            }

            val pending = try {
                // ADR-025 — only drain IN_FLIGHT rows; AWAITING rows are
                // quarantined pending user conflict resolution (Keep Mine /
                // Save As New / Discard) and must NOT be touched here.
                pendingUploadDao.findAllByStatus(
                    com.plcoding.foldio.core.database.PendingUploadEntity
                        .STATUS_IN_FLIGHT,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                logger.error(tag = TAG, message = "findAllByStatus failed", throwable = e)
                completed.complete(false)
                return@launch
            }

            if (pending.isEmpty()) {
                logger.info(tag = TAG, message = "No pending uploads — completing")
                completed.complete(true)
                return@launch
            }

            // #145 — Wi-Fi-only ON + metered link: defer the whole drain. The
            // durable pending_uploads rows stay put; re-submit a fresh BGTask so
            // iOS wakes us again (hopefully on Wi-Fi). Complete THIS task false so
            // iOS doesn't penalise future launches.
            if (!wifiOnlySyncGate.isSyncAllowed()) {
                logger.info(
                    tag = TAG,
                    message = "Wi-Fi-only ON + metered link — deferring upload drain (${pending.size} pending)",
                )
                runCatching { scheduler.enqueueUpload(pending.first().uploadId) }
                completed.complete(false)
                return@launch
            }

            logger.info(tag = TAG, message = "Draining ${pending.size} pending upload(s)")
            var allOk = true
            for (row in pending) {
                if (!isActive) break

                // Per-row progress in Control Center / Live Activity rail.
                // Title shows the current file; subtitle shows the live
                // percentage (updated from the progress collector below).
                // Queue position is folded into subtitle when batch size > 1
                // so the user knows both "what file" and "where in batch".
                val displayName = row.displayName
                val position = pending.indexOf(row) + 1
                val total = pending.size
                fun subtitleFor(pct: Int): String = if (total > 1) {
                    "$position of $total · $pct%"
                } else {
                    "$pct%"
                }
                runCatching {
                    task.updateTitle(
                        title = displayName,
                        subtitle = subtitleFor(pct = 0),
                    )
                }

                // R5.2d — sibling collector forwards per-chunk progress
                // emissions from the repository into the in-process running
                // bus so the foreground BatchUploadAggregator advances rows
                // from Queued to Uploading with a live fraction. ALSO
                // refreshes the BGContinuedProcessingTask title/subtitle so
                // the Control Center pill shows live "$displayName — N%"
                // instead of a static queue-position string. Cancelled
                // immediately after resumeUpload returns so the next row's
                // resumeUpload doesn't double-up subscriptions.
                val progressJob = scope.launch {
                    uploadRepository.observeProgress(row.uploadId)
                        .onEach { snapshot ->
                            if (snapshot.totalChunks <= 0) return@onEach
                            val fraction = (snapshot.completedChunks.toFloat() /
                                snapshot.totalChunks.toFloat()).coerceIn(0f, 1f)
                            IosUploadRunningProgressBus.emit(
                                UploadRunningProgress(
                                    uploadId = row.uploadId,
                                    displayName = displayName,
                                    fraction = fraction,
                                    sizeBytes = row.plaintextSize,
                                    parentId = row.parentId,
                                ),
                            )
                            runCatching {
                                task.updateTitle(
                                    title = displayName,
                                    subtitle = subtitleFor(pct = (fraction * 100f).toInt()),
                                )
                            }
                        }
                        .collect {}
                }
                val outcome = try {
                    Result.success(uploadRepository.resumeUpload(row.uploadId, masterKey))
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    Result.failure(e)
                }
                progressJob.cancelAndJoin()
                // W5a (ADR-017) — this row stopped draining. Clear the durable
                // active signal so it reclassifies in the observeActivity feed
                // (Queued if still pending, Failed once lastErrorCode is
                // persisted below, or gone if deleted on success) instead of
                // lingering as Uploading.
                IosUploadRunningProgressBus.clearActive()
                when {
                    outcome.isFailure -> {
                        allOk = false
                        logger.warn(
                            tag = TAG,
                            message = "resumeUpload threw — leaving row for next BGTask launch",
                            throwable = outcome.exceptionOrNull(),
                        )
                    }
                    else -> {
                        // Terminal-state bridge: fire the same event shape
                        // Android emits via WorkManagerUploadProgressSource
                        // so the foreground VM's snackbar logic is
                        // platform-uniform.
                        when (val result = outcome.getOrNull()) {
                            is DomainResult.Success -> IosUploadTerminalEventBus.emit(
                                UploadTerminalEvent.Completed(
                                    uploadId = row.uploadId,
                                    displayName = displayName,
                                ),
                            )
                            is DomainResult.Failure -> {
                                // W5a (ADR-017) — persist the mapped error code
                                // BEFORE settling so a restored Failed row in
                                // the observeActivity feed shows the real
                                // reason after process death (the row survives
                                // — only success deletes it). resumeUpload
                                // returns a terminal, non-retryable Failure
                                // here (a retryable transport error throws and
                                // lands in the outcome.isFailure branch above,
                                // which leaves the row Queued for the next
                                // launch — so we do NOT mark it Failed there).
                                try {
                                    pendingUploadDao.setLastErrorCode(
                                        uploadId = row.uploadId,
                                        code = result.error.toErrorCode(),
                                    )
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: Throwable) {
                                    logger.warn(
                                        tag = TAG,
                                        message = "setLastErrorCode failed — Failed row will show generic reason",
                                        throwable = e,
                                    )
                                }
                                IosUploadTerminalEventBus.emit(
                                    UploadTerminalEvent.Failed(
                                        uploadId = row.uploadId,
                                        displayName = displayName,
                                        error = result.error,
                                    ),
                                )
                                allOk = false
                            }
                            null -> Unit
                        }
                    }
                }
            }

            completed.complete(allOk)
        }

        job.invokeOnCompletion {
            if (!completed.isCompleted) {
                completed.complete(it == null)
            }
        }

        // Bridge the suspending completion to the iOS task callback on the
        // main queue — Apple recommends finishing BGTask work on the main
        // thread for thread-safety with the BGTaskScheduler internals.
        completed.invokeOnCompletion {
            val success = runCatching { completed.getCompleted() }.getOrDefault(false) &&
                (it == null)
            dispatch_async(dispatch_get_main_queue()) {
                task.setTaskCompletedWithSuccess(success)
                // If rows remain (we didn't finish or new work landed
                // during the drain), iOS does not auto-reschedule a
                // BGContinuedProcessingTaskRequest — submit a fresh one.
                scope.launch {
                    // The BGTask is already completed at this point, so nothing
                    // else will tear down this scope — if a DAO/scheduler call
                    // throws, the throw would escape before scope.cancel() and
                    // leak the SupervisorJob. Guard the whole body in
                    // try/finally so cancellation ALWAYS runs, and rethrow
                    // CancellationException so structured concurrency is honoured
                    // while other throwables are swallowed best-effort.
                    try {
                        val remaining = try {
                            // ADR-025 — same status filter as the drain
                            // pass so an AWAITING row never triggers a
                            // BGTask resubmission for itself.
                            pendingUploadDao.findAllByStatus(
                                com.plcoding.foldio.core.database.PendingUploadEntity
                                    .STATUS_IN_FLIGHT,
                            )
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Throwable) {
                            logger.warn(
                                tag = TAG,
                                message = "reschedule findAllByStatus failed — skipping resubmit",
                                throwable = e,
                            )
                            emptyList()
                        }
                        if (remaining.isNotEmpty()) {
                            try {
                                scheduler.enqueueUpload(remaining.first().uploadId)
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Throwable) {
                                logger.warn(
                                    tag = TAG,
                                    message = "reschedule enqueueUpload failed — iOS won't relaunch until next trigger",
                                    throwable = e,
                                )
                            }
                        }
                    } finally {
                        scope.cancel()
                    }
                }
            }
        }
    }
}

/**
 * Top-level alias for Swift call sites — Kotlin/Native exports `object`
 * members as `UploadBGTaskHandler.shared.handle(...)`, which is awkward to
 * type from Swift. Mirroring the [com.plcoding.foldio.auth.platform]
 * pattern, this top-level function gives Swift a flat
 * `UploadBGTaskHandlerKt.handle(task:)` call surface.
 */
@OptIn(ExperimentalForeignApi::class)
fun handleUploadBackgroundTask(task: BGContinuedProcessingTask) {
    UploadBGTaskHandler.handle(task)
}
