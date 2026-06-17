package com.plcoding.foldio.downloads.data

import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import com.plcoding.foldio.core.domain.util.Result as DomainResult
import com.plcoding.foldio.core.logging.FoldioLogger
import com.plcoding.foldio.core.database.DownloadDao
import com.plcoding.foldio.core.database.DownloadEntity
import com.plcoding.foldio.downloads.domain.BackgroundDownloadScheduler
import com.plcoding.foldio.downloads.domain.DownloadRepository
import com.plcoding.foldio.downloads.domain.DownloadState
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.koin.mp.KoinPlatformTools
import platform.BackgroundTasks.BGProcessingTask
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue

/**
 * Swift → Kotlin entry point for the offline-download `BGProcessingTask`
 * launch handler. Invoked from `iosApp/iosApp/iOSApp.swift` after the OS
 * hands us the `BGProcessingTask` instance registered against
 * [IosBackgroundDownloadScheduler.TASK_IDENTIFIER].
 *
 * ## Why `BGProcessingTask` (silent) — NOT `BGContinuedProcessingTask`
 *
 * The upload side ([com.plcoding.foldio.upload.data.UploadBGTaskHandler]) uses
 * `BGContinuedProcessingTask` so the user sees a Control Center pill while a
 * file they just picked uploads. Downloads are different: "Available offline"
 * is a fire-and-forget pre-fetch the user does not actively watch, so a silent
 * [BGProcessingTask] (the same task type as the editEnvelope sweep) is the
 * right fit — no Control Center surface, network-gated, deferred to a
 * power/connectivity window the OS picks. Models the
 * [com.plcoding.foldio.externaledit.data.EditEnvelopeBGTaskHandler] shape,
 * not the upload one.
 *
 * ## Contract
 *
 * 1. Resolve the Koin graph; if it's not ready (pre-login / process just
 *    spawned) complete the task with `success = false` and return.
 * 2. Snapshot the durable `downloads` table and drain every QUEUED /
 *    DOWNLOADING row by calling [DownloadRepository.resumeDownload] — NO
 *    master key (downloads store ciphertext at rest; decryption is
 *    on-access, ADR-019/ADR-023).
 * 3. Install [BGProcessingTask.setExpirationHandler] up-front so the OS
 *    watchdog can cancel the in-flight coroutine if the wall-clock budget
 *    runs out; the durable `.part` + QUEUED/DOWNLOADING row survive so the
 *    next launch resumes from the cursor.
 * 4. Call `setTaskCompletedWithSuccess(_)` exactly once (skipping it
 *    penalises future BGTask launches).
 * 5. If rows remain after the drain (budget expired / new work landed),
 *    re-submit a fresh request via [BackgroundDownloadScheduler.enqueueDownload]
 *    — iOS does NOT auto-reschedule.
 *
 * Drains on a dedicated [SupervisorJob] scope so one failed download does not
 * tear down sibling drains. Per-row exceptions are caught + logged. There is
 * no per-chunk progress bus (silent task) — the durable Room row + the Sync
 * feed projection are the only progress surfaces.
 *
 * ## Resolving the DispatcherProvider via Koin
 *
 * Per `kmp-dispatcher-provider` + fix-loop 1u, the coroutine scope's
 * dispatcher comes from the injected [DispatcherProvider] (`.io` — Room
 * queries + ranged HTTP fetch + file I/O), NEVER a hardcoded
 * `Dispatchers.Default`. Same Koin-lookup pattern as the sibling upload /
 * editEnvelope handlers.
 */
@OptIn(ExperimentalForeignApi::class, ExperimentalCoroutinesApi::class)
object IosDownloadBGTaskHandler {

    private const val TAG = "DownloadBGTask"

