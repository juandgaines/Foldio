package com.plcoding.foldio.downloads.data

import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import com.plcoding.foldio.core.logging.FoldioLogger
import com.plcoding.foldio.core.database.DownloadDao
import com.plcoding.foldio.core.database.RefreshBudgetDao
import com.plcoding.foldio.core.database.RefreshBudgetEntity
import com.plcoding.foldio.downloads.domain.BackgroundRefreshScheduler
import com.plcoding.foldio.downloads.domain.DownloadRepository
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.koin.mp.KoinPlatformTools
import platform.BackgroundTasks.BGProcessingTask
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue

/**
 * Swift → Kotlin entry point for the proactive offline-refresh `BGProcessingTask`
 * launch handler (Phase J / issue #199). Invoked from
 * `iosApp/iosApp/iOSApp.swift` after the OS hands us the `BGProcessingTask`
 * registered against [IosBackgroundRefreshScheduler.TASK_IDENTIFIER]
 * (`com.plcoding.foldio.downloadRefresh`). The iOS parity sibling of Android's
 * [DownloadRefreshWorker], modelled on the W5b [IosDownloadBGTaskHandler] shape.
 *
 * ## Why `BGProcessingTask` (silent)
 *
 * Proactive refresh of pinned files is fire-and-forget housekeeping the user
 * never asked for and does not watch — so it's a silent [BGProcessingTask], no
 * Control Center surface (unlike the upload handler).
 *
 * ## Contract
 *
 * 1. Resolve the Koin graph; if not ready (pre-login / process just spawned),
 *    complete the task with `success = false` and return.
 * 2. Install [BGProcessingTask.setExpirationHandler] up-front so the OS watchdog
 *    can cancel the in-flight coroutine if the wall-clock budget runs out; the
 *    durable `refresh_budget` PENDING rows survive for the next launch.
 * 3. **Run [DownloadsAligner.reconcileAll] once** at the start of the granted
 *    background window — the iOS periodic catch-up (covers versions advanced
 *    while the app was killed beyond SSE `Last-Event-ID` replay; the granted BG
 *    window is the natural place, since iOS has no `createdAtStart`-driven
 *    boot reconcile guarantee for a killed-by-OS relaunch into background).
 *    Failures are absorbed — they must not block the drain.
 * 4. Snapshot the durable `refresh_budget` PENDING rows and drain each via the
 *    shared [drainRefreshRow] → the EXISTING [DownloadRepository.refreshDownload]
 *    (the only writer of the live `downloads` triple, swapped atomically — no
 *    master key, ciphertext at rest, ADR-019/ADR-026 §5).
 * 5. Call `setTaskCompletedWithSuccess(_)` exactly once on the main queue
 *    (skipping it penalises future BGTask launches).
 * 6. ALWAYS re-arm the 15-min periodic cadence via
 *    [BackgroundRefreshScheduler.schedulePeriodic] (iOS does NOT auto-repeat
 *    BGTasks; this self-reschedule keeps the recurring catch-up alive — Phase J+).
 *    AND, if PENDING rows remain after the budget expires (transient failures /
 *    new work landed), also submit an ASAP request via
 *    [BackgroundRefreshScheduler.enqueueRefresh].
 *
 * ## Fresh-scope reschedule (W5b PR #210 memory)
 *
 * The drain runs on a dedicated [SupervisorJob] scope. If the expiration handler
 * cancelled that scope, the reschedule MUST run on a FRESH
 * `CoroutineScope(SupervisorJob() + io)` — a `launch` on the cancelled scope
 * returns an immediately-cancelled job and silently never runs, exactly when rows
 * remain and a relaunch is needed.
 */
@OptIn(ExperimentalForeignApi::class, ExperimentalCoroutinesApi::class)
object IosDownloadRefreshBGTaskHandler {

    private const val TAG = "DownloadRefreshBGTask"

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
        val refreshBudgetDao = koin.get<RefreshBudgetDao>()
        val downloadDao = koin.get<DownloadDao>()
        val downloadRepository = koin.get<DownloadRepository>()
        val aligner = koin.get<DownloadsAligner>()
        val scheduler = koin.get<BackgroundRefreshScheduler>()
        // #145 — runtime Wi-Fi-only gate (BGProcessingTask has no metered flag).
        val wifiOnlySyncGate = koin.get<com.plcoding.foldio.sync.domain.WifiOnlySyncGate>()

        val scope = CoroutineScope(SupervisorJob() + dispatchers.io)
        val completed = CompletableDeferred<Boolean>()

        // Install expiration handler BEFORE launching work — iOS may invoke it at
        // any moment after we've been resumed.
        task.setExpirationHandler {
            scope.cancel("BGProcessingTask expirationHandler fired")
            logger.warn(tag = TAG, message = "BGTask expired before refresh drain completed")
            completed.complete(false)
        }

