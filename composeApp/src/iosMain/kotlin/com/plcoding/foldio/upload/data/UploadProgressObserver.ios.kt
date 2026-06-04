package com.plcoding.foldio.upload.data

import com.plcoding.foldio.upload.domain.UploadActivityStatus

import com.plcoding.foldio.upload.domain.UploadActivity

import com.plcoding.foldio.upload.data.database.PendingUploadDao
import com.plcoding.foldio.upload.data.database.PendingUploadEntity
import com.plcoding.foldio.upload.domain.UploadProgressSource
import com.plcoding.foldio.upload.domain.UploadRunningProgress
import com.plcoding.foldio.upload.domain.UploadTerminalEvent
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

/**
 * iOS [UploadProgressSource]. Reads terminal-state events from
 * [IosUploadTerminalEventBus] — the in-process bus that
 * [UploadBGTaskHandler] writes to after each pending upload settles
 * during a background-task drain.
 *
 * Previously a `[FUTURE-PHASE] STUB` returning `emptyFlow()`; the iOS 26
 * minSdk bump (PR #105 follow-up; see ADR-013 §Cons + PR comment
 * 3281326529) unlocked `BGContinuedProcessingTask`'s richer task model,
 * which prompted finishing the foreground-observer wiring too. Same
 * source-of-truth shape as the Android `WorkManagerUploadProgressSource`
 * — emit one `UploadTerminalEvent` per upload that reaches a terminal
 * state, dedup is the bus's responsibility.
 *
 * Note: unlike Android's WorkManager flow, the iOS bus has no "sticky
 * historical state" — if the BGTask completes while the foreground
 * observer isn't subscribed, the event is dropped. That matches the
 * Android first-emission-flush fix's net behavior (the user sees the
 * file via SSE refresh on next browse; the snackbar is informational
 * not actionable).
 */
internal class IosUploadProgressSource(
    private val pendingUploadDao: PendingUploadDao,
) : UploadProgressSource {
    override fun observe(): Flow<UploadTerminalEvent> = IosUploadTerminalEventBus.events

    /**
     * R5.2d — running progress samples published by [UploadBGTaskHandler]
     * via [IosUploadRunningProgressBus]. Same `replay = 0` contract as
     * the terminal bus: if the BGTask publishes while no foreground
     * observer is subscribed, the sample drops (the next sample will
     * supersede; the aggregator clamps to monotonic fractions).
     */
    override fun observeRunning(): Flow<UploadRunningProgress> =
        IosUploadRunningProgressBus.samples

    /**
     * W5a (ADR-017) — durable upload-activity feed. Combines the shared
     * `pending_uploads` rows ([PendingUploadDao.observeAll]) with the
     * single-active BGTask run-state ([IosUploadRunningProgressBus.active])
     * and classifies each surviving row into a [UploadActivityStatus].
     *
     * iOS drains the queue one row at a time inside one
     * `BGContinuedProcessingTask`, so — unlike Android's per-Worker
     * `ENQUEUED`/`RUNNING`/`FAILED` WorkInfo state machine — there is at most
     * ONE `Uploading` row at any instant (the row the handler is currently
     * draining, surfaced via the [IosUploadRunningProgressBus.active]
     * StateFlow). Classification per row:
     *
     *  - matches the active run's `uploadId` → [UploadActivityStatus.Uploading]
     *    with the live `fraction` from the bus.
     *  - has a persisted `lastErrorCode` → [UploadActivityStatus.Failed]
     *    (the BGTask handler writes it on a terminal failure before the row
     *    settles; the row survives because only success deletes it).
     *  - otherwise → [UploadActivityStatus.Queued] (waiting for the BGTask to
     *    reach it, or the app is foreground with no drain in flight).
     *
     * `SUCCEEDED` never appears — a completed upload's row is deleted.
     *
     * ## Single-active-upload limitation vs Android
     *
     * Between drain passes (app foreground, no BGTask running) the `active`
     * signal is `null`, so a row that WAS uploading shows `Queued`, not
     * `Uploading`, until iOS wakes the BGTask again. This is faithful to the
     * platform: on iOS no upload is genuinely in flight while the BGTask is
     * not scheduled. Android can show `Uploading` continuously because its
     * Worker keeps running in the foreground; iOS cannot, by design.
     *
     * Per the interface contract this populates the LIST only — it fires no
     * snackbars (those stay on the separate transient [observe] path).
     */
    override fun observeActivity(): Flow<List<UploadActivity>> =
        combine(
            pendingUploadDao.observeAll(),
            IosUploadRunningProgressBus.active,
        ) { entities, active ->
            // Rows quarantined for conflict resolution (fix-loop 1k) are owned by
            // the Conflicts surface — not the Transferring / Failed feed. Filtering
            // them at the source prevents the same fileId appearing in BOTH
            // SyncState.failed AND SyncState.conflicts (the row carries
            // `lastErrorCode = "VERSION_CONFLICT_AT_INITIATE"` which would otherwise
            // classify it as Failed via toActivity's lastErrorCode branch).
            entities
                .filter { it.status == PendingUploadEntity.STATUS_IN_FLIGHT }
                .map { entity -> entity.toActivity(active) }
        }
}

/**
 * Classifies a surviving `pending_uploads` row against the single-active
 * BGTask run-state. See [IosUploadProgressSource.observeActivity] for the
 * full classification contract.
 */
private fun PendingUploadEntity.toActivity(
    active: UploadRunningProgress?,
): UploadActivity {
    val isActive = active?.uploadId == uploadId
    val status = when {
        isActive -> UploadActivityStatus.Uploading
        lastErrorCode != null -> UploadActivityStatus.Failed
        else -> UploadActivityStatus.Queued
    }
    return UploadActivity(
        uploadId = uploadId,
        displayName = displayName,
        sizeBytes = plaintextSize,
        parentId = parentId,
        status = status,
        // Only the actively-draining row carries a live fraction; Queued and
        // Failed rows render at 0f per the model's documented contract.
        fraction = if (isActive) active.fraction else 0f,
        errorCode = if (status == UploadActivityStatus.Failed) lastErrorCode else null,
    )
}
