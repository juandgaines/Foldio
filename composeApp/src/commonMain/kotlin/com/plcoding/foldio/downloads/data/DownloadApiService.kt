package com.plcoding.foldio.downloads.data

import com.plcoding.foldio.core.data.network.NO_BODY_LOG_HEADER
import com.plcoding.foldio.core.data.network.get
import com.plcoding.foldio.core.data.network.platformSafeCall
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.downloads.data.dto.VersionDownloadUrlDto
import com.plcoding.foldio.downloads.data.dto.toDomain
import com.plcoding.foldio.downloads.domain.DownloadUrlInfo
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.headers
import io.ktor.client.request.url
import io.ktor.client.statement.HttpResponse

/**
 * Ktor client for the encrypted-download path (R5.4 / ADR-019). Two calls:
 *
 *  1. [getDownloadUrl] — `GET /content-items/{fileId}/versions/{versionId}/download-url`,
 *     a small JSON response carrying a 15-minute presigned S3 URL.
 *  2. [fetchCiphertext] — fetches the presigned URL's bytes (the encrypted
 *     envelope: per chunk `nonce ‖ ciphertext ‖ tag`). The caller passes those
 *     bytes to [com.plcoding.foldio.core.domain.crypto.FileDecryptor].
 *
 * On a 15-minute-expiry 403/404 from S3 the caller re-requests via
 * [getDownloadUrl] and retries the fetch.
 *
 * The version-specific endpoint is used (not `GET /files/{id}/download`, which
 * serves only the current version) because both consumers — Downloads and
 * External-Edit — already know the `versionId` they want and may pin an older
 * version.
 */
internal open class DownloadApiService(
    private val httpClient: HttpClient,
) {

    open suspend fun getDownloadUrl(
        fileId: String,
        versionId: String,
    ): Result<DownloadUrlInfo, DataError> {
        val result: Result<VersionDownloadUrlDto, DataError.Remote> = httpClient.get(
            route = "/content-items/$fileId/versions/$versionId/download-url",
        )
        return when (result) {
            is Result.Success -> Result.Success(result.data.toDomain())
            is Result.Failure -> Result.Failure(result.error)
        }
    }

    /**
     * Fetches the raw ciphertext envelope from a presigned S3 [url] (absolute,
     * not a backend-relative route).
     *
     * Sets [NO_BODY_LOG_HEADER] so the Ktor Logging plugin skips this request —
     * at `LogLevel.BODY` the plugin drains the whole body into a String, which
     * OOMs on a multi-MB / GB envelope (same hazard as chunk uploads; see
     * `HttpClientFactory`). The header is stripped before the wire send by the
     * filter contract; it exists only as a logging marker.
     */
    open suspend fun fetchCiphertext(url: String): Result<ByteArray, DataError> {
        val result: Result<ByteArray, DataError.Remote> = platformSafeCall(
            execute = {
                httpClient.get {
                    url(url)
                    headers { append(NO_BODY_LOG_HEADER, "1") }
                }
            },
            handleResponse = { response: HttpResponse ->
                when (response.status.value) {
                    in 200..299 -> Result.Success(response.body<ByteArray>())
                    // S3 presigned URL expired (15-min TTL) — caller re-requests.
                    401 -> Result.Failure(DataError.Remote.UNAUTHORIZED)
                    403 -> Result.Failure(DataError.Remote.FORBIDDEN)
                    404 -> Result.Failure(DataError.Remote.NOT_FOUND)
                    408 -> Result.Failure(DataError.Remote.REQUEST_TIMEOUT)
                    429 -> Result.Failure(DataError.Remote.TOO_MANY_REQUESTS)
                    500 -> Result.Failure(DataError.Remote.SERVER_ERROR)
                    503 -> Result.Failure(DataError.Remote.SERVICE_UNAVAILABLE)
                    else -> Result.Failure(DataError.Remote.UNKNOWN)
                }
            },
        )
        return when (result) {
            is Result.Success -> Result.Success(result.data)
            is Result.Failure -> Result.Failure(result.error)
        }
    }
}
