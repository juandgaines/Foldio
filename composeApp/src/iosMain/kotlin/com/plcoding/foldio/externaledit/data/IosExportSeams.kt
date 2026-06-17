package com.plcoding.foldio.externaledit.data

/**
 * Thin seams the #298 [IosExportEngine] depends on so its durable-state-machine
 * logic is unit-testable without a live UIKit / `NSURLSession` /
 * `UNUserNotificationCenter` runtime (none of which exist in a headless
 * `iosSimulatorArm64Test`). The production impls are the concrete
 * [IosExportUrlSession] / [IosDownloadsFolderWriter] / [IosExportNotifier]; a
 * test supplies fakes.
 */

/** Starts a background ciphertext download; returns the OS task id (or NO_TASK). */
internal interface ExportTransfer {
    fun startDownload(url: String): Long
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
