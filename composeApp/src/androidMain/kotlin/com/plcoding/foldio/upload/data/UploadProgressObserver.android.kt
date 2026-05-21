package com.plcoding.foldio.upload.data

import android.content.Context
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.plcoding.foldio.upload.data.database.PendingUploadDao
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.transform

/**
 * Android [UploadProgressSource]: wraps
 * `WorkManager.getWorkInfosByTagFlow(UploadWorker.TAG)` and emits a
 * [UploadTerminalEvent] per upload that reaches a terminal `WorkInfo.State`.
 *
 * ## How `uploadId` is recovered from a WorkInfo
 *
 * The Worker is enqueued with both `UploadWorker.TAG` and the per-upload
 * `uploadId` as tags by [AndroidBackgroundUploadScheduler.enqueueUpload].
 * `WorkInfo.tags` is the only stable channel — `inputData` is not exposed
 * on `WorkInfo`, and `outputData` is empty unless the Worker explicitly
 * returns `Result.success(workDataOf(...))`. We pick the first tag that is
 * not the global `TAG` constant as the `uploadId`.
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

                    val uploadId = info.tags.firstOrNull { it != UploadWorker.TAG }
                        ?: continue

                    val displayName = pendingUploadDao.findById(uploadId)?.displayName
                        ?: continue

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
}
