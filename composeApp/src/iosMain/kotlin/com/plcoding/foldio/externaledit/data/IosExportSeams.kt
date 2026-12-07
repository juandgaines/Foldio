package com.plcoding.foldio.externaledit.data

/**
 * Thin seams the #298 [IosExportEngine] depends on so its durable-state-machine
 * logic is unit-testable without a live UIKit / `NSURLSession` /
 * `UNUserNotificationCenter` runtime (none of which exist in a headless
 * `iosSimulatorArm64Test`). The production impls are the concrete
 * [IosExportUrlSession] / [IosDownloadsFolderWriter] / [IosExportNotifier]; a
 * test supplies fakes.
 */

/** Two-step so the engine can persist the task id before the transfer starts. */
internal interface ExportTransfer {
    /** Creates a background ciphertext download WITHOUT starting it; returns its id (or NO_TASK). */
    suspend fun createDownload(url: String): Long

    /** Starts a task previously created by [createDownload]. */
    suspend fun resume(taskId: Long)

    /** OS task ids of every still-in-flight transfer (from `getAllTasksWithCompletionHandler`), so the
     *  foreground resume scan skips AWAITING_BYTES rows a live task still carries (no restart). */
    suspend fun activeTaskIds(): Set<Long>

    /** Cancel every in-flight export transfer. Best-effort — invoked when the user cancels the
     *  progress pill (via [IosExportEngine.cancelAllTransfers]). */
    suspend fun cancelAll()
}

/**
 * Streams finished plaintext into the Files-exposed Downloads dir. The sink
 * opens a `.partial` destination, hands a chunk-`appender` to [produce], and on
 * normal return atomically publishes the file — so RAM stays bounded to one
 * chunk and a crash mid-write never leaves a truncated file. Returns the final
 * path, or null on any I/O failure (the producer's exceptions propagate so the
 * caller can map decrypt failures distinctly).
 */
internal interface ExportPlaintextSink {
    suspend fun writeStreaming(
        displayName: String,
        produce: suspend (appender: suspend (buf: ByteArray, len: Int) -> Unit) -> Unit,
    ): String?
}

/** Posts the user-facing progress / completion / failure notifications. */
internal interface ExportNotifications {
    fun postProgress(jobId: String, displayName: String, percent: Int)
    fun postCompletion(jobId: String, displayName: String)
    fun postFailure(jobId: String, displayName: String)
}

/** iOS data protection state: false before the first unlock after a reboot, when keys can't be read. */
internal interface ProtectedDataAvailability {
    suspend fun isAvailable(): Boolean
}
