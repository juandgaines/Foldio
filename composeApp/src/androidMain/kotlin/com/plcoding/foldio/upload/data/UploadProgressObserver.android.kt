package com.plcoding.foldio.upload.data

import com.plcoding.foldio.upload.domain.UploadActivityStatus

import com.plcoding.foldio.upload.domain.UploadActivity

import com.plcoding.foldio.upload.domain.UploadTerminalEvent

import com.plcoding.foldio.upload.domain.UploadRunningProgress

import com.plcoding.foldio.upload.domain.UploadProgressSource

import android.content.Context
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.plcoding.foldio.core.database.PendingUploadDao
import com.plcoding.foldio.core.database.PendingUploadEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.transform

/**
 * Recovers the per-upload `uploadId` from a [WorkInfo]'s tag set.
 *
 * Tags are the only stable identity channel on `WorkInfo` — `inputData` is
 * not exposed and `outputData` is empty unless the Worker explicitly
 * returns `Result.success(workDataOf(...))`. The scheduler adds the
 * uploadId as a prefix-namespaced tag (`uploadId:<uuid>`) so this lookup
 * is deterministic regardless of:
 *
 *  - `Set<String>` iteration order (the R5.2d bug — one of four uploads'
 *    `firstOrNull { it != TAG }` landed on the auto-added FQN tag
 *    `com.plcoding.foldio.upload.data.UploadWorker` instead of the uuid),
 *  - WorkManager auto-adding the Worker class's FQN as a sibling tag, or
 *  - anyone adding additional tags in the future.
 *
 * Returns `null` when no prefixed tag is present (foreign Worker, or one
 * enqueued by an older build before this prefix was introduced).
 */
internal fun recoverUploadIdFromTags(tags: Set<String>): String? =
    tags.firstOrNull { it.startsWith(UploadWorker.UPLOAD_ID_TAG_PREFIX) }
        ?.removePrefix(UploadWorker.UPLOAD_ID_TAG_PREFIX)
        ?.takeIf { it.isNotEmpty() }

/**
 * Ranks a [WorkInfo.State] for the "which worker represents this uploadId"
 * pick in `observeActivity` when a REPLACE left several workers for one upload.
 * A live worker (the replacement) outranks a finished one (the superseded
 * original), so the durable list never classifies a still-progressing upload
 * as Failed off a stale CANCELLED/FAILED sibling. SUCCEEDED ranks highest for
 * completeness but never occurs here (the row is deleted on success).
 */
private fun workInfoActivityPriority(state: WorkInfo.State): Int = when (state) {
    WorkInfo.State.RUNNING -> 5
    WorkInfo.State.ENQUEUED -> 4
    WorkInfo.State.BLOCKED -> 3
    WorkInfo.State.SUCCEEDED -> 2
    WorkInfo.State.FAILED -> 1
    WorkInfo.State.CANCELLED -> 0
}

/**
 * Android [UploadProgressSource]: wraps
 * `WorkManager.getWorkInfosByTagFlow(UploadWorker.TAG)` and emits a
 * [UploadTerminalEvent] per upload that reaches a terminal `WorkInfo.State`.
 *
 * ## How `uploadId` is recovered from a WorkInfo
 *
 * See [recoverUploadIdFromTags] — the scheduler stamps the uploadId as a
 * prefixed tag (`uploadId:<uuid>`) and this observer reads it back via
 * the same prefix. Anything looser than a prefix is fragile against the
 * Worker-class FQN that WorkManager auto-tags onto every WorkRequest.
 *
 * ## Why we de-duplicate by `WorkInfo.id`
 *
 * `WorkManager.getWorkInfosByTagFlow` re-emits the full `List<WorkInfo>` on
 * every state change for any matching worker. Without dedup, the observer
 * would re-emit a terminal event every time a sibling worker progresses.
 * Terminal states are sticky in WorkManager — a SUCCEEDED row stays
 * SUCCEEDED — so tracking emitted `WorkInfo.id` UUIDs is sufficient
 * within a single subscription.
 *
 * ## Why we silently swallow terminals seen in the FIRST emission
 *
 * Sticky terminal states cross subscription boundaries: when the app
 * relaunches after a Worker has already finished (success or failure),
 * `getWorkInfosByTagFlow`'s first emission contains every terminal
 * WorkInfo from the last ~24 hours of WorkManager retention. Without
 * filtering, the user sees a flurry of "Upload failed" snackbars on
 * every cold start (user-reported R5.2c bug after process death).
 *
 * The fix: the first emitted `List<WorkInfo>` is treated as historical
 * — we register every terminal `WorkInfo.id` into [emittedWorkIds] so
 * it gets filtered by the existing dedup logic without firing a
 * snackbar. From the second emission onward (real state transitions
 * during this app session), terminals fire as normal.
 *
 * Trade-off: if a Worker SUCCEEDED while the app was killed, the user
 * doesn't see a snackbar on relaunch. The file does appear in the
 * list (SSE / next browse), so the snackbar is informational not
 * actionable. R5.2d's progress sheet will surface historical state
 * properly via the sheet UI.
 */
