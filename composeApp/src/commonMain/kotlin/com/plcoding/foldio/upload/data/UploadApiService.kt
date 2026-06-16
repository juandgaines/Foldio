package com.plcoding.foldio.upload.data

import com.plcoding.foldio.core.data.network.constructRoute
import com.plcoding.foldio.core.data.network.deleteEmpty
import com.plcoding.foldio.core.data.network.dto.ErrorResponseDto
import com.plcoding.foldio.core.data.network.get
import com.plcoding.foldio.core.data.network.platformSafeCall
import com.plcoding.foldio.core.data.network.responseToResult
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.EmptyResult
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.core.domain.util.map
import com.plcoding.foldio.upload.data.dto.ActiveUploadDto
import com.plcoding.foldio.upload.data.dto.ChunkDto
import com.plcoding.foldio.upload.data.dto.CompleteUploadDto
import com.plcoding.foldio.upload.data.dto.CompleteUploadRequest
import com.plcoding.foldio.upload.data.dto.InitiateUploadRequest
import com.plcoding.foldio.upload.data.dto.InitiateUploadResponse
import com.plcoding.foldio.upload.data.dto.UploadStatusDto
import com.plcoding.foldio.upload.domain.ActiveUpload
import com.plcoding.foldio.upload.domain.QuotaDetails
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.timeout
import io.ktor.client.request.headers
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.request.url
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

/**
 * Ktor client for the `/uploads` endpoints per `docs/backend-api/04-upload-flow.md`.
 *
 * Type signature notes:
 *
 * - [initiate] and [complete] return [Result] with the **feature** error
 *   surface ([com.plcoding.foldio.core.domain.util.DataError]), not
 *   `DataError.Remote`, because both endpoints have typed 4xx conflict
 *   subtypes ([com.plcoding.foldio.upload.domain.UploadError.VersionConflict],
 *   `KeepBothTokenInvalid`, `ChecksumMismatch`, etc.) that the repository
 *   maps before returning. The conflict body parser is local to this class —
 *   we don't share with `FilesApiService.parseConflictError` because the
 *   error codes differ (UPLOAD_* vs FILE_*).
 * - [putChunk] is the only endpoint that takes a raw byte body and a
 *   custom header (`X-Chunk-Checksum`). It bypasses the inline
 *   `httpClient.put<Request, Response>(...)` helper because the body is
 *   not JSON.
 */
