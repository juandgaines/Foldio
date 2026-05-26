package com.plcoding.foldio.upload.data

import com.plcoding.foldio.upload.domain.UploadTerminalEvent

import com.plcoding.foldio.upload.domain.UploadRunningProgress

import com.plcoding.foldio.upload.domain.UploadProgressSource

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow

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
     * Write side — called from [UploadBGTaskHandler] after each chunk
     * publishes via `setProgress(...)`. `tryEmit` is the non-suspending
     * variant; overflow drops samples (acceptable — the next sample
     * supersedes anyway, the aggregator clamps to monotonic fractions).
     */
    fun emit(sample: UploadRunningProgress) {
        _samples.tryEmit(sample)
    }
}
