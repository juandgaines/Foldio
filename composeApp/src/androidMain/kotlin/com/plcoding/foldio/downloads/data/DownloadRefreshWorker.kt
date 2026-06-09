package com.plcoding.foldio.downloads.data

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.Result as DomainResult
import com.plcoding.foldio.core.logging.FoldioLogger
import com.plcoding.foldio.downloads.data.database.DownloadDao
import com.plcoding.foldio.downloads.data.database.RefreshBudgetDao
import com.plcoding.foldio.downloads.data.database.RefreshBudgetStatus
import com.plcoding.foldio.downloads.domain.DownloadRepository
import kotlinx.coroutines.CancellationException
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import kotlin.time.Clock

/**
 * Background runner for proactive refresh of pinned (offline) files (Phase J /
 * issue #199). Constructed by WorkManager via reflection — Koin dependencies are
 * resolved with `KoinComponent.by inject()` because [CoroutineWorker] requires a
 * `(Context, WorkerParameters)` constructor.
 *
 * Drains a single durable `refresh_budget` PENDING row (keyed by `fileId` from
 * [inputData]) and delegates to the EXISTING
 * [DownloadRepository.refreshDownload], which is the only writer of the live
 * `downloads` row's `(versionId, wrappedDek, localCiphertextPath)` triple and
 * swaps it atomically (no-break-offline invariant, ADR-026 §5). This Worker NEVER
 * touches `.part` / resume / crypto code — Option A reuses the shipped W5b
 * machinery untouched.
 *
 * Distinct from [DownloadWorker]:
 *  - **No master key.** Refresh stores ciphertext at rest and decrypts on access
 *    (ADR-019), so the cache coordinate is cryptographically inert.
 *  - **No foreground notification.** Proactive refresh is silent background work —
 *    the user never asked for it, so it must not surface a notification.
 *
 * Result mapping mirrors [DownloadWorker]:
 *  - transient transport (`Remote.NO_INTERNET` / `REQUEST_TIMEOUT` /
 *    `SERVER_ERROR` / `SERVICE_UNAVAILABLE` / `TOO_MANY_REQUESTS`,
 *    `Connection.NOT_CONNECTED`) → [Result.retry] (WorkManager exponential
 *    backoff; the durable PENDING row stays so the retry re-drains it).
 *  - everything else (auth, not-found, disk-full, malformed) → [Result.failure],
 *    AND the row is marked DONE so a permanently-failing target can't wedge the
 *    queue — the next SSE/reconcile pass re-upserts a fresh PENDING row if the
 *    server is still ahead.
 *  - missing/non-PENDING row → [Result.success] (idempotent no-op).
 */
internal class DownloadRefreshWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params), KoinComponent {

    private val downloadRepository: DownloadRepository by inject()
    private val refreshBudgetDao: RefreshBudgetDao by inject()
    private val downloadDao: DownloadDao by inject()
    private val bandwidthStore: RefreshBandwidthStore by inject()
    private val logger: FoldioLogger by inject()

    override suspend fun doWork(): Result {
        val fileId = inputData.getString(KEY_FILE_ID)?.takeIf { it.isNotBlank() }
            ?: return Result.failure()

        val row = refreshBudgetDao.byFileId(fileId)
        if (row == null || row.status != RefreshBudgetStatus.PENDING.name) {
            // Already drained, or the gate never persisted it — idempotent no-op.
            return Result.success()
        }

        return try {
            when (val r = downloadRepository.refreshDownload(fileId, row.targetVersionId)) {
                is DomainResult.Success -> {
                    val now = Clock.System.now().toEpochMilliseconds()
                    refreshBudgetDao.markDone(fileId, lastRefreshAt = now)
                    // Tally the post-refresh cached size against the daily budget.
                    // refreshDownload upserts the row's sizeBytes for the new
                    // version; reading it AFTER the swap is the simplest correct
                    // estimate of bytes re-downloaded.
                    val refreshedBytes = downloadDao.byFileId(fileId)?.sizeBytes ?: 0L
                    bandwidthStore.add(refreshedBytes)
                    logger.debug(
                        TAG,
                        "refresh done fileId=${fileId.take(8)} -> v${row.targetVersionId.take(8)} (${refreshedBytes}B)",
                    )
                    Result.success()
                }

                is DomainResult.Failure ->
                    if (r.error.isTransient()) {
                        logger.debug(TAG, "refresh transient fileId=${fileId.take(8)} (${r.error}) -> retry")
                        Result.retry()
                    } else {
                        // Terminal — mark DONE so it can't wedge the queue. A
                        // later SSE/reconcile re-upserts PENDING if still stale.
                        val now = Clock.System.now().toEpochMilliseconds()
                        refreshBudgetDao.markDone(fileId, lastRefreshAt = now)
                        logger.warn(TAG, "refresh terminal fileId=${fileId.take(8)} (${r.error}) -> failure")
                        Result.failure()
                    }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // refreshDownload catches its own I/O + crypto internally; an escape
            // here is unexpected. Treat as transient so WorkManager retries
            // rather than wedging — the PENDING row is left intact.
            logger.error(TAG, "refresh unexpected fileId=${fileId.take(8)} -> retry", e)
            Result.retry()
        }
    }

    private fun DataError.isTransient(): Boolean = when (this) {
        DataError.Remote.NO_INTERNET,
        DataError.Remote.REQUEST_TIMEOUT,
        DataError.Remote.SERVER_ERROR,
        DataError.Remote.SERVICE_UNAVAILABLE,
        DataError.Remote.TOO_MANY_REQUESTS,
        DataError.Connection.NOT_CONNECTED,
        -> true

        else -> false
    }

    companion object {
        internal const val KEY_FILE_ID = "fileId"
        internal const val TAG = "DownloadRefreshWorker"
    }
}
