package com.plcoding.foldio.upload.data

/**
 * Storage abstraction for the temp ciphertext file produced by the
 * encrypted-upload pipeline's first pass.
 *
 * The pipeline writes `chunkCount` wire-format chunks
 * (`nonce ‖ ciphertext ‖ tag`) to the store sequentially, then reads them
 * back in order during the upload phase. The store does NOT need to know
 * about chunk boundaries — it is an append-then-random-read buffer keyed
 * by an upload-scoped identifier.
 *
 * Platform actuals (R5.2):
 *
 * - Android — writes under `Context.cacheDir/uploads/<uploadId>.bin`. Cleared
 *   on app uninstall; manually deleted via [delete] on success / cancel.
 * - iOS — writes under `NSTemporaryDirectory()/uploads/<uploadId>.bin`. Same
 *   lifecycle.
 *
 * R5.1 ships only the interface + [InMemoryTempCipherStore]. Tests inject
 * the in-memory variant; production wiring lands in R5.2 alongside the
 * Worker.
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
}

/**
 * **R5.2 STUB — not for end-user uploads.**
 *
 * Transitional in-memory implementation bound by [UploadModule] until R5.2
 * lands the platform-backed stores (Android `cacheDir/uploads/<id>.bin`,
 * iOS `NSTemporaryDirectory()/uploads/<id>.bin`). With this binding active,
 * uploads larger than a few MB will OOM and resume-after-process-death is
 * impossible — the bytes only live in process memory.
 *
 * R5.2 swaps the Koin `single<TempCipherStore>` binding to the platform impl
 * in `androidMain` / `iosMain`. Until then, this exists so repository tests
 * + the in-app pipeline scaffolding can exercise the full code path with
 * small synthetic payloads.
 */
class InMemoryTempCipherStore : TempCipherStore {

    private val store = mutableMapOf<String, ByteArray>()

    override suspend fun allocate(uploadId: String): String {
        val handle = "mem://$uploadId"
        store[handle] = ByteArray(0)
        return handle
    }

    override suspend fun append(handle: String, bytes: ByteArray) {
        val current = store[handle] ?: error("unknown handle: $handle")
        store[handle] = current + bytes
    }

    override suspend fun read(handle: String, offset: Long, length: Int): ByteArray {
        val current = store[handle] ?: error("unknown handle: $handle")
        val start = offset.toInt()
        require(start >= 0 && start + length <= current.size) {
            "read [$offset, ${offset + length}) out of range [0, ${current.size})"
        }
        return current.copyOfRange(start, start + length)
    }

    override suspend fun size(handle: String): Long =
        (store[handle] ?: error("unknown handle: $handle")).size.toLong()

    override suspend fun delete(handle: String) {
        store.remove(handle)
    }
}
