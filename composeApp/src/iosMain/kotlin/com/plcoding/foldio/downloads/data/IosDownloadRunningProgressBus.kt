package com.plcoding.foldio.downloads.data

import com.plcoding.foldio.core.data.transfer.TransferPillSnapshot
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Download analog of [com.plcoding.foldio.upload.data.IosUploadRunningProgressBus.active] — a durable,
 * cold-readable "which download is transferring right now" signal used solely to feed the iOS 26
 * `BGContinuedProcessingTask` progress pill.
 *
 * [IosDownloadEngine.onProgress] (driven by the background URLSession `didWriteData` delegate) emits a
 * [TransferPillSnapshot] here; the engine clears it on a terminal (`onBytesLanded` / `markFailed`). The
 * pill observer ([com.plcoding.foldio.downloads.data.IosDownloadPillBGTaskHandler]) polls
 * [active] — so it merely REFLECTS the out-of-process transfer, never drives it.
 *
 * Single-active model: like the upload side, iOS surfaces one aggregate pill, so the bus tracks the
 * most-recently-progressing file. A [clear] only nulls the signal when it still belongs to the file
 * that finished (guards against a stale clear from a slower sibling).
 */
@OptIn(ExperimentalForeignApi::class)
internal object IosDownloadRunningProgressBus {

    private var activeFileId: String? = null

    private val _active = MutableStateFlow<TransferPillSnapshot?>(null)

    /** Read side — polled by the download pill observer. */
    val active: StateFlow<TransferPillSnapshot?> = _active.asStateFlow()

    fun emit(fileId: String, displayName: String, fraction: Float) {
        activeFileId = fileId
        _active.value = TransferPillSnapshot(title = displayName, fraction = fraction.coerceIn(0f, 1f))
    }

    /** Null the signal only if [fileId] is still the active one (a settled file, not a stale sibling). */
    fun clear(fileId: String) {
        if (activeFileId == fileId) {
            activeFileId = null
            _active.value = null
        }
    }
}
