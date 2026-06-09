package com.plcoding.foldio.upload.data

/**
 * Storage abstraction for the temp ciphertext buffer produced by R5.1's
 * two-pass encrypted-upload pipeline.
 *
 * Pass 1 writes `chunkCount` wire-format chunks (`nonce ‖ ciphertext ‖ tag`)
 * to the store sequentially, then Pass 2 reads them back in order during
 * the `PUT /uploads/{id}/chunks/{idx}` loop. The store does NOT need to
 * know about chunk boundaries — it is an append-then-random-read buffer
 * keyed by an upload-scoped identifier.
 *
 * Production wiring (R5.2c):
 *
 * - Android — `AndroidFileTempCipherStore` under
 *   `Context.filesDir/upload_temp_cipher/<uploadId>.bin`. Manually deleted
 *   via [delete] on success / cancel.
 * - iOS — `IosFileTempCipherStore` under
 *   `NSDocumentDirectory/upload_temp_cipher/<uploadId>.bin`. Same lifecycle.
 *
 * `filesDir` / `NSDocumentDirectory` (not `cacheDir` / `NSTemporaryDirectory`)
 * because the OS can reclaim cache content under storage pressure mid-flight,
 * which would invalidate an in-progress upload's persisted chunks.
 *
 * For test seams, `commonTest` provides `InMemoryTempCipherStore` — see
 * `composeApp/src/commonTest/kotlin/com/plcoding/foldio/upload/data/InMemoryTempCipherStore.kt`.
 * It is NOT bound in production DI as of R5.2c per ADR-013.
 */
interface TempCipherStore {

    /**
     * Allocates a fresh storage slot. Returns an opaque handle (typically
     * the absolute file path on the platform) that is persisted in
     * `pending_uploads.temporaryCipherFilePath`.
     */
    suspend fun allocate(uploadId: String): String

    /** Appends [bytes] to the slot at [handle]. */
    suspend fun append(handle: String, bytes: ByteArray)

    /** Reads exactly [length] bytes from [handle] starting at [offset]. */
    suspend fun read(handle: String, offset: Long, length: Int): ByteArray

    /** Total bytes currently written to [handle]. */
    suspend fun size(handle: String): Long

    /** Deletes the slot. Idempotent. */
    suspend fun delete(handle: String)

    /**
     * Lists handles for every temp blob currently on disk (same `file://…`
     * shape as [allocate] returns). Empty if the directory is absent. Used by
     * the cold-start orphan sweep (Gap C) to find blobs whose
     * `pending_uploads` row has vanished.
     */
    suspend fun listHandles(): List<String>

    /**
     * Last-modified time of the blob at [handle] in epoch millis, or null if
     * the blob is gone / unreadable. The sweep uses this for a safety-floor so
     * a blob written between [allocate] and the `pending_uploads` upsert (no
     * row yet) is not mistaken for an orphan.
     */
    suspend fun lastModifiedEpochMs(handle: String): Long?
}