internal class WorkManagerUploadProgressSource(
    private val context: Context,
    private val pendingUploadDao: PendingUploadDao,
) : UploadProgressSource {

    override fun observe(): Flow<UploadTerminalEvent> {
        // Keyed by uploadId (NOT Work UUID): a single upload owns MULTIPLE Work
        // UUIDs over its lifetime — `rescheduleActiveWork` re-enqueues the same
        // uploadId with `ExistingWorkPolicy.REPLACE`, cancelling the prior UUID
        // and minting a new one. Per-UUID dedup let the superseded UUID's
        // CANCELLED/FAILED state fire a ghost "Upload failed" snackbar while the
        // replacement UUID succeeded (the user-reported "failed, then uploaded
        // successfully" bug). We reconcile to ONE terminal event per uploadId.
        val emittedFailedUploadIds = mutableSetOf<String>()
        val completedUploadIds = mutableSetOf<String>()
        var firstEmission = true
        return WorkManager.getInstance(context)
            .getWorkInfosByTagFlow(UploadWorker.TAG)
            .distinctUntilChanged()
            .transform { workInfos ->
                val isHistoricalFlush = firstEmission
                firstEmission = false

                // Group every WorkInfo by its uploadId so a per-upload verdict
                // sees ALL of that upload's workers (old + replacement) at once.
                val byUploadId: Map<String, List<WorkInfo>> = workInfos
                    .mapNotNull { info -> recoverUploadIdFromTags(info.tags)?.let { it to info } }
                    .groupBy({ it.first }, { it.second })

                for ((uploadId, infos) in byUploadId) {
                    // Still has a live (non-finished) worker — e.g. the
                    // REPLACE replacement is ENQUEUED/RUNNING while the old one
                    // is CANCELLED. Defer: the terminal verdict isn't settled.
                    if (infos.any { !it.state.isFinished }) continue

                    // All workers for this uploadId are finished. Reconcile:
                    //  - any SUCCEEDED → Completed (success wins outright);
                    //  - else any FAILED → Failed (a genuine terminal failure);
                    //  - else all CANCELLED → SILENT. A CANCELLED-only upload is
                    //    a REPLACE supersede or a user/cross-device cancel —
                    //    never a user-facing failure.
                    val succeeded = infos.any { it.state == WorkInfo.State.SUCCEEDED }
                    val anyFailed = infos.any { it.state == WorkInfo.State.FAILED }

                    if (succeeded) {
                        // Completed overrides a previously-emitted Failed for the
                        // same uploadId (failed-then-retried-then-succeeded), but
                        // fires at most once.
                        if (!completedUploadIds.add(uploadId)) continue
                        if (isHistoricalFlush) continue
                        // On SUCCEEDED the Worker already deleted the pending row,
                        // so findById is null → empty displayName (aggregator
                        // keeps the name it stored at startBatch; snackbar copy
                        // degrades to a generic "complete"). See R5.2d.
                        val displayName = pendingUploadDao.findById(uploadId)?.displayName.orEmpty()
                        emit(UploadTerminalEvent.Completed(uploadId, displayName))
                    } else if (anyFailed) {
                        // Don't fire Failed if a success already won for this id,
                        // and fire at most once.
                        if (uploadId in completedUploadIds) continue
                        if (!emittedFailedUploadIds.add(uploadId)) continue
                        if (isHistoricalFlush) continue
                        val displayName = pendingUploadDao.findById(uploadId)?.displayName.orEmpty()
                        // R5.2c — Worker does not publish a structured errorKey on
                        // Result.failure; observer falls back to generic copy.
                        emit(UploadTerminalEvent.Failed(uploadId, displayName, error = null))
                    }
                    // else: all CANCELLED → emit nothing.
                }
            }
    }

    /**
     * R5.2d — running-progress flow. Reads `WorkInfo.progress` for every
     * RUNNING Worker tagged with [UploadWorker.TAG] and emits a
     * [UploadRunningProgress] per (uploadId, sample) so the
     * [BatchUploadAggregator] can advance the row from `Queued` to
     * `Uploading` with a live fraction.
     *
     * Why we map per-WorkInfo (not per-batch): a batch of N Workers
     * progresses independently and may interleave; the aggregator keys on
     * uploadId so a flat per-Worker stream is the correct shape.
     *
     * Why we read `progress` (not `outputData`): `outputData` is only set
     * on terminal `Result.success(...)`. Live progress lives in
     * `WorkInfo.progress`, which `getWorkInfosByTagFlow` updates each time
     * the Worker calls `setProgress(...)`.
     *
     * No first-emission flush is needed: only RUNNING workers are
     * interesting, and a Worker that was RUNNING in a prior process is
     * either still running now (and will re-emit its current progress on
     * the first emission — that's fine) or has terminated (filtered out
     * by the `state == RUNNING` predicate).
     */
    override fun observeRunning(): Flow<UploadRunningProgress> {
        return WorkManager.getInstance(context)
            .getWorkInfosByTagFlow(UploadWorker.TAG)
            .map { workInfos ->
                workInfos.mapNotNull { info ->
                    if (info.state != WorkInfo.State.RUNNING) return@mapNotNull null
                    val completed = info.progress.getInt(
                        UploadWorker.KEY_PROGRESS_COMPLETED, 0,
                    )
                    val total = info.progress.getInt(
                        UploadWorker.KEY_PROGRESS_TOTAL, 0,
                    )
                    if (total <= 0) return@mapNotNull null
                    val uploadId = recoverUploadIdFromTags(info.tags)
                        ?: return@mapNotNull null
                    // Single DAO lookup — reuse the row for displayName,
                    // sizeBytes, and parentId (W5a Sync transfer row).
                    val pending = pendingUploadDao.findById(uploadId)
                        ?: return@mapNotNull null
                    UploadRunningProgress(
                        uploadId = uploadId,
                        displayName = pending.displayName,
                        fraction = (completed.toFloat() / total.toFloat()).coerceIn(0f, 1f),
                        sizeBytes = pending.plaintextSize,
                        parentId = pending.parentId,
                    )
                }
            }
            .transform { samples -> samples.forEach { emit(it) } }
    }

    /**
     * W5a (ADR-017) — durable activity feed. Joins the `pending_uploads`
     * table (source of truth for "what uploads exist", survives process
     * death) with the live `WorkInfo` state, classifying each surviving
     * entity into a [UploadActivityStatus].
     *
     * Unlike [observe] / [observeRunning] there is NO first-emission flush:
     * the whole point of the durable feed is to re-surface Queued / Failed /
     * Uploading rows on cold start so they stay retryable. This flow
     * populates the Sync LIST only and never fires a snackbar (the comment
     * on the interface forbids it), so there is no ghost-snackbar risk.
     *
     * ## Classification (per ADR-017 §3)
     *  - `RUNNING` → [UploadActivityStatus.Uploading] with the live fraction
     *    from `WorkInfo.progress` (same math as [observeRunning]).
     *  - `ENQUEUED` / `BLOCKED` → [UploadActivityStatus.Queued], fraction 0f.
     *  - `FAILED` / `CANCELLED` → [UploadActivityStatus.Failed].
     *  - **no WorkInfo (WorkManager pruned it after its ~24h retention) but
     *    the entity is still present** → [UploadActivityStatus.Failed]. A
     *    successful upload deletes its `pending_uploads` row, so any row that
     *    outlived its WorkInfo necessarily ended WITHOUT success.
     *  - `SUCCEEDED` is impossible here — the row is already gone.
     *
     * The entity is the single lookup per row (no extra DAO calls in the hot
     * path): `displayName`, `sizeBytes` (`plaintextSize`), `parentId`, and the
     * persisted `errorCode` (`lastErrorCode`) all come from it. We build a
     * `WorkInfo`-by-uploadId map once per emission so the per-entity classify
     * is an O(1) lookup rather than a scan.
     */
    override fun observeActivity(): Flow<List<UploadActivity>> =
        combine(
            pendingUploadDao.observeAll(),
            WorkManager.getInstance(context).getWorkInfosByTagFlow(UploadWorker.TAG),
        ) { entities, workInfos ->
            // One upload can map to several Work UUIDs after a REPLACE
            // (old CANCELLED + new live). A plain toMap() keeps an arbitrary
            // one (Set iteration order), so the list could classify a
            // superseded-but-replaced upload as Failed off the stale CANCELLED
            // worker. Pick the worker that best represents the upload's current
            // state: live (RUNNING/ENQUEUED/BLOCKED) beats a finished one, so the
            // replacement supersedes the cancelled original.
            val workInfoByUploadId: Map<String, WorkInfo> = workInfos
                .mapNotNull { info -> recoverUploadIdFromTags(info.tags)?.let { id -> id to info } }
                .groupBy({ it.first }, { it.second })
                .mapValues { (_, infos) -> infos.maxBy { workInfoActivityPriority(it.state) } }

            // Rows quarantined for conflict resolution (fix-loop 1k) are owned by
            // the Conflicts surface — not the Transferring / Failed feed. Filtering
            // them out at the source prevents the same fileId appearing in BOTH
            // SyncState.failed AND SyncState.conflicts (the row carries
            // `lastErrorCode = "VERSION_CONFLICT_AT_INITIATE"` which would otherwise
            // classify it as Failed via toUploadActivity's no-WorkInfo branch).
            entities
                .filter { it.status == PendingUploadEntity.STATUS_IN_FLIGHT }
                .map { entity ->
                    entity.toUploadActivity(workInfoByUploadId[entity.uploadId])
                }
        }

    /**
     * Classifies one durable [PendingUploadEntity] against its live
     * [WorkInfo] (or `null` when WorkManager has pruned it). See
     * [observeActivity] for the state mapping rationale.
     */
    private fun PendingUploadEntity.toUploadActivity(
        info: WorkInfo?,
    ): UploadActivity {
        val (status, fraction) = when (info?.state) {
            WorkInfo.State.RUNNING -> {
                val completed = info.progress.getInt(UploadWorker.KEY_PROGRESS_COMPLETED, 0)
                val total = info.progress.getInt(UploadWorker.KEY_PROGRESS_TOTAL, 0)
                val f = if (total > 0) {
                    (completed.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                } else {
                    0f
                }
                UploadActivityStatus.Uploading to f
            }
            WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED ->
                UploadActivityStatus.Queued to 0f
            // FAILED / CANCELLED, or no WorkInfo at all (pruned) — a
            // surviving row that didn't succeed is a Failed row.
            else -> UploadActivityStatus.Failed to 0f
        }

        return UploadActivity(
            uploadId = uploadId,
            displayName = displayName,
            sizeBytes = plaintextSize,
            parentId = parentId,
            status = status,
            fraction = fraction,
            errorCode = lastErrorCode,
        )
    }
}
