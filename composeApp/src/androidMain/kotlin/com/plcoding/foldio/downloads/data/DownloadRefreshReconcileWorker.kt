package com.plcoding.foldio.downloads.data

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.plcoding.foldio.core.logging.FoldioLogger
import kotlinx.coroutines.CancellationException
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

/**
 * Periodic Worker (Phase J+ / issue #199) that re-checks EVERY pinned (offline)
 * file against the server's current version on a 15-minute cadence by running
 * [DownloadsAligner.reconcileAll]. It is purely a recurring **trigger** — it does
 * NOT download bytes or touch the `downloads` row; `reconcileAll` walks the
 * COMPLETED pins, compares `currentVersionId` vs the cached `versionId`, and
 * funnels stale ones through the shared rate-limit / bandwidth / mid-edit gate to
 * the one-shot [DownloadRefreshWorker] (no-break-offline invariant, ADR-026 §5).
 *
 * ## Why it exists
 * The live SSE `ITEM_UPDATED` path and the cold-start [DownloadRefreshReconciler]
 * miss one case: a pin whose server version advanced while the app was
 * backgrounded **past the 5-min SSE replay window** on a process that was never
 * killed (so no cold start re-ran). This worker bounds that staleness to the
 * interval. Registered idempotently every cold start via
 * [AndroidBackgroundRefreshScheduler.schedulePeriodic].
 *
 * ## Constraints / result (mirrors [com.plcoding.foldio.externaledit.data.EditEnvelopeSweeperWorker])
 *  - `CONNECTED` + `setRequiresBatteryNotLow(true)` (set by the scheduler) —
 *    proactive refresh is a background nicety; never run it offline or on a low
 *    battery.
 *  - Returns [Result.success] even on failure: `reconcileAll` absorbs its own
 *    per-pin errors, and a retry would only race the next 15-min fire.
 */
internal class DownloadRefreshReconcileWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params), KoinComponent {

    private val aligner: DownloadsAligner by inject()
    private val logger: FoldioLogger by inject()

    override suspend fun doWork(): Result {
        try {
            logger.debug(TAG, "periodic reconcile starting")
            aligner.reconcileAll()
            return Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            logger.warn(TAG, "periodic reconcile failed", e)
            return Result.success()
        }
    }

    companion object {
        const val TAG: String = "DownloadRefreshReconcileWorker"

        /** Distinct from `refresh-$fileId` and the W5b `download-…` keys. */
        const val WORK_NAME: String = "download-refresh-reconcile"

        /** 15 min — WorkManager's minimum periodic interval (react ASAP). */
        const val INTERVAL_MINUTES: Long = 15L
    }
}
