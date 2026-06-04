package com.plcoding.foldio.externaledit.data

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.plcoding.foldio.core.logging.FoldioLogger
import kotlinx.coroutines.CancellationException
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import java.util.concurrent.TimeUnit

/**
 * Boot-time Koin hook that registers [EditEnvelopeSweeperWorker]. Bound as a
 * `createdAtStart` single in `platformModule.android` (mirrors
 * [EditTempSweeper]); `init` calls [EditEnvelopeSweeperWorker.enqueue] which
 * is idempotent via [ExistingPeriodicWorkPolicy.KEEP].
 *
 * The class is `internal` so the Worker class stays internal to composeApp
 * — same visibility discipline as [UploadWorker] /
 * [ExternalEditUploadWorker].
 */
internal class EditEnvelopeSweeperScheduler(context: Context) {
    init {
        EditEnvelopeSweeperWorker.enqueue(context)
    }
}

/**
 * Periodic Worker that runs [EditEnvelopeSweeper.sweep] on a 24-hour cadence
 * (ADR-026 §7, trigger #2). Complements the cold-start trigger (mirrors
 * [EditTempSweeper]) and the opportunistic post-write trigger
 * ([EditEnvelopeSweeper.maybeSweepIfOverBudget]).
 *
 * ## Constraints
 *
 *  - `setRequiresBatteryNotLow(true)` — eviction is opportunistic; never
 *    waste battery on it.
 *  - No network constraint — the sweeper is purely local (Room +
 *    filesystem).
 *  - No device-idle constraint — we want the sweep to run on every device,
 *    even on phones the user keeps actively engaged with all day.
 *
 * ## Scheduling
 *
 *  - Registered via [enqueue] in [com.plcoding.foldio.FoldioApplication.onCreate]
 *    with [ExistingPeriodicWorkPolicy.KEEP] so re-launches don't churn the
 *    schedule.
 *  - PeriodicWorkRequest min interval is 15 min; 24 h sits well above that.
 *  - Returns [Result.success] on completion (sweep is best-effort; failures
 *    are logged inside the sweeper and don't fail the Worker — a retry on
 *    transient Room/IO errors would just race the next periodic fire).
 *
 * ## Why a Worker (vs AlarmManager)
 *
 *  - Survives reboot — WorkManager re-enqueues across device restarts.
 *  - Honours battery / storage constraints out of the box.
 *  - Same lifecycle as [UploadWorker] / [ExternalEditUploadWorker] — one
 *    background-work surface.
 */
internal class EditEnvelopeSweeperWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params), KoinComponent {

    private val sweeper: EditEnvelopeSweeper by inject()
    private val logger: FoldioLogger by inject()

    override suspend fun doWork(): Result {
        try {
            sweeper.sweep()
            return Result.success()
        } catch (e: CancellationException) {
            // Worker cancellation (system pressure, app uninstall, etc.) —
            // propagate so WorkManager bookkeeping is correct.
            throw e
        } catch (e: Throwable) {
            // Best-effort: a transient failure here is fine, the next
            // periodic fire (or the next cold-start / opportunistic
            // trigger) will retry.
            logger.warn(
                tag = TAG,
                message = "periodic sweep failed",
                throwable = e,
            )
            return Result.success()
        }
    }

    companion object {
        const val TAG: String = "EditEnvelopeSweeperWorker"
        const val WORK_NAME: String = "edit-envelope-sweep"

        /** 24 h cadence (PeriodicWorkRequest min interval is 15 min). */
        const val INTERVAL_HOURS: Long = 24L

        /**
         * Idempotent registration. Call from `Application.onCreate`.
         * [ExistingPeriodicWorkPolicy.KEEP] means a re-launch leaves any
         * existing schedule alone — we don't reset the interval on every
         * app start.
         */
        fun enqueue(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiresBatteryNotLow(true)
                .build()
            val request = PeriodicWorkRequestBuilder<EditEnvelopeSweeperWorker>(
                INTERVAL_HOURS,
                TimeUnit.HOURS,
            )
                .addTag(TAG)
                .setConstraints(constraints)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request,
            )
        }
    }
}
