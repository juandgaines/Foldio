package com.plcoding.foldio.downloads.data

import com.plcoding.foldio.core.domain.crypto.DecryptionException
import com.plcoding.foldio.core.domain.crypto.FileDecryptor
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.core.logging.FoldioLogger
import kotlinx.coroutines.CancellationException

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
     * plaintext size is derived from the envelope by [FileDecryptor] — callers
     * do NOT pass it (the item's stored size is the encrypted envelope size,
     * not the cleartext length).
     */
    suspend fun loadPlaintext(
        fileId: String,
        versionId: String,
    ): Result<ByteArray, DataError>
}

internal class DefaultFileContentResolver(
    private val apiService: DownloadApiService,
    private val fileDecryptor: FileDecryptor,
    private val logger: FoldioLogger,
) : FileContentResolver {

    override suspend fun loadPlaintext(
        fileId: String,
        versionId: String,
    ): Result<ByteArray, DataError> {
        val fetched = fetchWithUrlRefresh(fileId, versionId)
        val (ciphertext, wrappedDek) = when (fetched) {
            is Result.Success -> fetched.data.ciphertext to fetched.data.wrappedDek
            is Result.Failure -> return Result.Failure(fetched.error)
        }
        logger.info(
            tag = TAG,
            message = "loadPlaintext: fetched envelope=${ciphertext.size} bytes, decrypting " +
                "(fileId=$fileId versionId=$versionId)",
        )

        return try {
            Result.Success(
                fileDecryptor.decrypt(fileId, versionId, wrappedDek, ciphertext),
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: DecryptionException) {
            // Map decrypt failures onto the shared DataError surface. A locked
            // vault is an auth/session problem; a corrupt envelope is a local
            // integrity failure (re-download). No plaintext or key in the log —
            // but the reason + the decryptor's size detail ARE logged: a
            // MALFORMED_ENVELOPE message carries "envelope size X..." which
            // tells us whether the envelope is the wrong shape for the
            // decrypt geometry (the prime suspect when callers used to pass
            // the encrypted size as `plaintextSize`).
            logger.warn(
                tag = TAG,
                message = "loadPlaintext: decrypt FAILED reason=${e.reason} — ${e.message} " +
                    "(envelope=${ciphertext.size}, fileId=$fileId)",
            )
            when (e.reason) {
                DecryptionException.Reason.VAULT_LOCKED ->
                    Result.Failure(DataError.Remote.UNAUTHORIZED)
                DecryptionException.Reason.MALFORMED_ENVELOPE,
                DecryptionException.Reason.INTEGRITY ->
                    Result.Failure(DataError.Local.UNKNOWN)
            }
        }
    }

    /**
     * Fetches the ciphertext, transparently re-requesting the presigned URL
     * once if the first fetch reports it expired. The 15-min TTL can lapse
     * between minting the URL and starting a large fetch (or on resume).
     *
     * Returns both the ciphertext bytes and the per-version `wrappedDek` from
     * the download-url response (ADR-023) so [loadPlaintext] can unwrap the
     * DEK at decrypt time.
     */
    private suspend fun fetchWithUrlRefresh(
        fileId: String,
        versionId: String,
    ): Result<FetchedEnvelope, DataError> {
        val firstUrl = when (val r = apiService.getDownloadUrl(fileId, versionId)) {
            is Result.Success -> r.data
            is Result.Failure -> return Result.Failure(r.error)
        }

        when (val r = apiService.fetchCiphertext(firstUrl.url)) {
            is Result.Success -> return Result.Success(
                FetchedEnvelope(ciphertext = r.data, wrappedDek = firstUrl.wrappedDek),
            )
            is Result.Failure -> {
                val expired = r.error == DataError.Remote.FORBIDDEN ||
                    r.error == DataError.Remote.NOT_FOUND
                if (!expired) return Result.Failure(r.error)
                // Fall through to one re-request + retry.
            }
        }

        val freshUrl = when (val r = apiService.getDownloadUrl(fileId, versionId)) {
            is Result.Success -> r.data
            is Result.Failure -> return Result.Failure(r.error)
        }
        return when (val r = apiService.fetchCiphertext(freshUrl.url)) {
            is Result.Success -> Result.Success(
                FetchedEnvelope(ciphertext = r.data, wrappedDek = freshUrl.wrappedDek),
            )
            is Result.Failure -> Result.Failure(r.error)
        }
    }

    /** Ciphertext envelope + the per-version DEK envelope needed to decrypt it. */
    private data class FetchedEnvelope(
        val ciphertext: ByteArray,
        val wrappedDek: String,
    )

    private companion object {
        const val TAG = "FileContentResolver"
    }
}
