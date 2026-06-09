package com.plcoding.foldio.upload.data

/**
 * TEST-ONLY [TempCipherStore] implementation. Lives in `commonTest` per
 * PR #105 code review (juandgaines, comment id 3281181738) — test code
 * should not pollute production source.
 *
 * Production code uses `AndroidFileTempCipherStore` /
 * `IosFileTempCipherStore` (file-backed). See ADR-013 for the rationale —
 * in-memory chunks vanish on process death and break R5.2c Worker resume.
 *
 * Repository unit tests use this directly via `commonTest` source-set
 * visibility: `UploadRepositoryImplTest` constructs an `InMemoryTempCipherStore`
 * to exercise the full encrypted-upload code path with small synthetic
 * payloads without needing real file IO.
 */
class InMemoryTempCipherStore : TempCipherStore {

    private val store = mutableMapOf<String, ByteArray>()

    /**
     * Test-only — true while a handle's blob is still allocated. ADR-025
     * tests assert `present(handle)` after a recoverable initiate failure to
     * prove the temp ciphertext is preserved (not wiped).
     */
    fun present(handle: String): Boolean = store.containsKey(handle)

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
        lastModifiedByHandle.remove(handle)
    }

    /**
     * Test-controllable last-modified times keyed by handle. Tests set this to
     * exercise the orphan-sweep safety-floor (fresh vs old blobs). A present
     * handle with no override reports epoch 0 (i.e. ancient); an absent handle
     * reports null.
     */
    val lastModifiedByHandle: MutableMap<String, Long> = mutableMapOf()

    override suspend fun listHandles(): List<String> = store.keys.toList()

    override suspend fun lastModifiedEpochMs(handle: String): Long? =
        lastModifiedByHandle[handle] ?: store[handle]?.let { 0L }
}
