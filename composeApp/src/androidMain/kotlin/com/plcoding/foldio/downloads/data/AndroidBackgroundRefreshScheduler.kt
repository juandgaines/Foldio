package com.plcoding.foldio.downloads.data

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.plcoding.foldio.core.logging.FoldioLogger
import com.plcoding.foldio.downloads.domain.BackgroundRefreshScheduler
import com.plcoding.foldio.sync.domain.SyncPreferences
import kotlinx.coroutines.flow.first
import java.util.concurrent.TimeUnit

/**
 * WorkManager-backed Android implementation of [BackgroundRefreshScheduler]
 * (Phase J / issue #199). Replaces the commonMain
 * [com.plcoding.foldio.downloads.domain.NoOpBackgroundRefreshScheduler]
 * placeholder. Mirrors [AndroidBackgroundDownloadScheduler] in shape, but is
 * deliberately distinct along two axes that protect the just-shipped W5b
 * download path:
 *
 *  1. **Unique-work key `refresh-$fileId`** — NEVER the W5b
 *     `download-$fileId-$versionId` key. Sharing the key would let a refresh
 *     enqueue cancel/dedup a live user-initiated download (and vice versa).
 *     The refresh key is also versionless: every `ITEM_UPDATED` for the same
 *     pinned file REPLACEs the in-flight Worker (cancel-previous + start-new at
 *     the latest version), and the durable `refresh_budget` row (latest
 *     `targetVersionId` wins) is the canonical target — the Worker reads it, not
 *     the input data. No time-window/rate limit (ADR-026 addendum 2026-06-10).
 *  2. **Distinct tag [DownloadRefreshWorker.TAG]** so [cancelAll] drops only
 *     refresh Workers, leaving in-flight W5b downloads alone.
 *
 * Battery gate ([Constraints.Builder.setRequiresBatteryNotLow]) mirrors
 * [com.plcoding.foldio.externaledit.data.EditEnvelopeSweeperWorker]: proactive
 * refresh is a background nicety, so it must never run the battery down.
 */
internal class AndroidBackgroundRefreshScheduler(
    private val context: Context,
    private val logger: FoldioLogger,
    private val syncPreferences: SyncPreferences,
) : BackgroundRefreshScheduler {

    private val workManager: WorkManager
        get() = WorkManager.getInstance(context)

    override suspend fun enqueueRefresh(fileId: String) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(resolveNetworkType())
            .setRequiresBatteryNotLow(true)
            .setRequiresStorageNotLow(true)
            .build()

        val request = OneTimeWorkRequestBuilder<DownloadRefreshWorker>()
            .setInputData(workDataOf(DownloadRefreshWorker.KEY_FILE_ID to fileId))
            .addTag(DownloadRefreshWorker.TAG)
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, BACKOFF_INITIAL_SECONDS, TimeUnit.SECONDS)
            .build()

        workManager.enqueueUniqueWork(
            uniqueName(fileId),
            // REPLACE = "cancel the in-flight refresh for this file + start a new
            // one". Every ITEM_UPDATED supersedes the previous target with the
            // latest version (the Worker reads the freshly-upserted budget row),
            // and cancelling the superseded Worker prevents its markDone, so no
            // version clobber. There is no time-window/rate limit (ADR-026
            // addendum 2026-06-10) — latest wins, react ASAP.
            ExistingWorkPolicy.REPLACE,
            request,
        ).result.get()
        logger.debug(TAG, "enqueueRefresh(fileId=${fileId.take(8)}) -> ${uniqueName(fileId)}")
    }

    override suspend fun schedulePeriodic() {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(resolveNetworkType())
            .setRequiresBatteryNotLow(true)
            .build()

        val request = PeriodicWorkRequestBuilder<DownloadRefreshReconcileWorker>(
            DownloadRefreshReconcileWorker.INTERVAL_MINUTES,
            TimeUnit.MINUTES,
        )
            .addTag(DownloadRefreshReconcileWorker.TAG)
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, BACKOFF_INITIAL_SECONDS, TimeUnit.SECONDS)
            .build()

        // KEEP: a re-launch leaves any existing schedule untouched rather than
        // resetting the 15-min interval on every cold start.
        workManager.enqueueUniquePeriodicWork(
            DownloadRefreshReconcileWorker.WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            request,
        ).result.get()
        logger.debug(
            TAG,
            "schedulePeriodic() -> ${DownloadRefreshReconcileWorker.WORK_NAME} " +
                "every ${DownloadRefreshReconcileWorker.INTERVAL_MINUTES}m",
        )
    }

    override suspend fun cancelAll() {
        workManager.cancelAllWorkByTag(DownloadRefreshWorker.TAG).result.get()
        logger.debug(TAG, "cancelAll() -> cancelled all '${DownloadRefreshWorker.TAG}' work")
    }

    /**
     * Versionless unique key prefixed `refresh-` so it can NEVER collide with the
     * W5b `download-$fileId-$versionId` key.
     */
    private fun uniqueName(fileId: String): String = "refresh-$fileId"

    /**
     * UNMETERED when the user opted into Wi-Fi-only sync (#145), else CONNECTED.
     * Proactive refresh is background housekeeping; honouring the Wi-Fi-only pref
     * means a metered-link user never spends cellular on a pre-fetch they didn't
     * ask for. No requeue path: refresh enqueues are versionless + short-lived and
     * the 15-min periodic worker re-evaluates on its own cadence with the
     * then-current preference, so a toggle flip is picked up on the next cycle.
     */
    private suspend fun resolveNetworkType(): NetworkType =
        if (syncPreferences.syncWifiOnly.first()) NetworkType.UNMETERED else NetworkType.CONNECTED

    private companion object {
        const val TAG = "BackgroundRefreshScheduler"
        const val BACKOFF_INITIAL_SECONDS = 30L
    }
}
