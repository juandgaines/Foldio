package com.plcoding.foldio.externaledit.data

import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import com.plcoding.foldio.core.logging.FoldioLogger
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ObjCObjectVar
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.value
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.koin.mp.KoinPlatformTools
import platform.BackgroundTasks.BGAppRefreshTask
import platform.BackgroundTasks.BGAppRefreshTaskRequest
import platform.BackgroundTasks.BGTaskScheduler
import platform.Foundation.NSDate
import platform.Foundation.dateWithTimeIntervalSinceNow
import platform.Foundation.NSError
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue

/**
 * iOS counterpart to [EditEnvelopeSweeperWorker] (ADR-026 §7, trigger #2).
 * The Swift side in `iosApp/iosApp/iOSApp.swift` MUST register the launch
 * handler against [TASK_IDENTIFIER] and delegate to
 * [EditEnvelopeBGTaskHandler.handle].
 *
 * ## Why `BGAppRefreshTask` (not `BGContinuedProcessingTask` / `BGProcessingTask`)
 *
 *  - The sweep is short (Room scan + a few file deletes) — well within the
 *    ~30 s budget BGAppRefreshTask provides.
 *  - It runs silently — the user shouldn't see "Foldio is cleaning up"
 *    in Control Center; that would be `BGContinuedProcessingTask`'s job,
 *    inappropriate for housekeeping.
 *  - No network is required (purely local cleanup), so the broader
 *    BGProcessingTask gating (`requiresNetworkConnectivity` etc.) is
 *    unnecessary overhead.
 *
 * ## Scheduling
 *
 *  - `BGAppRefreshTaskRequest.earliestBeginDate = now + 24h`.
 *  - The OS may schedule earlier or later based on user patterns + power
 *    state; we just commit to the floor.
 *  - After every handler run, re-submit a fresh request — iOS does not
 *    auto-reschedule.
 *  - Submitted at app launch from
 *    [IosEditEnvelopeBGTaskScheduler] (createdAtStart Koin single, mirrors
 *    [IosBackgroundUploadScheduler]'s shape).
 *
 * ## Identifier
 *
 * Must match the `Info.plist` `BGTaskSchedulerPermittedIdentifiers` entry
 * and the Swift `BGTaskScheduler.shared.register(forTaskWithIdentifier:)`
 * call: `com.plcoding.foldio.editEnvelopeSweep`.
 */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
object EditEnvelopeBGTaskHandler {

    /** Must match `Info.plist` + Swift `register(forTaskWithIdentifier:)`. */
    const val TASK_IDENTIFIER: String = "com.plcoding.foldio.editEnvelopeSweep"

    /** 24 h floor — OS may schedule later. */
    const val INTERVAL_SECONDS: Long = 24L * 60 * 60

    private const val TAG = "EditEnvelopeBGTask"

