package com.plcoding.foldio.core.data.transfer

import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import com.plcoding.foldio.core.logging.FoldioLogger
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ObjCObjectVar
import kotlinx.cinterop.alloc
import kotlinx.cinterop.cValue
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.value
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import platform.BackgroundTasks.BGContinuedProcessingTask
import platform.BackgroundTasks.BGContinuedProcessingTaskRequest
import platform.BackgroundTasks.BGContinuedProcessingTaskRequestSubmissionStrategy
import platform.BackgroundTasks.BGTaskScheduler
import platform.Foundation.NSError
import platform.Foundation.NSOperatingSystemVersion
import platform.Foundation.NSProcessInfo
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue

/**
 * iOS 26 `BGContinuedProcessingTask` **progress-pill** infrastructure, shared by the upload and
 * download spines. The pill renders the system progress UI (Control Center / Dynamic Island) for an
 * in-flight transfer.
 *
 * ## The pill is a PROGRESS OBSERVER — never a byte-transferrer
 *
 * The bytes already move on an out-of-process background `URLSession` (`nsurlsessiond`) owned by
 * [com.plcoding.foldio.upload.data.IosUploadEngine] /
 * [com.plcoding.foldio.downloads.data.IosDownloadEngine]. This task NEVER touches Ktor, re-drives a
 * chunk, or moves a byte — doing so is exactly what caused the 409 double-PUT that demoted the
 * original upload pill. Instead [IosTransferPillRunner] merely *reflects* the live URLSession progress
 * (already published to an in-process bus by the engine's `didSendBodyData` / `didWriteData` delegate)
 * into the task's `progress` + `updateTitle`, so the system animates the pill.
 *
 * ## Free side-effect: un-freezes the in-app bar
 *
 * While this task's window is active the app process stays alive, so the URLSession delegate progress
 * callbacks are delivered (instead of being coalesced until the next foreground resume). That feeds the
 * same in-process progress bus the in-app progress bar reads — so showing the pill *also* keeps the
 * on-screen bar advancing for the duration of the window. No extra wiring; a consequence of the process
 * staying resident.
 */
@OptIn(ExperimentalForeignApi::class)
internal data class TransferPillSnapshot(val title: String, val fraction: Float)

/**
 * Cold-readable "which single transfer is active right now" seam the pill polls. Returns `null` when no
 * transfer is in flight. Upload reads
 * [com.plcoding.foldio.upload.data.IosUploadRunningProgressBus.active]; download reads
 * [com.plcoding.foldio.downloads.data.IosDownloadRunningProgressBus.active].
 */
internal fun interface TransferPillProgressSource {
    fun current(): TransferPillSnapshot?
}

/** Pure fraction -> pill-unit mapping (no UIKit — unit-testable). */
internal object TransferPillMapper {
    const val TOTAL_UNITS = 100L

    fun completedUnits(fraction: Float): Long = (fraction.coerceIn(0f, 1f) * TOTAL_UNITS).toLong()

    fun percentLabel(fraction: Float): String = "${(fraction.coerceIn(0f, 1f) * 100f).toInt()}%"
}

/** Pure start/stop policy knobs (no UIKit — unit-testable). */
internal object TransferPillPolicy {
    /** Observer poll cadence — deliberately coarse (not a busy-spin) yet smooth for the pill. */
    const val POLL_INTERVAL_MS = 400L

    /**
     * End the pill once the source has reported idle (no active transfer) for this many CONSECUTIVE
     * polls (~2.4s at [POLL_INTERVAL_MS]). Long enough to bridge (a) the start latency before the
     * first delegate byte-callback lands and (b) the gap between two sequentially-drained batch items;
     * short enough that a genuinely finished transfer drops the pill promptly.
     */
    const val IDLE_GRACE_TICKS = 6

    /**
     * `BGContinuedProcessingTask` REQUIRES a foreground, user-initiated submit, and the API is iOS 26+.
     * When either is false we skip the pill silently — the transfer + the completion notifier still run
     * (graceful degradation).
     */
    fun shouldSubmitPill(isForeground: Boolean, osSupportsPill: Boolean): Boolean =
        isForeground && osSupportsPill
}

/** The next action the observer loop should take, derived purely from one observation. */
internal sealed interface PillTick {
    data class Render(val completedUnits: Long, val title: String, val label: String) : PillTick
    data object KeepIdle : PillTick
    data class End(val cancelledByUser: Boolean) : PillTick
}

/**
 * Pure reducer that turns one observation `(snapshot, cancelled, idleTicks)` into a [PillTick]. Kept
 * side-effect-free so the pill's decision logic is unit-testable without the BGTask/UIKit surface
 * (which can't run headless).
 */
internal object TransferPillReducer {
    fun next(
        snapshot: TransferPillSnapshot?,
        cancelledByUser: Boolean,
        consecutiveIdleTicks: Int,
    ): PillTick = when {
        cancelledByUser -> PillTick.End(cancelledByUser = true)
        snapshot != null -> PillTick.Render(
            completedUnits = TransferPillMapper.completedUnits(snapshot.fraction),
            title = snapshot.title,
            label = TransferPillMapper.percentLabel(snapshot.fraction),
        )
        consecutiveIdleTicks + 1 >= TransferPillPolicy.IDLE_GRACE_TICKS ->
            PillTick.End(cancelledByUser = false)
        else -> PillTick.KeepIdle
    }
}

/**
 * Best-effort "a pill is already live for this identifier" guard so a batch enqueue (which calls the
 * per-item enqueue path N times) submits ONE pill, not N. Correctness is ultimately backed by iOS —
 * a duplicate same-identifier submit is rejected — this just avoids the log noise + wasted requests.
 * All mutations happen on the main queue (submit wraps `withContext(main)`, release dispatches to
 * main) so the plain set needs no extra locking.
 */
