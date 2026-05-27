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
     * the S3 fetch reports it expired (403/404), then retrying the fetch.
     *
     * @param plaintextSize Cleartext byte count (from `FileVersionDto`),
     *   required to split the envelope on the upload chunk boundary.
     */
    suspend fun loadPlaintext(
        fileId: String,
        versionId: String,
        plaintextSize: Long,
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
        plaintextSize: Long,
    ): Result<ByteArray, DataError> {
        val ciphertext = when (val fetched = fetchWithUrlRefresh(fileId, versionId)) {
            is Result.Success -> fetched.data
            is Result.Failure -> return Result.Failure(fetched.error)
        }
        logger.info(
            tag = TAG,
            message = "loadPlaintext: fetched envelope=${ciphertext.size} bytes, " +
                "decrypting with plaintextSize=$plaintextSize (fileId=$fileId versionId=$versionId)",
        )

        return try {
            Result.Success(
                fileDecryptor.decrypt(fileId, versionId, plaintextSize, ciphertext),
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: DecryptionException) {
            // Map decrypt failures onto the shared DataError surface. A locked
            // vault is an auth/session problem; a corrupt envelope is a local
            // integrity failure (re-download). No plaintext or key in the log —
            // but the reason + the decryptor's size detail ARE logged: a
            // MALFORMED_ENVELOPE message carries "envelope size X != expected Y
            // (plaintextSize=Z, chunkCount=N)", which tells us whether the
            // plaintextSize we were handed is wrong (the prime suspect).
            logger.warn(
                tag = TAG,
                message = "loadPlaintext: decrypt FAILED reason=${e.reason} — ${e.message} " +
                    "(envelope=${ciphertext.size}, plaintextSize=$plaintextSize, fileId=$fileId)",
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
     */
    private suspend fun fetchWithUrlRefresh(
        fileId: String,
        versionId: String,
    ): Result<ByteArray, DataError> {
        val firstUrl = when (val r = apiService.getDownloadUrl(fileId, versionId)) {
            is Result.Success -> r.data
            is Result.Failure -> return Result.Failure(r.error)
        }

        when (val r = apiService.fetchCiphertext(firstUrl.url)) {
            is Result.Success -> return Result.Success(r.data)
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
        return apiService.fetchCiphertext(freshUrl.url)
    }

    private companion object {
        const val TAG = "FileContentResolver"
    }
}