        val job: Job = scope.launch {
            // Periodic catch-up: reconcile all pins against the freshly-synced
            // currentVersionId, funnelling stale ones through the SAME budget
            // gate (which upserts PENDING refresh_budget rows). Failures are
            // absorbed inside the aligner; guard here so a throw can't abort the
            // drain of rows already PENDING.
            try {
                aligner.reconcileAll()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                logger.warn(tag = TAG, message = "reconcileAll threw — proceeding to drain existing PENDING rows", throwable = e)
            }

            val pending = try {
                refreshBudgetDao.pending()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                logger.error(tag = TAG, message = "snapshot refresh_budget failed", throwable = e)
                completed.complete(false)
                return@launch
            }

            if (pending.isEmpty()) {
                logger.info(tag = TAG, message = "No pending refreshes — completing")
                completed.complete(true)
                return@launch
            }

            // #145 — Wi-Fi-only ON + metered link: skip the byte-spending refresh
            // drain (proactive refresh is a background nicety, never worth
            // cellular). PENDING budget rows persist; the next wake on Wi-Fi
            // drains them. Complete false so the end-of-task reschedule re-submits.
            if (!wifiOnlySyncGate.isSyncAllowed()) {
                logger.info(
                    tag = TAG,
                    message = "Wi-Fi-only ON + metered link — deferring refresh drain (${pending.size} pending)",
                )
                completed.complete(false)
                return@launch
            }

            logger.info(tag = TAG, message = "Draining ${pending.size} pending refresh(es)")
            var allOk = true
            for (row in pending) {
                if (!isActive) break
                val outcome = try {
                    drainRefreshRow(
                        fileId = row.fileId,
                        targetVersionId = row.targetVersionId,
                        downloadRepository = downloadRepository,
                        refreshBudgetDao = refreshBudgetDao,
                        downloadDao = downloadDao,
                        bandwidthStore = koin.get(),
                        logger = logger,
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    // refreshDownload catches its own I/O + crypto internally; an
                    // escape here is unexpected. Treat as transient — leave the
                    // row PENDING for the next launch rather than wedge it.
                    logger.warn(
                        tag = TAG,
                        message = "refresh drain threw — leaving row PENDING for next BGTask launch",
                        throwable = e,
                    )
                    RefreshDrainOutcome.TRANSIENT
                }
                if (outcome == RefreshDrainOutcome.TRANSIENT) allOk = false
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
            // already cancelled (expirationHandler); on normal completion the job
            // has finished — either way the drain scope is done.
            scope.cancel()
            // Reschedule on a FRESH scope, NOT the drain `scope`: on expiration
            // that scope is already cancelled, so a `scope.launch` there returns
            // an immediately-cancelled job and the resubmit would silently never
            // run — exactly when rows remain and a relaunch is needed (W5b #210).
            val rescheduleScope = CoroutineScope(SupervisorJob() + dispatchers.io)
            dispatch_async(dispatch_get_main_queue()) {
                task.setTaskCompletedWithSuccess(success)
                rescheduleScope.launch {
                    try {
                        // ALWAYS re-arm the 15-min periodic cadence (Phase J+) — iOS
                        // does not auto-repeat BGTasks, so this self-reschedule is
                        // what keeps the recurring catch-up alive across background
                        // wakes (mirrors IosEditEnvelopeBGTask). earliestBeginDate is
                        // a floor; iOS still runs it opportunistically.
                        try {
                            scheduler.schedulePeriodic()
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Throwable) {
                            logger.warn(
                                tag = TAG,
                                message = "periodic reschedule failed — cadence pauses until next cold start",
                                throwable = e,
                            )
                        }

                        // If PENDING rows remain after the budget expired (transient
                        // failures / new work landed), ALSO submit an ASAP request so
                        // iOS can drain them before the next periodic floor elapses.
                        val remaining = try {
                            refreshBudgetDao.pending()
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
                                scheduler.enqueueRefresh(next.fileId)
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Throwable) {
                                logger.warn(
                                    tag = TAG,
                                    message = "reschedule enqueueRefresh failed — iOS won't relaunch until next trigger",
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
     * Pure-logic seam for the iosTest drain contract — the OS-managed
     * `BGProcessingTask` itself is not a simulator unit-test surface (same caveat
     * as [IosDownloadBGTaskHandler.drainableRows]). PENDING rows are exactly what
     * a refresh pass picks up; DONE rows are already drained. `internal` so
     * `downloads.data` test code can pin the contract.
     */
    internal fun drainableRows(rows: List<RefreshBudgetEntity>): List<RefreshBudgetEntity> =
        rows.filter {
            it.status == com.plcoding.foldio.core.database.RefreshBudgetStatus.PENDING.name
        }
}

/**
 * Top-level alias for Swift call sites — Kotlin/Native exports `object` members as
 * `IosDownloadRefreshBGTaskHandler.shared.handle(...)`, awkward from Swift.
 * Mirrors [handleDownloadBackgroundTask] — gives Swift a flat
 * `IosDownloadRefreshBGTaskHandlerKt.handleDownloadRefreshBackgroundTask(task:)`
 * call surface.
 */
@OptIn(ExperimentalForeignApi::class)
fun handleDownloadRefreshBackgroundTask(task: BGProcessingTask) {
    IosDownloadRefreshBGTaskHandler.handle(task)
}
