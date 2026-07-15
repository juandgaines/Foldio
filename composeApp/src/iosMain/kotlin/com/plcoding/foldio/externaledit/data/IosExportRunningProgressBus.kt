package com.plcoding.foldio.externaledit.data

import com.plcoding.foldio.core.data.transfer.TransferPillSnapshot
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Export analog of [com.plcoding.foldio.downloads.data.IosDownloadRunningProgressBus] — a durable,
 * cold-readable "which #298 Files-Downloads export is transferring right now" signal used solely to
 * feed the iOS 26 `BGContinuedProcessingTask` progress pill.
 *
 * [IosExportEngine.onProgress] (driven by the background URLSession `didWriteData` delegate) emits a
 * [TransferPillSnapshot] here; the engine clears it on a terminal (`onBytesLanded` — the network
 * transfer is done, decrypt follows — or `markFailed`). The pill observer
 * ([IosExportPillBGTaskHandler]) polls [active], so it merely REFLECTS the out-of-process transfer,
 * never drives it.
 *
 * Single-active model: like the download side, iOS surfaces one aggregate pill, so the bus tracks the
 * most-recently-progressing export. A [clear] only nulls the signal when it still belongs to the job
 * that settled (guards against a stale clear from a slower sibling). Keyed by `jobId` (the export's
 * identity), not `fileId` — two exports of the same file are distinct jobs.
 */
@OptIn(ExperimentalForeignApi::class)
internal object IosExportRunningProgressBus {

    private var activeJobId: String? = null

    private val _active = MutableStateFlow<TransferPillSnapshot?>(null)

    /** Read side — polled by the export pill observer. */
    val active: StateFlow<TransferPillSnapshot?> = _active.asStateFlow()

    fun emit(jobId: String, displayName: String, fraction: Float) {
        activeJobId = jobId
        _active.value = TransferPillSnapshot(title = displayName, fraction = fraction.coerceIn(0f, 1f))
    }

    /** Null the signal only if [jobId] is still the active one (a settled job, not a stale sibling). */
    fun clear(jobId: String) {
        if (activeJobId == jobId) {
            activeJobId = null
            _active.value = null
        }
    }
}