internal open class UploadApiService(
    private val httpClient: HttpClient,
) {

    open suspend fun initiate(
        request: InitiateUploadRequest,
    ): Result<InitiateUploadResponse, DataError> {
        var capturedResponse: HttpResponse? = null

        val result: Result<InitiateUploadResponse, DataError> = platformSafeCall(
            execute = {
                httpClient.post {
                    url(constructRoute("/uploads/initiate"))
                    contentType(ContentType.Application.Json)
                    setBody(request)
                }
            },
            handleResponse = { response ->
                capturedResponse = response
                when (response.status.value) {
                    in 200..299 -> responseToResult<InitiateUploadResponse>(response)
                    400, 409 -> {
                        // Conflict / validation may carry typed sub-codes;
                        // parse the body and let the repository map.
                        Result.Failure(DataError.Remote.CONFLICT)
                    }
                    401 -> Result.Failure(DataError.Remote.UNAUTHORIZED)
                    403 -> Result.Failure(DataError.Remote.FORBIDDEN)
                    404 -> Result.Failure(DataError.Remote.NOT_FOUND)
                    408 -> Result.Failure(DataError.Remote.REQUEST_TIMEOUT)
                    413 -> Result.Failure(DataError.Remote.PAYLOAD_TOO_LARGE)
                    429 -> Result.Failure(DataError.Remote.TOO_MANY_REQUESTS)
                    500 -> Result.Failure(DataError.Remote.SERVER_ERROR)
                    503 -> Result.Failure(DataError.Remote.SERVICE_UNAVAILABLE)
                    else -> Result.Failure(DataError.Remote.UNKNOWN)
                }
            },
        )

        return if (result is Result.Failure && result.error == DataError.Remote.CONFLICT) {
            capturedResponse?.let { parseUploadErrorBody(it) }
                ?: Result.Failure(DataError.Remote.CONFLICT)
        } else {
            result
        }
    }

    /**
     * Streams [encryptedBytes] (= `nonce ‖ ciphertext ‖ tag`) to
     * `PUT /uploads/{uploadId}/chunks/{chunkIndex}`. Sets `Content-Type:
     * application/octet-stream` and `X-Chunk-Checksum: sha256:<hex>` per
     * `docs/backend-api/04-upload-flow.md`.
     *
     * Returns [Result] over the feature surface [DataError] (not just
     * `DataError.Remote`) because 400 / 409 responses can carry typed
     * [UploadErrorCode] sub-codes — specifically:
     *  - 400 INVALID_CHUNK_SIZE — fatal, must NOT retry (AC-R5-1-030).
     *  - 400 CHUNK_CHECKSUM_MISMATCH — retryable up to N times (AC-R5-1-029).
     *  - 409 WRONG_CHUNK_INDEX / CHUNK_INDEX_OUT_OF_RANGE — fatal.
     *  - 410 UPLOAD_SESSION_EXPIRED — caller must re-initiate.
     *
     * Untyped 400/409 (e.g. body parse failure) falls back to
     * `DataError.Remote.BAD_REQUEST` / `CONFLICT` so the retry loop's
     * transport-error fallback still applies.
     */
    open suspend fun putChunk(
        uploadId: String,
        chunkIndex: Int,
        encryptedBytes: ByteArray,
        chunkChecksumHex: String,
    ): Result<ChunkDto, DataError> {
        var capturedResponse: HttpResponse? = null

        val result: Result<ChunkDto, DataError.Remote> = platformSafeCall(
            execute = {
                httpClient.put {
                    url(constructRoute("/uploads/$uploadId/chunks/$chunkIndex"))
                    contentType(ContentType.Application.OctetStream)
                    headers {
                        append("X-Chunk-Checksum", "sha256:$chunkChecksumHex")
                    }
                    setBody(encryptedBytes)
                    // Override the global 30s requestTimeoutMillis from
                    // HttpClientFactory — a 5 MiB chunk through a
                    // bandwidth-constrained tunnel (ngrok free tier ≈ 1
                    // MB/s) plus a serverside S3 round-trip can easily
                    // exceed 30s, especially when N Workers run in
                    // parallel and contend for upstream bandwidth.
                    // 5 minutes is the per-chunk ceiling. Transient
                    // failures inside this window still get retried by
                    // the chunk-loop (3 attempts) + Worker backoff.
                    timeout {
                        requestTimeoutMillis = CHUNK_PUT_TIMEOUT_MS
                    }
                }
            },
            handleResponse = { response ->
                capturedResponse = response
                when (response.status.value) {
                    in 200..299 -> responseToResult<ChunkDto>(response)
                    400 -> Result.Failure(DataError.Remote.BAD_REQUEST)
                    401 -> Result.Failure(DataError.Remote.UNAUTHORIZED)
                    403 -> Result.Failure(DataError.Remote.FORBIDDEN)
                    404 -> Result.Failure(DataError.Remote.NOT_FOUND)
                    408 -> Result.Failure(DataError.Remote.REQUEST_TIMEOUT)
                    409 -> Result.Failure(DataError.Remote.CONFLICT)
                    410 -> Result.Failure(DataError.Remote.NOT_FOUND) // session expired
                    413 -> Result.Failure(DataError.Remote.PAYLOAD_TOO_LARGE)
                    429 -> Result.Failure(DataError.Remote.TOO_MANY_REQUESTS)
                    500 -> Result.Failure(DataError.Remote.SERVER_ERROR)
                    503 -> Result.Failure(DataError.Remote.SERVICE_UNAVAILABLE)
                    else -> Result.Failure(DataError.Remote.UNKNOWN)
                }
            },
        )

        // For 400/409, parse the body for typed UPLOAD_* codes so the retry
        // loop can distinguish fatal (INVALID_CHUNK_SIZE, WRONG_CHUNK_INDEX)
        // from retryable (CHUNK_CHECKSUM_MISMATCH) and from generic transport
        // failures. Untyped bodies fall back to the original DataError.Remote.
        return if (result is Result.Failure &&
            (result.error == DataError.Remote.BAD_REQUEST ||
                result.error == DataError.Remote.CONFLICT)
        ) {
            capturedResponse?.let { parseUploadErrorBody(it) } ?: result
        } else {
            // Widen Result<_, DataError.Remote> to Result<_, DataError>.
            @Suppress("UNCHECKED_CAST")
            result as Result<ChunkDto, DataError>
        }
    }

    open suspend fun status(
        uploadId: String,
    ): Result<UploadStatusDto, DataError.Remote> =
        httpClient.get<UploadStatusDto>(route = "/uploads/$uploadId/status")

    open suspend fun complete(
        uploadId: String,
        request: CompleteUploadRequest,
    ): Result<CompleteUploadDto, DataError> {
        var capturedResponse: HttpResponse? = null

        val result: Result<CompleteUploadDto, DataError> = platformSafeCall(
            execute = {
                httpClient.post {
                    url(constructRoute("/uploads/$uploadId/complete"))
                    contentType(ContentType.Application.Json)
                    setBody(request)
                }
            },
            handleResponse = { response ->
                capturedResponse = response
                when (response.status.value) {
                    in 200..299 -> responseToResult<CompleteUploadDto>(response)
                    400, 409 -> Result.Failure(DataError.Remote.CONFLICT)
                    401 -> Result.Failure(DataError.Remote.UNAUTHORIZED)
                    403 -> Result.Failure(DataError.Remote.FORBIDDEN)
                    404 -> Result.Failure(DataError.Remote.NOT_FOUND)
                    408 -> Result.Failure(DataError.Remote.REQUEST_TIMEOUT)
                    410 -> Result.Failure(DataError.Remote.NOT_FOUND) // session expired
                    413 -> Result.Failure(DataError.Remote.PAYLOAD_TOO_LARGE)
                    429 -> Result.Failure(DataError.Remote.TOO_MANY_REQUESTS)
                    500 -> Result.Failure(DataError.Remote.SERVER_ERROR)
                    503 -> Result.Failure(DataError.Remote.SERVICE_UNAVAILABLE)
                    else -> Result.Failure(DataError.Remote.UNKNOWN)
                }
            },
        )

        return when {
            result is Result.Failure && result.error == DataError.Remote.CONFLICT ->
                capturedResponse?.let { parseUploadErrorBody(it) }
                    ?: Result.Failure(DataError.Remote.CONFLICT)
            // A 500 `S3_ERROR` whose message says the multipart upload is gone
            // ("Upload not found" / "does not exist" / "NoSuchUpload") is NOT a
            // transient storage blip: the session row survives but its backing
            // S3 object was aborted/expired, so `/status` keeps reporting
            // IN_PROGRESS while `/complete` 500s forever — and `UploadError
            // .Network` makes the Worker `Result.retry()` in an infinite loop
            // (device bug, 2026-05-26). Reclassify it as the terminal
            // UPLOAD_SESSION_EXPIRED so the row settles Failed and Retry
            // re-initiates a fresh session (re-uploading the retained local
            // blob). Generic 500s stay SERVER_ERROR (genuinely retryable).
            result is Result.Failure && result.error == DataError.Remote.SERVER_ERROR ->
                capturedResponse?.let { resolveCompleteServerError(it) } ?: result
            else -> result
        }
    }

    /**
     * Disambiguates a `500` on `/complete`. The backend wraps a lost S3
     * multipart upload as `S3_ERROR` with the AWS description in `message`
     * (`docs/backend-api/09-errors.md`). When that description indicates the
     * object no longer exists, the session is terminally dead — resuming it
     * can never succeed — so we surface [UploadErrorCode.SessionExpired]
     * (→ `UploadError.SessionExpired` → Retry re-initiates). Any other 500
     * (transient storage error) keeps [DataError.Remote.SERVER_ERROR] so the
     * Worker's retry/backoff still applies.
     */
    private suspend fun resolveCompleteServerError(
        response: HttpResponse,
    ): Result<CompleteUploadDto, DataError> {
        // Match on the RAW body text, NOT typed deserialization. The 500 body
        // shape isn't guaranteed and `response.body<ErrorResponseDto>()` can
        // throw `JsonConvertException` / `NoTransformationFoundException` (which
        // are NOT `SerializationException`, so they'd escape uncaught) or a
        // `SerializationException` (which would silently fall back to
        // SERVER_ERROR) — either way masking the S3-gone signal and leaving the
        // Worker in its retry loop. A substring scan is immune to all of that.
        val raw = try {
            response.bodyAsText().lowercase()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return Result.Failure(DataError.Remote.SERVER_ERROR)
        }
        val objectGone = "s3_error" in raw &&
            ("not found" in raw || "does not exist" in raw || "nosuchupload" in raw)
        return if (objectGone) {
            Result.Failure(UploadErrorCode.SessionExpired)
        } else {
            Result.Failure(DataError.Remote.SERVER_ERROR)
        }
    }

    open suspend fun cancel(uploadId: String): EmptyResult<DataError.Remote> =
        httpClient.deleteEmpty(route = "/uploads/$uploadId")

    /**
     * #299 — `GET /uploads`: the caller's in-flight sessions across all their
     * devices. Returns DTOs; the repository maps them to domain (the API
     * service must not expose domain models — `kmp-architecture` layer rule).
     */
    open suspend fun listActiveUploads(): Result<List<ActiveUploadDto>, DataError> =
        httpClient.get<List<ActiveUploadDto>>(route = "/uploads")

    /**
     * Parses a non-2xx body for the typed UPLOAD_* error codes
     * documented in `docs/backend-api/09-errors.md`. Mirrors
     * `FilesApiService.parseConflictError` in shape; kept local because the
     * code prefixes differ.
     */
    private suspend fun parseUploadErrorBody(
        response: HttpResponse,
    ): Result.Failure<DataError> {
        return try {
            val errorBody = response.body<ErrorResponseDto>()
            when (errorBody.code) {
                "FILE_VERSION_CONFLICT" -> {
                    val currentVersionId = errorBody.details
                        ?.get("currentVersionId")
                        ?.jsonPrimitive
                        ?.content
                        ?.takeIf { it.isNotBlank() }
                    if (currentVersionId != null) {
                        // Spec-015+ servers include the structured
                        // `conflictDetected` block alongside `currentVersionId`.
                        // Parse it so the upload-layer can synthesize a local
                        // ConflictRecord off the 409 immediately (no SSE wait).
                        // Absent / malformed → null; the SSE-driven path still
                        // surfaces the conflict on the next round-trip.
                        val conflictDetected = errorBody.details
                            ?.get("conflictDetected")
                            ?.let { it as? JsonObject }
                            ?.let(::parseVersionConflictDetected)
                        Result.Failure(
                            UploadErrorCode.VersionConflict(
                                currentVersionId = currentVersionId,
                                conflictDetected = conflictDetected,
                            ),
                        )
                    } else {
                        Result.Failure(DataError.Remote.CONFLICT)
                    }
                }
                "FILE_DUPLICATE_NAME" -> {
                    // 409 from `/uploads/initiate` for a NEW-file upload whose
                    // name already exists in the target folder. Server-authoritative
                    // collision detection — the client surfaces the name-collision
                    // dialog (Replace / Keep both / Skip) off this error.
                    // `existingFileId` is required to map the error at all; the
                    // rest are best-effort (defensive nulls — never throw on a
                    // partial body). `currentVersionId` is what Replace forwards as
                    // `baseVersionId` (mandatory at `/complete` for existing files).
                    val details = errorBody.details
                    val existingFileId = details
                        ?.get("existingFileId")
                        ?.jsonPrimitive
                        ?.content
                        ?.takeIf { it.isNotBlank() }
                    if (details != null && existingFileId != null) {
                        Result.Failure(
                            UploadErrorCode.DuplicateName(
                                existingFileId = existingFileId,
                                existingName = details["existingName"]
                                    ?.jsonPrimitive
                                    ?.content
                                    ?.takeIf { it.isNotBlank() },
                                currentVersionId = details["currentVersionId"]
                                    ?.jsonPrimitive
                                    ?.content
                                    ?.takeIf { it.isNotBlank() },
                                sizeBytes = details["size"]
                                    ?.jsonPrimitive
                                    ?.longOrNull,
                            ),
                        )
                    } else {
                        Result.Failure(DataError.Remote.CONFLICT)
                    }
                }
                "CIPHERTEXT_CHECKSUM_MISMATCH" -> Result.Failure(UploadErrorCode.ChecksumMismatch)
                "FILE_CHECKSUM_MISMATCH" -> Result.Failure(UploadErrorCode.ChecksumMismatch)
                "KEEP_BOTH_TOKEN_INVALID" -> Result.Failure(UploadErrorCode.KeepBothTokenInvalid)
                "FILE_TOO_LARGE" -> Result.Failure(UploadErrorCode.FileTooLarge)
                "STORAGE_QUOTA_EXCEEDED" -> Result.Failure(
                    // #299 — parse the 5-field quota breakdown so the recovery
                    // dialog can branch full-vs-reclaimable. Missing/partial
                    // details → null (defensive; never crash on a malformed
                    // body). Mirrors the FILE_VERSION_CONFLICT extraction above.
                    UploadErrorCode.StorageQuotaExceeded(
                        details = errorBody.details?.let(::parseQuotaDetails),
                    ),
                )
                "CHUNK_CHECKSUM_MISMATCH" -> Result.Failure(UploadErrorCode.ChunkChecksumMismatch)
                "INVALID_CHUNK_SIZE" -> Result.Failure(UploadErrorCode.InvalidChunkSize)
                "WRONG_CHUNK_INDEX" -> Result.Failure(UploadErrorCode.WrongChunkIndex)
                "CHUNK_INDEX_OUT_OF_RANGE" -> Result.Failure(UploadErrorCode.WrongChunkIndex)
                "SESSION_ALREADY_COMPLETED" -> Result.Failure(UploadErrorCode.SessionAlreadyCompleted)
                "UPLOAD_SESSION_EXPIRED" -> Result.Failure(UploadErrorCode.SessionExpired)
                // Schema-validation rejection from `/complete` (and
                // potentially other steps). Terminal — retrying the same
                // body never helps. Fix-loop 1r (device-test, 2026-06-04):
                // Keep Mine was wedging here in an infinite Result.retry()
                // loop because the default arm below collapsed this to a
                // generic CONFLICT → Network classification.
                "INVALID_COMPLETE_REQUEST" -> Result.Failure(UploadErrorCode.InvalidCompleteRequest)
                else -> Result.Failure(DataError.Remote.CONFLICT)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: SerializationException) {
            Result.Failure(DataError.Remote.CONFLICT)
        } catch (_: IllegalArgumentException) {
            Result.Failure(DataError.Remote.CONFLICT)
        }
    }

    companion object {
        /**
         * Per-request timeout override for [putChunk]. The global
         * `requestTimeoutMillis = 30s` from `HttpClientFactory` applies to
         * fast REST calls; chunk PUTs stream multi-MB payloads through the
         * user's network — through ngrok / mobile data this can exceed 30s
         * easily, especially when N Workers run in parallel and contend for
         * upstream bandwidth. 5 min ceiling is generous but bounded; the
         * chunk-loop and Worker backoff still apply for transient errors
         * inside this window.
         */
        internal const val CHUNK_PUT_TIMEOUT_MS: Long = 5 * 60 * 1000L
    }
}

/**
 * Internal sealed surface for typed UPLOAD_* error codes parsed from response
 * bodies. The repository maps these to the public [com.plcoding.foldio.upload.domain.UploadError]
 * variants — kept internal so the on-wire code names don't leak into the
 * domain.
 */
internal sealed interface UploadErrorCode : com.plcoding.foldio.core.domain.util.DataError {
    /**
     * 409 `FILE_VERSION_CONFLICT`. [conflictDetected] carries the structured
     * payload from `errorBody.details.conflictDetected` (spec-015+ servers) so
     * the upload-layer can synthesize a local `ConflictRecord` off the 409
     * without waiting for the parallel SSE event. `null` when the field is
     * absent (older server or malformed body) — in that case the Sync screen
     * surfaces the conflict via SSE only.
     */
    data class VersionConflict(
        val currentVersionId: String,
        val conflictDetected: VersionConflictDetected? = null,
    ) : UploadErrorCode
    data object ChecksumMismatch : UploadErrorCode
    data object KeepBothTokenInvalid : UploadErrorCode
    data object FileTooLarge : UploadErrorCode

    /**
     * 409 `FILE_DUPLICATE_NAME` from `/uploads/initiate` — a new-file upload
     * collided with an existing same-named file in the target folder.
     * [existingFileId] + [currentVersionId] let the Replace action re-upload as
     * a new version of that file; [existingName] / [sizeBytes] populate the
     * dialog preview. The repository maps this to
     * [com.plcoding.foldio.upload.domain.UploadError.DuplicateName].
     */
    data class DuplicateName(
        val existingFileId: String,
        val existingName: String?,
        val currentVersionId: String?,
        val sizeBytes: Long?,
    ) : UploadErrorCode

    /**
     * 409 `STORAGE_QUOTA_EXCEEDED` (#299). [details] carries the parsed quota
     * breakdown from `errorBody.details`; `null` when the body omitted it or
     * it was malformed. The repository maps this to
     * [com.plcoding.foldio.upload.domain.UploadError.StorageQuotaExceeded].
     */
    data class StorageQuotaExceeded(
        val details: QuotaDetails? = null,
    ) : UploadErrorCode
    data object ChunkChecksumMismatch : UploadErrorCode
    data object InvalidChunkSize : UploadErrorCode
    data object WrongChunkIndex : UploadErrorCode
    data object SessionAlreadyCompleted : UploadErrorCode
    data object SessionExpired : UploadErrorCode

    /**
     * `400 INVALID_COMPLETE_REQUEST` — the `/complete` body failed schema
     * validation (e.g. missing `baseVersionId` on an existing-file update,
     * malformed `fileChecksum` shape, totalChunks mismatch). Terminal —
     * retrying the same body wouldn't help. Caller surfaces this as a
     * FatalUploadProtocol so the Worker settles `Failed` instead of
     * `Result.retry()`ing forever (fix-loop 1r device-test, 2026-06-04).
     */
    data object InvalidCompleteRequest : UploadErrorCode
}

/**
 * Parse the `details.conflictDetected` JSON object from a 409 body into the
 * structured wire-payload type. Returns null if the required fields are absent
 * — the caller falls back to SSE-only conflict surfacing in that case.
 *
 * `mine` is optional per the spec (initiate-stage 409 has no mine versionId
 * yet); `theirs.versionId` is the only field we hard-require since it's what
 * the ConflictRecord's EditEdit discriminator hangs on.
 */
private fun parseVersionConflictDetected(payload: JsonObject): VersionConflictDetected? {
    val fileId = payload.nonNullString("fileId") ?: return null
    val theirs = payload["theirs"] as? JsonObject ?: return null
    val theirsVersionId = theirs.nonNullString("versionId") ?: return null
    val mine = payload["mine"] as? JsonObject
    return VersionConflictDetected(
        fileId = fileId,
        mineVersionId = mine?.nonNullString("versionId"),
        mineDeviceName = mine?.nonNullString("deviceName"),
        mineSizeBytes = mine?.get("sizeBytes")?.jsonPrimitive?.longOrNull,
        theirsVersionId = theirsVersionId,
        theirsDeviceName = theirs.nonNullString("deviceName"),
        theirsSizeBytes = theirs["sizeBytes"]?.jsonPrimitive?.longOrNull,
    )
}

/**
 * #299 — parse the `details` object from a `409 STORAGE_QUOTA_EXCEEDED` body
 * into the domain [QuotaDetails]. Missing/non-numeric fields default to `0`
 * (AC-Q001) so a partial body never crashes; the caller decides whether the
 * whole `details` object was absent (→ `StorageQuotaExceeded(null)`).
 */
private fun parseQuotaDetails(details: JsonObject): QuotaDetails = QuotaDetails(
    quotaBytes = details.quotaLong("quotaBytes"),
    storedBytes = details.quotaLong("storedBytes"),
    reservedBytes = details.quotaLong("reservedBytes"),
    requestedBytes = details.quotaLong("requestedBytes"),
    reclaimableBytes = details.quotaLong("reclaimableBytes"),
)

private fun JsonObject.quotaLong(key: String): Long =
    this[key]?.jsonPrimitive?.longOrNull ?: 0L

/**
 * Extract a non-null, non-blank string from a JSON object field. Filters out
 * JSON null primitives — without the `JsonNull` check, `JsonPrimitive.content`
 * on a JSON `null` value returns the LITERAL string "null", which then leaks
 * into the UI as a literal "null" device name (caught by device-test 3.5
 * screenshot regression).
 */
private fun JsonObject.nonNullString(key: String): String? {
    val element: JsonElement = this[key] ?: return null
    if (element is JsonNull) return null
    return element.jsonPrimitive.content.takeIf { it.isNotBlank() }
}

/**
 * Spec-015+ structured payload from the 409 `FILE_VERSION_CONFLICT`
 * response body's `details.conflictDetected` block. Byte-identical wire shape
 * to the SSE `FILE_VERSION_CONFLICT_DETECTED` typedPayload, but kept distinct
 * here so `upload.data` doesn't reach into `sync.data` for its DTOs.
 *
 * The `mine` side is often empty at the initiate-stage 409 (the client hadn't
 * minted a version yet); the `theirs` side is always populated (the server's
 * current version is what triggered the conflict).
 */
internal data class VersionConflictDetected(
    val fileId: String,
    val mineVersionId: String?,
    val mineDeviceName: String?,
    val mineSizeBytes: Long?,
    val theirsVersionId: String,
    val theirsDeviceName: String?,
    val theirsSizeBytes: Long?,
)
