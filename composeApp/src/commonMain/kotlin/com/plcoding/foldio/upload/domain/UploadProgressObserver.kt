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
