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
}
