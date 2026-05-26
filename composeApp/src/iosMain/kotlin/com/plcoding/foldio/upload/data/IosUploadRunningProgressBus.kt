package com.plcoding.foldio.upload.data

import com.plcoding.foldio.upload.domain.UploadTerminalEvent

import com.plcoding.foldio.upload.domain.UploadRunningProgress

import com.plcoding.foldio.upload.domain.UploadProgressSource

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * R5.2d — in-process running-progress bus that bridges the iOS
 * `BGContinuedProcessingTask` handler's per-chunk progress updates to the
 * foreground [IosUploadProgressSource] observer.
 *
 * Mirrors the sibling [IosUploadTerminalEventBus] (same singleton scope,
 * same `replay = 0` contract, same `tryEmit` write side) but carries
 * [UploadRunningProgress] samples instead of terminal events. The handler
 * writes a sample after every per-row chunk completes; the foreground
 * `FileBrowserViewModel.onStart` collects them and feeds
 * `BatchUploadAggregator.onProgress(uploadId, fraction)` so sheet rows
 * advance from `Queued` to `Uploading` with a live fraction.
 *
 * `extraBufferCapacity = 128` covers a full R5.2d batch
 * (`MAX_BATCH_FILES = 50`) where each row can publish ~2-3 progress
 * samples between subscriber polling boundaries. Sized above the
 * terminal-event bus (which is 64) because per-chunk samples are far more
 * frequent than terminal events.
 */
internal object IosUploadRunningProgressBus {

    private val _samples = MutableSharedFlow<UploadRunningProgress>(
        replay = 0,
        extraBufferCapacity = 128,
    )

    /** Read side — consumed by [IosUploadProgressSource.observeRunning]. */
    val samples: Flow<UploadRunningProgress> = _samples.asSharedFlow()

    /**
     * W5a (ADR-017) — durable "which upload is being drained right now"
     * signal, distinct from the `replay = 0` [samples] stream above.
     *
     * iOS drains `pending_uploads` one row at a time inside a single
     * `BGContinuedProcessingTask` (single-active-upload model — there is no
     * iOS analog of WorkManager's `ENQUEUED`/`RUNNING` per-worker state
     * machine). The durable [IosUploadProgressSource.observeActivity] feed
     * needs to classify rows as `Uploading` vs `Queued`, but the
     * sample stream can't answer "is X active?" on a cold subscribe because
     * its replay buffer is empty (intentionally — see [samples]).
     *
     * This `StateFlow` is the cold-readable answer: [UploadBGTaskHandler]
     * sets it to the active row's latest sample while that row is draining
     * and clears it to `null` when the row settles (or the drain ends). A
     * fresh `observeActivity` subscriber reads the current value
     * immediately, so the active row renders `Uploading` (+ its live
     * fraction) and every other surviving row renders `Queued` / `Failed`.
     */
    private val _active = MutableStateFlow<UploadRunningProgress?>(null)

    /** Read side — consumed by [IosUploadProgressSource.observeActivity]. */
    val active: StateFlow<UploadRunningProgress?> = _active.asStateFlow()

    /**
     * Write side — called from [UploadBGTaskHandler] after each chunk
     * publishes via `setProgress(...)`. `tryEmit` is the non-suspending
     * variant; overflow drops samples (acceptable — the next sample
     * supersedes anyway, the aggregator clamps to monotonic fractions).
     *
     * Also updates the durable [active] signal so a cold `observeActivity`
     * subscriber can classify this row as `Uploading` — the two writes
     * stay in lock-step (every sample is for the single in-flight row).
     */
    fun emit(sample: UploadRunningProgress) {
        _samples.tryEmit(sample)
        _active.value = sample
    }

    /**
     * Marks the drain as idle — called by [UploadBGTaskHandler] when a row
     * settles (success/failure) and before moving to the next row, and once
     * more when the whole drain pass ends. Clears the durable [active]
     * signal so the just-settled row no longer renders `Uploading` in the
     * [IosUploadProgressSource.observeActivity] feed (it reclassifies to
     * `Queued` if still pending, `Failed` if `lastErrorCode` was persisted,
     * or disappears if the row was deleted on success).
     */
    fun clearActive() {
        _active.value = null
    }
}