    /**
     * Swift → Kotlin entry point for the launch handler. Drives one
     * sweep + completes the task + re-submits the next request.
     *
     * Runs the sweep on a dedicated [SupervisorJob] scope so a transient
     * throw inside the sweeper doesn't propagate into UIKit. The OS
     * expiration handler is wired up-front so the watchdog can cancel
     * us if we exceed the budget.
     *
     * The Koin lookup is via [KoinPlatformTools.defaultContext] (no
     * constructor injection — same pattern as
     * [com.plcoding.foldio.upload.data.UploadBGTaskHandler]).
     */
    fun handle(task: BGAppRefreshTask) {
        val sweeper = resolveSweeper()
        val logger = resolveLogger()
        if (sweeper == null) {
            logger?.warn(tag = TAG, message = "handle: no sweeper available — completing")
            task.setTaskCompletedWithSuccess(false)
            scheduleNext(logger)
            return
        }

        // Fix-loop 1u — pull the dispatcher from the injected provider rather
        // than hardcoding `Dispatchers.Default`. CLAUDE.md + `kmp-dispatcher-
        // provider` skill require all production coroutine scopes to be
        // testable via DispatcherProvider injection. The sibling
        // [UploadBGTaskHandler] uses the same Koin-lookup pattern.
        // `.io` because the sweep does Room queries + file I/O.
        val dispatchers = resolveDispatchers()
        if (dispatchers == null) {
            logger?.warn(tag = TAG, message = "handle: no DispatcherProvider available — completing")
            task.setTaskCompletedWithSuccess(false)
            scheduleNext(logger)
            return
        }

        val scope = CoroutineScope(SupervisorJob() + dispatchers.io)
        val sweepJob: Job = scope.launch {
            try {
                sweeper.sweep()
                logger?.info(tag = TAG, message = "BGAppRefresh sweep complete")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                logger?.warn(tag = TAG, message = "BGAppRefresh sweep failed", throwable = e)
            }
        }
        val completed = CompletableDeferred<Boolean>()

        // Expiration: iOS watchdog wants to reclaim — cancel the sweep + complete.
        task.setExpirationHandler {
            logger?.warn(tag = TAG, message = "BGAppRefresh budget expired — cancelling sweep")
            scope.cancel()
            if (completed.complete(false)) {
                task.setTaskCompletedWithSuccess(false)
                scheduleNext(logger)
            }
        }

        sweepJob.invokeOnCompletion { cause ->
            // Dispatch back to main so setTaskCompletedWithSuccess runs on the
            // expected thread per BGTask contract.
            dispatch_async(dispatch_get_main_queue()) {
                if (completed.complete(cause == null)) {
                    task.setTaskCompletedWithSuccess(cause == null)
                    scheduleNext(logger)
                }
            }
        }
    }

    /**
     * Submit (or re-submit) the BGAppRefresh request. Best-effort — if iOS
     * rejects (Background App Refresh disabled, simulator, etc.) we log
     * and move on; the cold-start trigger + opportunistic post-write
     * trigger still keep the cache bounded.
     */
    fun scheduleNext(logger: FoldioLogger?) {
        val request = BGAppRefreshTaskRequest(identifier = TASK_IDENTIFIER)
        request.earliestBeginDate = NSDate.dateWithTimeIntervalSinceNow(
            INTERVAL_SECONDS.toDouble(),
        )
        memScoped {
            val errPtr = alloc<ObjCObjectVar<NSError?>>()
            val ok = BGTaskScheduler.sharedScheduler.submitTaskRequest(request, errPtr.ptr)
            if (!ok) {
                val err = errPtr.value
                logger?.warn(
                    tag = TAG,
                    message = "submitTaskRequest rejected (code=${err?.code ?: -1}): " +
                        (err?.localizedDescription ?: "unknown"),
                )
            }
        }
    }

    private fun resolveSweeper(): EditEnvelopeSweeper? = try {
        KoinPlatformTools.defaultContext().get().get<EditEnvelopeSweeper>()
    } catch (e: Throwable) {
        // Koin not ready (pre-login / process just spawned) — bail.
        null
    }

    private fun resolveLogger(): FoldioLogger? = try {
        KoinPlatformTools.defaultContext().get().get<FoldioLogger>()
    } catch (e: Throwable) {
        null
    }

    private fun resolveDispatchers(): DispatcherProvider? = try {
        KoinPlatformTools.defaultContext().get().get<DispatcherProvider>()
    } catch (e: Throwable) {
        // Koin not ready (pre-login / process just spawned) — bail.
        null
    }
}

/**
 * Boot-time hook: submits the initial [BGAppRefreshTaskRequest] so iOS
 * knows to fire us. Bound as a `createdAtStart` Koin single in
 * `platformModule.ios` (mirrors [IosBackgroundUploadScheduler] / Android
 * [EditEnvelopeSweeperScheduler]).
 *
 * Idempotent: iOS dedupes requests by identifier — re-submitting is a
 * no-op other than updating `earliestBeginDate`.
 */
@OptIn(ExperimentalForeignApi::class)
internal class IosEditEnvelopeBGTaskScheduler(
    private val logger: FoldioLogger,
) {
    init {
        EditEnvelopeBGTaskHandler.scheduleNext(logger)
    }
}