internal object TransferPillGuard {
    private val live = mutableSetOf<String>()

    /** True (and marks live) only if no pill is currently believed live for [identifier]. */
    fun tryAcquire(identifier: String): Boolean =
        if (live.contains(identifier)) false else { live.add(identifier); true }

    fun release(identifier: String) {
        live.remove(identifier)
    }
}

/** True when the running OS supports `BGContinuedProcessingTask` (iOS 26+). */
@OptIn(ExperimentalForeignApi::class)
internal fun osSupportsContinuedProcessingPill(): Boolean =
    NSProcessInfo.processInfo.isOperatingSystemAtLeastVersion(
        cValue<NSOperatingSystemVersion> {
            majorVersion = 26L
            minorVersion = 0L
            patchVersion = 0L
        },
    )

/**
 * Submit a `BGContinuedProcessingTaskRequest` for [identifier] (which MUST be registered in
 * `iOSApp.swift` + `Info.plist`). Must be called while FOREGROUND (BGContinuedProcessingTask is
 * user-initiated). Returns whether iOS accepted it; a rejection (e.g. a pill already live for the id)
 * is logged, not thrown.
 */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
internal fun submitTransferPill(
    identifier: String,
    title: String,
    subtitle: String,
    logger: FoldioLogger,
): Boolean = memScoped {
    val request = BGContinuedProcessingTaskRequest(
        identifier = identifier,
        title = title,
        subtitle = subtitle,
    )
    // Queue (don't fail) if the system is momentarily out of continued-processing budget.
    request.strategy =
        BGContinuedProcessingTaskRequestSubmissionStrategy
            .BGContinuedProcessingTaskRequestSubmissionStrategyQueue
    val errPtr = alloc<ObjCObjectVar<NSError?>>()
    val ok = BGTaskScheduler.sharedScheduler.submitTaskRequest(request, errPtr.ptr)
    if (!ok) {
        val err = errPtr.value
        logger.info(
            tag = TRANSFER_PILL_TAG,
            message = "pill submit rejected for $identifier (code=${err?.code ?: -1}): " +
                (err?.localizedDescription ?: "unknown"),
        )
    }
    ok
}

private const val TRANSFER_PILL_TAG = "TransferPill"

/**
 * Drives one `BGContinuedProcessingTask` as a progress OBSERVER of a live URLSession transfer.
 *
 * Lifecycle:
 *  - polls [TransferPillProgressSource.current] every [TransferPillPolicy.POLL_INTERVAL_MS] and
 *    reflects the fraction into `task.progress` + `task.updateTitle` (via [TransferPillReducer]).
 *  - **user cancel**: the pill's Cancel button flips `task.progress.cancelled`; the loop sees it and
 *    invokes [onCancel] (-> cancel the underlying URLSession transfer) then ends the task.
 *  - **expiration**: the OS reclaims the window -> end the task WITHOUT cancelling the transfer;
 *    `nsurlsessiond` keeps carrying it out-of-process and the completion notifier fires on relaunch.
 *  - **idle**: source reports no active transfer for [TransferPillPolicy.IDLE_GRACE_TICKS] -> end.
 *
 * `setTaskCompletedWithSuccess` is called EXACTLY ONCE (guarded by the single [CompletableDeferred]),
 * on the main queue per Apple's guidance.
 */
@OptIn(ExperimentalForeignApi::class, ExperimentalCoroutinesApi::class)
internal class IosTransferPillRunner(
    private val dispatchers: DispatcherProvider,
    private val logger: FoldioLogger,
) {
    fun run(
        task: BGContinuedProcessingTask,
        identifier: String,
        source: TransferPillProgressSource,
        onCancel: suspend () -> Unit,
    ) {
        val scope = CoroutineScope(SupervisorJob() + dispatchers.default)
        val completed = CompletableDeferred<Boolean>()

        val progress = task.progress()
        progress.totalUnitCount = TransferPillMapper.TOTAL_UNITS
        progress.cancellable = true // surfaces the pill's Cancel affordance

        // OS reclaimed the window: end the pill but LEAVE the transfer running out-of-process.
        task.expirationHandler = {
            logger.info(
                tag = TRANSFER_PILL_TAG,
                message = "pill window expired ($identifier) — transfer continues out-of-process",
            )
            scope.cancel("pill expired")
            completed.complete(false)
        }

        scope.launch {
            var idleTicks = 0
            while (isActive) {
                when (
                    val tick = TransferPillReducer.next(
                        snapshot = source.current(),
                        cancelledByUser = progress.cancelled,
                        consecutiveIdleTicks = idleTicks,
                    )
                ) {
                    is PillTick.Render -> {
                        idleTicks = 0
                        withContext(dispatchers.main) {
                            progress.completedUnitCount = tick.completedUnits
                            task.updateTitle(title = tick.title, subtitle = tick.label)
                        }
                    }

                    is PillTick.KeepIdle -> idleTicks++

                    is PillTick.End -> {
                        if (tick.cancelledByUser) {
                            logger.info(
                                tag = TRANSFER_PILL_TAG,
                                message = "pill cancelled by user ($identifier) — cancelling transfer",
                            )
                            onCancel()
                        }
                        completed.complete(!tick.cancelledByUser)
                        return@launch
                    }
                }
                delay(TransferPillPolicy.POLL_INTERVAL_MS)
            }
        }

        completed.invokeOnCompletion { cause ->
            val success = runCatching { completed.getCompleted() }.getOrDefault(false) && cause == null
            dispatch_async(dispatch_get_main_queue()) {
                task.setTaskCompletedWithSuccess(success)
                TransferPillGuard.release(identifier)
                scope.cancel()
            }
        }
    }
}
