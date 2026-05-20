package com.plcoding.foldio.upload.domain

/**
 * Snapshot of in-progress upload progress for ViewModel consumption.
 *
 * R5.1 emits these from [UploadRepository.observeProgress]; R5.2 wires the
 * Worker side that publishes to the same flow. For R5.1's repository-only
 * scope the flow is fed directly from `UploadRepositoryImpl` as it walks
 * the chunk loop.
 */
data class UploadProgress(
    val uploadId: String,
    val totalChunks: Int,
    val completedChunks: Int,
    val phase: Phase,
) {
    enum class Phase {
        /** Encrypting plaintext → temp ciphertext file, computing digest. */
        ENCRYPTING,

        /** `/uploads/initiate` in flight. */
        INITIATING,

        /** Streaming encrypted chunks. */
        UPLOADING,

        /** `/uploads/{id}/complete` in flight. */
        FINALIZING,

        /** Terminal: server returned success. */
        DONE,
    }
}
