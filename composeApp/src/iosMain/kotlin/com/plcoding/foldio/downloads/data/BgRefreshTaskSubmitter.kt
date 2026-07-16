package com.plcoding.foldio.downloads.data

import com.plcoding.foldio.core.logging.FoldioLogger
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ObjCObjectVar
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.value
import platform.BackgroundTasks.BGProcessingTaskRequest
import platform.BackgroundTasks.BGTaskScheduler
import platform.Foundation.NSDate
import platform.Foundation.NSError
import platform.Foundation.dateWithTimeIntervalSinceNow

/**
 * Named submission seam for the proactive-refresh `BGProcessingTask`, replacing the
 * former `submitTaskRequest: ((Double?) -> Boolean)?` constructor lambda on
 * [IosBackgroundRefreshScheduler] (maintainer review — lambdas as constructor
 * arguments aren't allowed).
 *
 * It exists purely to keep the `BGTaskScheduler` calls — which are unavailable in
 * the iosTest host — behind an interface so [IosBackgroundRefreshScheduler] stays a
 * pure, unit-testable coordinator. Production binds [IosBgRefreshTaskSubmitter];
 * tests inject a recording fake.
 */
internal interface BgRefreshTaskSubmitter {
    /**
     * Submits the silent `BGProcessingTaskRequest` wake. Returns `true` when iOS
     * accepted the submission, `false` when it rejected it (the scheduler then
     * falls back to a foreground drain).
     *
     * [earliestBeginSeconds] (when non-null) sets `earliestBeginDate` — the FLOOR
     * before iOS may run the task (the [IosBackgroundRefreshScheduler.schedulePeriodic]
     * cadence path). `null` means "as soon as the OS is willing" (the enqueue path).
     */
    fun submit(earliestBeginSeconds: Double?): Boolean

    /** Cancels any pending refresh `BGProcessingTask` for the refresh identifier. */
    fun cancel()
}

/**
 * Real [BgRefreshTaskSubmitter] hitting `BGTaskScheduler` against
 * [IosBackgroundRefreshScheduler.TASK_IDENTIFIER] (`com.plcoding.foldio.downloadRefresh`).
 * That identifier MUST also be declared in `iosApp/iosApp/Info.plist`'s
 * `BGTaskSchedulerPermittedIdentifiers` AND registered in `iOSApp.swift`, or the
 * submission fails silently.
 */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
internal class IosBgRefreshTaskSubmitter(
    private val logger: FoldioLogger,
) : BgRefreshTaskSubmitter {

    override fun submit(earliestBeginSeconds: Double?): Boolean {
        val request = BGProcessingTaskRequest(identifier = IosBackgroundRefreshScheduler.TASK_IDENTIFIER)
        request.requiresNetworkConnectivity = true
        request.requiresExternalPower = false
        if (earliestBeginSeconds != null) {
            request.earliestBeginDate = NSDate.dateWithTimeIntervalSinceNow(earliestBeginSeconds)
        }
        return memScoped {
            val errPtr = alloc<ObjCObjectVar<NSError?>>()
            val ok = BGTaskScheduler.sharedScheduler.submitTaskRequest(request, errPtr.ptr)
            if (!ok) {
                val err = errPtr.value
                logger.warn(
                    tag = IosBackgroundRefreshScheduler.TAG,
                    message = "submitTaskRequest rejected (code=${err?.code ?: -1}): " +
                        (err?.localizedDescription ?: "unknown") +
                        " — falling back to foreground drain",
                )
            }
            ok
        }
    }

    override fun cancel() {
        // Synchronous ObjC call — no suspension point, so it cannot throw
        // CancellationException; only guard against a defensive ObjC throw.
        try {
            BGTaskScheduler.sharedScheduler.cancelTaskRequestWithIdentifier(
                IosBackgroundRefreshScheduler.TASK_IDENTIFIER,
            )
        } catch (e: Throwable) {
            logger.warn(tag = IosBackgroundRefreshScheduler.TAG, message = "cancelTaskRequest threw", throwable = e)
        }
    }
}
