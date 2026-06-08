package com.plcoding.foldio.downloads.domain

import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.Result

/**
 * The decrypt-on-access entry point both Downloads (W5b) and External-Edit (D)
 * call (R5.4 / ADR-019): resolve a presigned URL, fetch the encrypted envelope,
 * and decrypt it to plaintext in one step.
 *
 *  - Downloads caches the ciphertext at rest, then calls a decryptor at open
 *    time; it can also use this resolver for the one-shot fetch+decrypt of a
 *    not-yet-cached file.
 *  - External-Edit decrypts to a temp file for the OS editor.
 *
 * Plaintext is returned only to the immediate caller and is never logged.
 */
interface FileContentResolver {

    /**
     * Fetches and decrypts the [versionId] envelope of [fileId] to plaintext.
     *
     * Handles the 15-minute presigned-URL TTL by re-requesting the URL once if
     * the S3 fetch reports it expired (403/404), then retrying the fetch. The
     * plaintext size is derived from the envelope by `FileDecryptor` — callers
     * do NOT pass it (the item's stored size is the encrypted envelope size,
     * not the cleartext length).
     */
    suspend fun loadPlaintext(
        fileId: String,
        versionId: String,
    ): Result<ByteArray, DataError>

    /**
     * Like [loadPlaintext], but also returns the encrypted envelope + the
     * per-version `wrappedDek` — required by `ExternalEditCoordinator`'s warm-
     * cache side-effect (ADR-026 Phase C). The plaintext is what the editor
     * reads; the `(ciphertext, wrappedDek)` pair is written to
     * [com.plcoding.foldio.externaledit.domain.EditEnvelopeCacheStore] so the
     * next Edit-open of the same `(fileId, versionId)` can decrypt offline.
     *
     * Same URL-refresh + decrypt semantics as [loadPlaintext].
     */
    suspend fun loadEnvelopeAndPlaintext(
        fileId: String,
        versionId: String,
    ): Result<EnvelopeAndPlaintext, DataError>
}

/**
 * Triple returned by [FileContentResolver.loadEnvelopeAndPlaintext]: the
 * encrypted ZK envelope (per-chunk `nonce ‖ ciphertext ‖ tag` bytes the
 * `EditEnvelopeCacheStore` persists), the per-version `wrappedDek` (the AES-
 * GCM seal of the DEK under the user's masterKey — ADR-023, persisted next
 * to the bytes), and the decrypted plaintext (passed to the editor; NEVER
 * written to disk by the resolver itself).
 */
data class EnvelopeAndPlaintext(
    val ciphertext: ByteArray,
    val wrappedDek: String,
    val plaintext: ByteArray,
) {
    // ByteArray-bearing data class needs structural equality to avoid the
    // accidental reference-equality from auto-generated equals/hashCode.
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is EnvelopeAndPlaintext) return false
        if (wrappedDek != other.wrappedDek) return false
        if (!ciphertext.contentEquals(other.ciphertext)) return false
        if (!plaintext.contentEquals(other.plaintext)) return false
        return true
    }

    override fun hashCode(): Int {
        var result = ciphertext.contentHashCode()
        result = 31 * result + wrappedDek.hashCode()
        result = 31 * result + plaintext.contentHashCode()
        return result
    }
}
