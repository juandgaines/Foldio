package com.plcoding.foldio.downloads.data

import com.plcoding.foldio.core.data.network.NO_BODY_LOG_HEADER
import com.plcoding.foldio.core.data.network.get
import com.plcoding.foldio.core.data.network.platformSafeCall
import com.plcoding.foldio.core.data.paging.DataErrorException
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.downloads.data.dto.VersionDownloadUrlDto
import com.plcoding.foldio.downloads.data.dto.toDomain
import com.plcoding.foldio.core.domain.download.DownloadUrlInfo
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.HttpTimeoutConfig
import io.ktor.client.plugins.timeout
import io.ktor.client.request.get
import io.ktor.client.request.headers
import io.ktor.client.request.prepareGet
import io.ktor.client.request.url
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.HttpHeaders
import io.ktor.utils.io.readAvailable
import kotlinx.coroutines.channels.ProducerScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow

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
/**
 * One event in a *streaming* ranged ciphertext fetch (W5b / ADR-027), emitted
 * as a cold [kotlinx.coroutines.flow.Flow] so the repository resume loop owns
 * the write side — it appends each [Chunk] to the `.part` as it arrives (an
 * interrupted collect leaves real progress on disk, the whole point of
 * resumable download) without the service reaching back through callbacks.
 *
 * Emission order is always: exactly one [Header], then zero or more [Chunk]s.
 * Transport / HTTP errors are NOT events — they are thrown
 * ([DataErrorException] for a mapped HTTP status, or the underlying I/O
 * exception for a mid-stream drop) and mapped by the collector.
 */
internal sealed interface RangeEvent {

    /**
     * Always the first emission — the server's response to `Range: bytes=N-`,
     * carrying what the resume loop needs before any bytes land:
     *
     *  - [isFullRestart] — `200 OK`: the server ignored `Range` and is re-sending
     *    from byte 0. The collector truncates the `.part` (deletePartial) on this
     *    Header BEFORE the first [Chunk] appends, so the bytes land from offset 0.
     *  - [totalLength] — full envelope size when disclosed: `Content-Range` total
     *    on 206, `Content-Length` on 200, the start offset on 416. Null otherwise.
     *  - [alreadyComplete] — `416 Range Not Satisfiable`: the start is at/past the
     *    end, the `.part` already holds the whole envelope. No [Chunk] follows;
     *    the collector promotes the partial as-is.
     */
    data class Header(
        val isFullRestart: Boolean,
        val totalLength: Long?,
        val alreadyComplete: Boolean,
    ) : RangeEvent

