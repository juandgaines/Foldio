package com.plcoding.foldio.core.domain.crypto

/**
 * Streaming SHA-256 digest over the assembled ciphertext of an upload.
 *
 * Used by the R5.1 upload pipeline to compute `expectedCiphertextSha256` (sent
 * to `/uploads/initiate`) and `fileChecksum` (sent to `/uploads/complete`) —
 * both are SHA-256 over the concatenation of every chunk's wire-format bytes
 * (`nonce ‖ ciphertext ‖ tag`) **in chunk-index order**.
 *
 * Order-sensitive: feeding the same encrypted bytes in a different order
 * produces a different digest (this is the whole point of the running
 * digest — it certifies the assembled ciphertext bit-for-bit).
 *
 * Not thread-safe — instantiate one per upload coroutine.
 */
expect class CiphertextDigest() {

    /**
     * Feed [bytes] to the running digest. Call once per chunk, in order.
     */
    fun update(bytes: ByteArray)

    /**
     * Finalize the digest and return the 64-character lowercase hex string.
     * After [final] the instance must not be reused (calling [update] or
     * [final] again is undefined behaviour). The wire-format value carries
     * no `sha256:` prefix — the upload DTO mappers add the prefix where the
     * backend requires it.
     */
    fun final(): String
}

/**
 * One-shot SHA-256 over [bytes] returning 64 lowercase hex chars (no
 * `sha256:` prefix). Used for the `X-Chunk-Checksum` header per chunk —
 * not the running ciphertext digest used at initiate/complete.
 */
fun sha256Hex(bytes: ByteArray): String =
    CiphertextDigest().apply { update(bytes) }.final()
