package com.plcoding.foldio.downloads.domain

/**
 * Program-scaffold stub (ADR-019). Minimal domain view of one tracked download,
 * projected into the Sync activity feed (ADR-018) and listed on the Offline
 * Files screen. The Downloads feature (W5b) OWNS the final shape and may ADD
 * fields (additive changes won't break the External-Edit consumer, which reads
 * only [fileId]/[versionId]/[state]); it should not remove these.
 */
data class DownloadStatus(
    val fileId: String,
    val versionId: String,
    val displayName: String,
    val state: DownloadState,
    /** 0f..1f while [DownloadState.DOWNLOADING]; 0f otherwise. */
    val progressFraction: Float = 0f,
    /** Plaintext byte size when known (for the row metadata); null otherwise. */
    val sizeBytes: Long? = null,
)

/**
 * Lifecycle of a download. Closed enum so renderers `when` exhaustively.
 * `COMPLETED` = ciphertext cached at rest and openable via decrypt-on-access.
 */
enum class DownloadState {
    QUEUED,
    DOWNLOADING,
    PAUSED,
    COMPLETED,
    FAILED,
}
