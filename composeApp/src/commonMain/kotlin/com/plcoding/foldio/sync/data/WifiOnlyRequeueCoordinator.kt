package com.plcoding.foldio.sync.data

import com.plcoding.foldio.core.logging.FoldioLogger
import com.plcoding.foldio.downloads.domain.BackgroundDownloadScheduler
import com.plcoding.foldio.sync.domain.SyncPreferences
import com.plcoding.foldio.upload.domain.BackgroundUploadScheduler
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach

/**
 * App-scoped observer that re-drives active upload / download work when the
 * Wi-Fi-only sync preference flips (#145).
 *
 * The schedulers pick their `NetworkType` constraint from
 * [SyncPreferences.syncWifiOnly] at enqueue time, but WorkManager freezes a
 * request's constraints once enqueued — so a toggle flip would NOT change the
 * constraint on work already queued/running. Without this coordinator a user who
 * enables "Wi-Fi only" while a cellular upload is mid-flight would see it keep
 * running on cellular until it finished. This collects the preference on the
 * process-lifetime [applicationScope] and calls
 * [BackgroundUploadScheduler.rescheduleActiveWork] /
 * [BackgroundDownloadScheduler.rescheduleActiveWork], which re-enqueue active rows
 * with `ExistingWorkPolicy.REPLACE` so the new constraint takes effect (resume-safe
 * — both transfer kinds resume from a durable cursor).
 *
 * - `drop(1)` skips the StateFlow's initial replay: the current value is already
 *   reflected by whatever work is queued, so only an actual *change* should requeue.
 * - `distinctUntilChanged()` guards against duplicate emissions (DataStore can
 *   re-emit the same value on unrelated preference writes).
 *
 * Bound as a `createdAtStart` Koin `single` (mirroring
 * [com.plcoding.foldio.downloads.data.DownloadRefreshReconciler]) so its [init]
 * collector starts during `initKoin`. iOS schedulers no-op
 * `rescheduleActiveWork()` — there is no frozen-constraint problem there because
 * the runtime metered gate inside the BGTask drain re-reads the preference on
 * every wake.
 */
internal class WifiOnlyRequeueCoordinator(
    syncPreferences: SyncPreferences,
    uploadScheduler: BackgroundUploadScheduler,
    downloadScheduler: BackgroundDownloadScheduler,
    applicationScope: CoroutineScope,
    logger: FoldioLogger,
) {
    init {
        syncPreferences.syncWifiOnly
            .drop(1)
            .distinctUntilChanged()
            .onEach { wifiOnly ->
                try {
                    uploadScheduler.rescheduleActiveWork()
                    downloadScheduler.rescheduleActiveWork()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    // Best-effort: a failed requeue must not tear down the
                    // collector — the next flip (or app restart) retries.
                    logger.warn(
                        tag = TAG,
                        message = "rescheduleActiveWork failed for wifiOnly=$wifiOnly",
                        throwable = e,
                    )
                }
            }
            // Collector runs on [applicationScope]; the actual requeue work hops
            // to IO inside each scheduler's rescheduleActiveWork (withContext(io)),
            // so no dispatcher is needed here.
            .launchIn(applicationScope)
    }

    private companion object {
        const val TAG = "WifiOnlyRequeue"
    }
}
