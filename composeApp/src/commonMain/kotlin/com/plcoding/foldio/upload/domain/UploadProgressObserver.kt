package com.plcoding.foldio.upload.domain

import com.plcoding.foldio.upload.domain.UploadError
import kotlinx.coroutines.flow.Flow

/**
 * Platform-backed source of terminal Worker / BGTask upload events.
 *
 * R5.2c moves the chunk PUT loop into a `WorkManager` worker on Android and
 * a `BGTaskScheduler` handler on iOS — neither runs inside the ViewModel's
 * coroutine scope, so `UploadRepository.upload(...)` returns a
 * `Result.Success` the moment the session is enqueued. The foreground UI
 * still needs to fire the R5.2a terminal snackbars (`UploadCompleted` /
 * `UploadFailed`) when those workers eventually finish; this source is the
 * bridge.
 *
 * ## Platform contracts
 *
 *  - **Android**: implementation wraps `WorkManager.getInstance(context)
 *    .getWorkInfosByTagFlow(UploadWorker.TAG)`, maps `WorkInfo.State.SUCCEEDED`
 *    / `FAILED` to terminal events, and resolves the human-readable
 *    `displayName` via `PendingUploadDao.findById(uploadId)`. The Worker is
 *    tagged with its `uploadId` so the observer can recover the id from
 *    `WorkInfo.tags`.
 *
 *  - **iOS**: implementation reads from `IosUploadTerminalEventBus` — an
 *    in-process `MutableSharedFlow<UploadTerminalEvent>` singleton that
 *    the iOS BGTask handler (`UploadBGTaskHandler`) writes to after each
 *    per-row `resumeUpload` settles during a BGContinuedProcessingTask
 *    drain. Replay = 0: if the BGTask completes while the foreground
 *    observer isn't subscribed, the event drops — matches the Android
 *    first-emission-flush fix from R5.2c commit `2ef4fbe`, where ghost-
 *    snackbar storms on cold-start were worse than missing one
 *    informational snackbar (user sees the file via SSE on next browse).
 *    Wired in the iOS 26 minSdk bump that landed BGContinuedProcessingTask
 *    (commit `acb3d16`).
 *
 * Lives as a Kotlin `interface` rather than an `expect class` so tests can
 * substitute a fake flow without dragging platform actuals into
 * `commonTest`.
 */
interface UploadProgressSource {
    fun observe(): Flow<UploadTerminalEvent>

    /**
     * W5a (ADR-017) — durable upload-activity feed. Emits the full list of
     * uploads that currently exist in the `pending_uploads` table, each
     * classified against its live platform work-state into a
     * [UploadActivityStatus].
     *
     * Unlike [observe] (transient terminal snackbar events) and
     * [observeRunning] (only RUNNING workers, no first-emission flush), this
     * flow is **durable**: on a cold start it emits every surviving
     * `pending_uploads` row so Queued / Uploading / Failed uploads reappear
     * in the Sync feed and stay retryable. A `SUCCEEDED` upload never appears
     * here because success deletes its row.
     *
     * ## Platform contracts
     *  - **Android actual:** `combine(pendingUploadDao.observeAll(),
     *    workManager.getWorkInfosByTagFlow(UploadWorker.TAG))` — for each
     *    pending entity, classify by its WorkInfo state:
     *    `RUNNING`→[UploadActivityStatus.Uploading] (+fraction from
     *    `WorkInfo.progress`), `ENQUEUED`/`BLOCKED`→[UploadActivityStatus.Queued],
     *    `FAILED`/`CANCELLED`→[UploadActivityStatus.Failed], and **no WorkInfo
     *    (pruned) but entity present**→[UploadActivityStatus.Failed] (it ended
     *    without success). `errorCode` comes from the entity's `lastErrorCode`.
     *  - **iOS actual:** analogous over the shared `pending_uploads` rows plus
     *    the single-active-upload BGTask / `IosUploadRunningProgressBus`
     *    state; the entity's `lastErrorCode` (persisted by `UploadBGTaskHandler`
     *    on failure) supplies `errorCode`.
     *
     * Implementations MUST NOT fire snackbars off this flow — it populates the
     * LIST only. The transient snackbar path ([observe]) stays separate to
     * avoid a ghost-snackbar regression for historical failures on cold start.
     */
    fun observeActivity(): Flow<List<UploadActivity>>

    /**
     * R5.2d — running-progress flow. Emits a [UploadRunningProgress] each time
     * a Worker / BGTask publishes a chunk-progress update. Surfaced to
     * [BatchUploadAggregator.onProgress] so the
     * [BatchUploadProgressSheet] rows advance from `Queued` to `Uploading`
     * with a live fraction (instead of staying stuck on `Queued` until the
     * terminal event arrives, which used to be R5.2d's most visible bug
     * on a real device).
     *
     * Implementations MUST NOT re-emit historical RUNNING WorkInfo on the
     * first emission — only Workers actively running in this app session
     * are interesting. The aggregator no-ops for uploadIds it doesn't know,
     * so a stale RUNNING emission would be harmless but noisy.
     */
    fun observeRunning(): Flow<UploadRunningProgress>
}

