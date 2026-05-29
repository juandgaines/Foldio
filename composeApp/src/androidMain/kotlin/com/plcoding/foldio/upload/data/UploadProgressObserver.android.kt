package com.plcoding.foldio.upload.data

import com.plcoding.foldio.upload.domain.UploadActivityStatus

import com.plcoding.foldio.upload.domain.UploadActivity

import com.plcoding.foldio.upload.domain.UploadTerminalEvent

import com.plcoding.foldio.upload.domain.UploadRunningProgress

import com.plcoding.foldio.upload.domain.UploadProgressSource

import android.content.Context
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.plcoding.foldio.upload.data.database.PendingUploadDao
import com.plcoding.foldio.upload.data.database.PendingUploadEntity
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
        val emittedWorkIds = mutableSetOf<String>()
        var firstEmission = true
        return WorkManager.getInstance(context)
            .getWorkInfosByTagFlow(UploadWorker.TAG)
            .distinctUntilChanged()
            .transform { workInfos ->
                val isHistoricalFlush = firstEmission
                firstEmission = false

                for (info in workInfos) {
                    if (!info.state.isFinished) continue
                    val workIdKey = info.id.toString()
                    if (!emittedWorkIds.add(workIdKey)) continue

                    // Historical flush: register the id so we don't
                    // re-emit later, but do NOT fire a snackbar — the
                    // event happened before this subscription started
                    // (relaunch after process death).
                    if (isHistoricalFlush) continue

                    val uploadId = recoverUploadIdFromTags(info.tags) ?: continue

                    // R5.2d fix-loop — on SUCCEEDED, the Worker has already
                    // called `pendingUploadDao.delete(uploadId)` as part of
                    // its complete handler, so `findById` returns null. We
                    // MUST NOT drop the terminal event here — the
                    // `BatchUploadAggregator` keys updates by `uploadId`
                    // and uses the displayName it already stored at
                    // `startBatch` time, so emitting with an empty
                    // displayName is correct for the sheet. The snackbar
                    // copy degrades to a generic "Upload complete" string
                    // when displayName is empty, which is an acceptable
                    // trade-off given the alternative is the row staying
                    // stuck on `Uploading` forever with Cancel visible
                    // (user-reported device-test bug).
                    val displayName = pendingUploadDao.findById(uploadId)?.displayName
                        .orEmpty()

                    val event = when (info.state) {
                        WorkInfo.State.SUCCEEDED -> UploadTerminalEvent.Completed(
                            uploadId = uploadId,
                            displayName = displayName,
                        )
                        WorkInfo.State.FAILED, WorkInfo.State.CANCELLED -> UploadTerminalEvent.Failed(
                            uploadId = uploadId,
                            displayName = displayName,
                            // R5.2c — Worker does not yet publish an
                            // errorKey on Result.failure outputData;
                            // observer falls back to a generic snackbar
                            // copy. R5.2d / W8 progress sheet wires
                            // structured failure reasons.
                            error = null,
                        )
                        else -> null
                    }
                    if (event != null) emit(event)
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
            val workInfoByUploadId: Map<String, WorkInfo> = workInfos
                .mapNotNull { info ->
                    recoverUploadIdFromTags(info.tags)?.let { id -> id to info }
                }
                .toMap()

            entities.map { entity ->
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
        val (status, fraction) = when {
            // Fix-7 (Option A, user #10): a placeholder pending_uploads row
            // pre-emitted by `UploadRepositoryImpl.upload()` ahead of the
            // encrypt + initiate pass. No Worker exists for it yet (the
            // server-issued uploadId hasn't been minted), so the default
            // "no WorkInfo" branch below would classify it as Failed and
            // flicker the row through the Failed section before the real
            // row takes over. Treat as Queued unconditionally.
            preInit -> UploadActivityStatus.Queued to 0f
            info?.state == WorkInfo.State.RUNNING -> {
                val completed = info.progress.getInt(UploadWorker.KEY_PROGRESS_COMPLETED, 0)
                val total = info.progress.getInt(UploadWorker.KEY_PROGRESS_TOTAL, 0)
                val f = if (total > 0) {
                    (completed.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                } else {
                    0f
                }
                UploadActivityStatus.Uploading to f
            }
            info?.state == WorkInfo.State.ENQUEUED || info?.state == WorkInfo.State.BLOCKED ->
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