    /** A window of ciphertext bytes destined straight for the `.part`. */
    class Chunk(val bytes: ByteArray) : RangeEvent
}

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
                    // Override the global 30s requestTimeoutMillis — a full
                    // multi-MB/GB envelope can't download within 30s. Infinite
                    // overall budget; the global socketTimeoutMillis (30s) still
                    // fails the transfer if the stream actually STALLS (no bytes).
                    timeout { requestTimeoutMillis = HttpTimeoutConfig.INFINITE_TIMEOUT_MS }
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

    /**
     * Fetches a *resumable* slice of the ciphertext envelope from a presigned S3
     * [url], starting at [startByte] (W5b / ADR-027). Sends
     * `Range: bytes=$startByte-` (open-ended — "from here to the end") so a
     * partially-downloaded `.part` can be completed across app-kill / reboot
     * without re-fetching what's already on disk.
     *
     * Status handling — the collector (the repository resume loop) drives its
     * append/restart/promote/refresh decision off the [RangeEvent.Header] flags
     * rather than re-inspecting HTTP codes:
     *
     *  - **206 Partial Content** — honoured Range. Emits `Header(isFullRestart =
     *    false, totalLength = Content-Range total)` then the body as [Chunk]s →
     *    collector *appends*.
     *  - **200 OK** — server ignored the Range and re-sent the whole envelope
     *    (some S3-compatible stores / proxies do this). Emits `Header(isFullRestart
     *    = true, totalLength = Content-Length)` then [Chunk]s → collector
     *    *restarts* the `.part` from byte 0 on the Header before appending.
     *  - **416 Range Not Satisfiable** — [startByte] is at/past the envelope
     *    end, i.e. the `.part` already holds everything. Emits a single
     *    `Header(alreadyComplete = true, totalLength = startByte)` and no
     *    [Chunk] → collector *promotes* the partial as-is.
     *  - **403 / 404** — the 15-minute presigned URL expired (same as
     *    [fetchCiphertext]). THROWS [DataErrorException] with `FORBIDDEN` /
     *    `NOT_FOUND` → collector refreshes the URL via [getDownloadUrl] and retries.
     *  - **401 / 408 / 429 / 500 / 503 / other** — THROWS [DataErrorException]
     *    with the same mapping as [fetchCiphertext] (transient remote errors the
     *    collector treats as retryable). A mid-stream socket drop throws the raw
     *    I/O exception out of [collect]; either way the bytes already appended
     *    survive on the `.part` for the next resume.
     *
     * Cold [Flow]: the request is issued (via [prepareGet] + `execute`, so the
     * body is consumed inside the response scope) only when collected, and the
     * collector's cancellation propagates straight into the HTTP read.
     * [channelFlow] (not plain `flow`) because Ktor's `execute` drains the body
     * on `Dispatchers.IO` — emitting from that off-collector context is exactly
     * what `channelFlow.send` is for (a plain `flow` would trip the
     * collect-context invariant). Keeps the [NO_BODY_LOG_HEADER] OOM guard
     * exactly as [fetchCiphertext] does — a ranged slice is still potentially
     * multi-MB and must never be drained into a log String.
     */
    open fun fetchCiphertextRangeStreaming(
        url: String,
        startByte: Long,
    ): Flow<RangeEvent> = channelFlow {
        httpClient.prepareGet {
            url(url)
            headers {
                append(NO_BODY_LOG_HEADER, "1")
                append(HttpHeaders.Range, "bytes=$startByte-")
            }
            // Override the global 30s requestTimeoutMillis — a resumable ranged
            // slice can be the whole multi-MB/GB remainder and won't finish in
            // 30s. Infinite overall budget; the global socketTimeoutMillis (30s)
            // still aborts if the stream STALLS, leaving the .part for resume.
            timeout { requestTimeoutMillis = HttpTimeoutConfig.INFINITE_TIMEOUT_MS }
        }.execute { response ->
            when (response.status.value) {
                // Honoured Range — Header then stream-append the returned slice.
                206 -> {
                    send(
                        RangeEvent.Header(
                            isFullRestart = false,
                            totalLength = parseContentRangeTotal(
                                response.headers[HttpHeaders.ContentRange],
                            ),
                            alreadyComplete = false,
                        ),
                    )
                    sendBody(response)
                }
                // Server ignored the Range — whole envelope. The restart Header
                // lands FIRST so the collector truncates the .part before byte 0.
                200 -> {
                    send(
                        RangeEvent.Header(
                            isFullRestart = true,
                            totalLength = response.headers[HttpHeaders.ContentLength]
                                ?.toLongOrNull(),
                            alreadyComplete = false,
                        ),
                    )
                    sendBody(response)
                }
                // Already complete — single Header, no Chunk; collector promotes.
                416 -> send(
                    RangeEvent.Header(
                        isFullRestart = false,
                        totalLength = startByte,
                        alreadyComplete = true,
                    ),
                )
                // S3 presigned URL expired (15-min TTL) — collector re-requests.
                401 -> throw DataErrorException(DataError.Remote.UNAUTHORIZED)
                403 -> throw DataErrorException(DataError.Remote.FORBIDDEN)
                404 -> throw DataErrorException(DataError.Remote.NOT_FOUND)
                408 -> throw DataErrorException(DataError.Remote.REQUEST_TIMEOUT)
                429 -> throw DataErrorException(DataError.Remote.TOO_MANY_REQUESTS)
                500 -> throw DataErrorException(DataError.Remote.SERVER_ERROR)
                503 -> throw DataErrorException(DataError.Remote.SERVICE_UNAVAILABLE)
                else -> throw DataErrorException(DataError.Remote.UNKNOWN)
            }
        }
    }

    /**
     * Streams [response]'s body to the channel as [RangeEvent.Chunk]s in
     * [STREAM_BUFFER_BYTES] windows so a mid-download interruption leaves the
     * bytes-so-far on the `.part` (never buffers the whole multi-MB/GB envelope
     * in memory).
     */
    private suspend fun ProducerScope<RangeEvent>.sendBody(response: HttpResponse) {
        val channel = response.bodyAsChannel()
        val buffer = ByteArray(STREAM_BUFFER_BYTES)
        while (true) {
            val read = channel.readAvailable(buffer, 0, buffer.size)
            if (read == -1) break
            if (read > 0) {
                send(RangeEvent.Chunk(if (read == buffer.size) buffer.copyOf() else buffer.copyOf(read)))
            }
        }
    }

    /**
     * Parses the total length out of a `Content-Range` header
     * (`bytes <start>-<end>/<total>`). Returns null when the header is absent,
     * malformed, or the total is the unknown-length sentinel `*`.
     */
    private fun parseContentRangeTotal(header: String?): Long? {
        if (header == null) return null
        val total = header.substringAfter('/', missingDelimiterValue = "").trim()
        return total.toLongOrNull()
    }

    private companion object {
        // 64 KiB stream window — bounds in-memory footprint regardless of
        // envelope size; the bytes go straight to the .part.
        const val STREAM_BUFFER_BYTES = 64 * 1024
    }
}