/**
 * R5.2d — per-row running progress sample emitted by [UploadProgressSource]
 * during a Worker / BGTask chunk loop. Surfaced to the VM as
 * `aggregator.onProgress(uploadId, fraction)`.
 *
 * W5a — [sizeBytes] and [parentId] let the Sync transfer row render
 * "folder · size · percent". Both are nullable because not every platform
 * producer can populate them on every emission (e.g. a RUNNING WorkInfo
 * recovered without its `PendingUpload` row, or a BGTask drain that only
 * carries the chunk fraction). Consumers MUST tolerate `null`:
 *  - `sizeBytes == null` → render no size segment (or "—").
 *  - `parentId == null` → render no folder segment; the VM resolves
 *    `parentId` → folder display name via `FileRepository.getItem(parentId)`.
 */
data class UploadRunningProgress(
    val uploadId: String,
    val displayName: String,
    val fraction: Float,
    val sizeBytes: Long? = null,
    val parentId: String? = null,
)

/**
 * ViewModel-facing wrapper around the platform [UploadProgressSource].
 *
 * Plain `class` (not `expect`) so the same instance is constructed in
 * commonMain by Koin; the underlying [source] is the platform-specific
 * piece. Lives next to the source so the import surface for callers is a
 * single `UploadProgressObserver`.
 */
class UploadProgressObserver(private val source: UploadProgressSource) {

    /**
     * Cold Flow of [UploadTerminalEvent]s emitted as Worker / BGTask
     * uploads reach a terminal state. Each upload emits AT MOST one event
     * per Worker run; transient retries do NOT emit (only the final
     * SUCCEEDED / FAILED transition does).
     */
    fun observe(): Flow<UploadTerminalEvent> = source.observe()

    /** R5.2d — running per-row progress. See [UploadProgressSource.observeRunning]. */
    fun observeRunning(): Flow<UploadRunningProgress> = source.observeRunning()

    /** W5a — durable activity feed. See [UploadProgressSource.observeActivity]. */
    fun observeActivity(): Flow<List<UploadActivity>> = source.observeActivity()
}

/**
 * W5a (ADR-017) — one durable upload-activity row for the Sync feed. Derived
 * from a `pending_uploads` entity joined with its live platform work-state, so
 * it survives process death (the live [UploadTerminalEvent] / [UploadRunningProgress]
 * streams do not).
 *
 * A `SUCCEEDED` upload is never represented here: success deletes the
 * `pending_uploads` row, so any surviving row is Queued, Uploading, or Failed.
 *
 * @property uploadId server-issued session id (PK of the durable row).
 * @property displayName human-readable file name.
 * @property sizeBytes plaintext size for the "folder · size · percent" row;
 *   `null` when not yet known (it always is, from the entity's `plaintextSize`,
 *   but kept nullable to match [UploadRunningProgress] and tolerate future
 *   producers that can't populate it).
 * @property parentId destination folder id; `null` for root. The VM resolves
 *   it to a folder display name via `FileRepository`.
 * @property status [UploadActivityStatus] classified from the live work-state.
 * @property fraction `0f..1f` progress; `0f` for Queued, the live value for
 *   Uploading, and the last-known value (or `0f`) for Failed.
 * @property errorCode the persisted [UploadError.toErrorCode] string when
 *   [status] is [UploadActivityStatus.Failed]; `null` otherwise. The UI maps
 *   it back to a message via `uploadErrorCodeToUiText(errorCode)`.
 */
data class UploadActivity(
    val uploadId: String,
    val displayName: String,
    val sizeBytes: Long? = null,
    val parentId: String? = null,
    val status: UploadActivityStatus,
    val fraction: Float = 0f,
    val errorCode: String? = null,
)

/**
 * W5a (ADR-017) — durable classification of an [UploadActivity] row against
 * its live platform work-state. `Uploading` is the only state carrying a
 * meaningful [UploadActivity.fraction]; `Failed` is the only state carrying an
 * [UploadActivity.errorCode]. `Queued` covers ENQUEUED/BLOCKED workers (the
 * state that the live-only feed could never surface — closing bug 3).
 */
enum class UploadActivityStatus {
    Queued,
    Uploading,
    Failed,
}

/**
 * Terminal-state event for a Worker-driven upload. Surfaced to the
 * ViewModel so it can dispatch the matching `FileBrowserUploadEvent`
 * snackbar (`UploadCompleted` / `UploadFailed`).
 */
sealed interface UploadTerminalEvent {

    /** Server-issued `uploadId` the event corresponds to. */
    val uploadId: String

    /** Human-readable file name for the snackbar copy. */
    val displayName: String

    data class Completed(
        override val uploadId: String,
        override val displayName: String,
    ) : UploadTerminalEvent

    /**
     * Worker reached `Result.failure()`. [error] is the best-effort mapped
     * domain reason; `null` when the failure outputData carried no
     * `errorKey` (e.g. `WorkInfo.State.FAILED` after the Worker was killed
     * outside of a normal `Result.failure` return). The VM falls back to a
     * generic snackbar copy in that case.
     */
    data class Failed(
        override val uploadId: String,
        override val displayName: String,
        val error: UploadError?,
    ) : UploadTerminalEvent
}