    fun handle(task: BGProcessingTask) {
        val koin = KoinPlatformTools.defaultContext().getOrNull()
        if (koin == null) {
            // Koin not initialised — completing the task ensures iOS doesn't
            // penalise future launches.
            task.setTaskCompletedWithSuccess(false)
            return
        }

        val dispatchers = koin.get<DispatcherProvider>()
        val logger = koin.get<FoldioLogger>()
        val downloadDao = koin.get<DownloadDao>()
        val downloadRepository = koin.get<DownloadRepository>()
        val scheduler = koin.get<BackgroundDownloadScheduler>()
        // #145 — runtime Wi-Fi-only gate (BGProcessingTask has no metered flag).
        val wifiOnlySyncGate = koin.get<com.plcoding.foldio.sync.domain.WifiOnlySyncGate>()

        val scope = CoroutineScope(SupervisorJob() + dispatchers.io)
        val completed = CompletableDeferred<Boolean>()

        // Install expiration handler BEFORE launching work — iOS may invoke it
        // at any moment after we've been resumed.
        task.setExpirationHandler {
            scope.cancel("BGProcessingTask expirationHandler fired")
            logger.warn(tag = TAG, message = "BGTask expired before drain completed")
            completed.complete(false)
        }

        val job: Job = scope.launch {
            val pending = try {
                drainableRows(downloadDao.observeAll().first())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                logger.error(tag = TAG, message = "snapshot downloads failed", throwable = e)
                completed.complete(false)
                return@launch
            }

            if (pending.isEmpty()) {
                logger.info(tag = TAG, message = "No pending downloads — completing")
                completed.complete(true)
                return@launch
            }

            // #145 — Wi-Fi-only ON + metered link: defer the drain. Rows stay
            // QUEUED; complete false so the end-of-task reschedule re-submits a
            // BGTask for a later (hopefully Wi-Fi) wake.
            if (!wifiOnlySyncGate.isSyncAllowed()) {
                logger.info(
                    tag = TAG,
                    message = "Wi-Fi-only ON + metered link — deferring download drain (${pending.size} pending)",
                )
                completed.complete(false)
                return@launch
            }

            logger.info(tag = TAG, message = "Draining ${pending.size} pending download(s)")
            var allOk = true
            for (row in pending) {
                if (!isActive) break
                val outcome = try {
                    DomainResultWrapper.success(downloadRepository.resumeDownload(row.fileId))
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    DomainResultWrapper.failure(e)
                }
                when {
                    outcome.throwable != null -> {
                        allOk = false
                        logger.warn(
                            tag = TAG,
                            message = "resumeDownload threw — leaving row for next BGTask launch",
                            throwable = outcome.throwable,
                        )
                    }
                    outcome.result is DomainResult.Failure -> {
                        // Terminal failure — the repo already persisted the
                        // FAILED row + errorReason; nothing to bridge (silent).
                        allOk = false
                    }
                    else -> Unit
                }
            }
            completed.complete(allOk)
        }

        job.invokeOnCompletion {
            if (!completed.isCompleted) {
                completed.complete(it == null)
            }
        }

        // Bridge the suspending completion to the iOS task callback on the main
        // queue — Apple recommends finishing BGTask work on the main thread.
        completed.invokeOnCompletion {
            // getCompleted() is safe: invokeOnCompletion fires only after the
            // deferred is in a terminal state, so it cannot throw.
            val success = completed.getCompleted() && (it == null)
            // Release the drain SupervisorJob now. On the expiration path it was
            // already cancelled (expirationHandler), on normal completion the job
            // has finished — either way the drain scope is done.
            scope.cancel()
            // Reschedule on a FRESH scope, NOT the drain `scope`: on expiration
            // that scope is already cancelled, so a `scope.launch` there would
            // return an immediately-cancelled job and the resubmit would silently
            // never run — exactly when rows remain and a relaunch is needed.
            val rescheduleScope = CoroutineScope(SupervisorJob() + dispatchers.io)
            dispatch_async(dispatch_get_main_queue()) {
                task.setTaskCompletedWithSuccess(success)
                rescheduleScope.launch {
                    try {
                        val remaining = try {
                            drainableRows(downloadDao.observeAll().first())
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Throwable) {
                            logger.warn(
                                tag = TAG,
                                message = "reschedule snapshot failed — skipping resubmit",
                                throwable = e,
                            )
                            emptyList()
                        }
                        val next = remaining.firstOrNull()
                        if (next != null) {
                            try {
                                scheduler.enqueueDownload(next.fileId, next.versionId)
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Throwable) {
                                logger.warn(
                                    tag = TAG,
                                    message = "reschedule enqueueDownload failed — iOS won't relaunch until next trigger",
                                    throwable = e,
                                )
                            }
                        }
                    } finally {
                        rescheduleScope.cancel()
                    }
                }
            }
        }
    }

    /**
     * The states a BGTask drain pass picks up: QUEUED (never started) and
     * DOWNLOADING (a resumable `.part` mid-flight after app-kill). PAUSED is a
     * user-intent stop, COMPLETED is already cached, FAILED is terminal — none
     * of those are re-driven automatically. `internal` (not `private`) so
     * [com.plcoding.foldio.downloads.data] test code can pin the contract
     * without spinning up the OS-managed `BGProcessingTask` (which is not a
     * simulator unit-test surface — same caveat as the upload handler test).
     */
    internal fun drainableRows(rows: List<DownloadEntity>): List<DownloadEntity> =
        rows.filter {
            it.state == DownloadState.QUEUED.name || it.state == DownloadState.DOWNLOADING.name
        }
}

/**
 * Tiny success/failure carrier so the drain loop can distinguish a thrown
 * (transient → retry next launch) outcome from a returned terminal
 * [DomainResult.Failure] without nesting `Result<Result<…>>`.
 */
private class DomainResultWrapper private constructor(
    val result: DomainResult<Unit, *>?,
    val throwable: Throwable?,
) {
    companion object {
        fun success(result: DomainResult<Unit, *>) = DomainResultWrapper(result, null)
        fun failure(throwable: Throwable) = DomainResultWrapper(null, throwable)
    }
}

/**
 * Top-level alias for Swift call sites — Kotlin/Native exports `object` members
 * as `IosDownloadBGTaskHandler.shared.handle(...)`, which is awkward from Swift.
 * Mirrors [com.plcoding.foldio.upload.data.handleUploadBackgroundTask] — gives
 * Swift a flat `IosDownloadBGTaskHandlerKt.handleDownloadBackgroundTask(task:)`
 * call surface.
 */
@OptIn(ExperimentalForeignApi::class)
fun handleDownloadBackgroundTask(task: BGProcessingTask) {
    IosDownloadBGTaskHandler.handle(task)
}
