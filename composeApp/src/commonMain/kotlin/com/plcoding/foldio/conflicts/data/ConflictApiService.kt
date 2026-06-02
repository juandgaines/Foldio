package com.plcoding.foldio.conflicts.data

import com.plcoding.foldio.conflicts.data.dto.KeepBothCoordinationDto
import com.plcoding.foldio.conflicts.data.dto.ResolutionAcceptedDto
import com.plcoding.foldio.conflicts.data.dto.ResolveKeepBothRequest
import com.plcoding.foldio.conflicts.data.dto.ResolveKeepMineRequest
import com.plcoding.foldio.conflicts.data.dto.ResolveKeepTheirsRequest
import com.plcoding.foldio.conflicts.domain.ConflictResolutionError
import com.plcoding.foldio.core.data.network.constructRoute
import com.plcoding.foldio.core.data.network.platformSafeCall
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.filemanagement.data.dto.ErrorResponseDto
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.request.url
import io.ktor.client.statement.HttpResponse
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.SerializationException

/**
 * Ktor wrapper for the three conflict-resolve endpoints documented in
 * `docs/backend-api/10-conflict-resolution.md`. Each call returns a typed
 * [ConflictResolutionError] sealed-interface variant so the VM can dispatch
 * on subtype rather than eyeball the wire-level error code.
 *
 * All three endpoints live under `/api/v1/files/{fileId}/versions/resolve`.
 *
 * Error mapping per spec:
 *  - 400 KEEP_BOTH_TOKEN_INVALID → [ConflictResolutionError.KeepBothTokenInvalid]
 *  - 404 FILE_NOT_FOUND          → [ConflictResolutionError.FileNotFound]
 *  - 409 FILE_VERSION_CONFLICT   → [ConflictResolutionError.VersionMismatch]
 *  - any other 4xx/5xx           → [ConflictResolutionError.Network] / [Unknown]
 *  - transport / serialization   → [ConflictResolutionError.Network] / [Unknown]
 *
 * The endpoint is idempotent on the success path (KEEP_MINE replays with
 * `currentVersionId == mineVersionId` already return 200), so no client-side
 * dedup is needed.
 *
 * The handleResponse layer wraps the typed-error variant in an
 * [Either]-style intermediate `EitherDto<T>` because `platformSafeCall`
 * itself only knows about [DataError.Remote] — its failure channel is fixed.
 * We unwrap the inner intermediate at the boundary into our domain error
 * type.
 */
internal class ConflictApiService(
    private val httpClient: HttpClient,
) {

    /**
     * Intermediate that lets us carry a typed [ConflictResolutionError]
     * through `platformSafeCall`'s `Result<T, DataError.Remote>` signature.
     * Always returned wrapped in `Result.Success(...)` from the
     * [handleResponse] block, then flattened at the call boundary.
     */
    private sealed interface ResolveOutcome<out T> {
        data class Ok<T>(val value: T) : ResolveOutcome<T>
        data class Err(val error: ConflictResolutionError) : ResolveOutcome<Nothing>
    }

    /**
     * `POST /files/{fileId}/versions/resolve/keep-mine`. Compare-and-swap
     * promotion of the client's version to current.
     *
     * @param fileId the file in conflict.
     * @param baseVersionId the version the client saw at conflict-detect time.
     * @param mineVersionId the version to promote to current.
     */
    suspend fun keepMine(
        fileId: String,
        baseVersionId: String,
        mineVersionId: String,
    ): Result<ResolutionAcceptedDto, ConflictResolutionError> = postResolve(
        path = "/files/$fileId/versions/resolve/keep-mine",
        body = ResolveKeepMineRequest(
            baseVersionId = baseVersionId,
            mineVersionId = mineVersionId,
        ),
        deserialize = { it.body<ResolutionAcceptedDto>() },
    )

    /**
     * `POST /files/{fileId}/versions/resolve/keep-theirs`. Drops the client's
     * pending version (validation only; no state mutation on the server).
     * The client's lost version is preserved in version history per
     * Constitution §XIII and can be restored / deleted later.
     */
    suspend fun keepTheirs(
        fileId: String,
        baseVersionId: String,
    ): Result<ResolutionAcceptedDto, ConflictResolutionError> = postResolve(
        path = "/files/$fileId/versions/resolve/keep-theirs",
        body = ResolveKeepTheirsRequest(baseVersionId = baseVersionId),
        deserialize = { it.body<ResolutionAcceptedDto>() },
    )

    /**
     * `POST /files/{fileId}/versions/resolve/keep-both`. Returns a single-use
     * opaque [KeepBothCoordinationDto.keepBothToken] the client carries on the
     * subsequent `POST /uploads/initiate` to re-upload the client's version as
     * a separate file alongside the server's current version.
     *
     * The actual re-upload is enqueued via `BackgroundUploadScheduler` —
     * NOT done in this call. See `ConflictRepositoryImpl.keepBoth` for the
     * orchestration.
     */
    suspend fun keepBoth(
        fileId: String,
        baseVersionId: String,
        sourceVersionId: String,
    ): Result<KeepBothCoordinationDto, ConflictResolutionError> = postResolve(
        path = "/files/$fileId/versions/resolve/keep-both",
        body = ResolveKeepBothRequest(
            baseVersionId = baseVersionId,
            sourceVersionId = sourceVersionId,
        ),
        deserialize = { it.body<KeepBothCoordinationDto>() },
    )

    /**
     * Shared post-resolve plumbing. Wraps Ktor's call in [platformSafeCall],
     * branches on HTTP status, and parses 4xx error codes from the standard
     * [ErrorResponseDto] envelope. Treats [CancellationException] specially
     * so structured concurrency isn't broken by an in-flight cancel.
     */
    private suspend inline fun <reified Resp> postResolve(
        path: String,
        body: Any,
        crossinline deserialize: suspend (HttpResponse) -> Resp,
    ): Result<Resp, ConflictResolutionError> {
        val safe: Result<ResolveOutcome<Resp>, DataError.Remote> = platformSafeCall(
            execute = {
                httpClient.post {
                    url(constructRoute(path))
                    contentType(ContentType.Application.Json)
                    setBody(body)
                }
            },
            handleResponse = { response -> Result.Success(mapResponse(response, deserialize)) },
        )
        return when (safe) {
            is Result.Success -> when (val outcome = safe.data) {
                is ResolveOutcome.Ok<Resp> -> Result.Success(outcome.value)
                is ResolveOutcome.Err -> Result.Failure(outcome.error)
            }
            // Transport failures (no internet / TLS / socket) short-circuit
            // before handleResponse ever runs. Map to Network.
            is Result.Failure -> Result.Failure(ConflictResolutionError.Network)
        }
    }

    private suspend inline fun <reified Resp> mapResponse(
        response: HttpResponse,
        crossinline deserialize: suspend (HttpResponse) -> Resp,
    ): ResolveOutcome<Resp> {
        return when (response.status.value) {
            in 200..299 -> {
                try {
                    ResolveOutcome.Ok(deserialize(response))
                } catch (e: CancellationException) {
                    throw e
                } catch (e: SerializationException) {
                    ResolveOutcome.Err(ConflictResolutionError.Unknown(e.message))
                } catch (e: Throwable) {
                    ResolveOutcome.Err(ConflictResolutionError.Unknown(e.message))
                }
            }
            400 -> parseTypedError(response, fallback = ConflictResolutionError.Unknown("400"))
            401, 403 -> ResolveOutcome.Err(ConflictResolutionError.Network)
            404 -> ResolveOutcome.Err(ConflictResolutionError.FileNotFound)
            409 -> ResolveOutcome.Err(ConflictResolutionError.VersionMismatch)
            in 500..599 -> ResolveOutcome.Err(ConflictResolutionError.Network)
            else -> ResolveOutcome.Err(ConflictResolutionError.Unknown("HTTP ${response.status.value}"))
        }
    }

    /**
     * Parses an [ErrorResponseDto] envelope into a typed
     * [ConflictResolutionError] variant. Defensive: any malformed body falls
     * back to [fallback] rather than throwing — the dispatcher must not crash
     * on a server-side error-code rename.
     */
    private suspend fun parseTypedError(
        response: HttpResponse,
        fallback: ConflictResolutionError,
    ): ResolveOutcome<Nothing> {
        return try {
            val body = response.body<ErrorResponseDto>()
            when (body.code) {
                "KEEP_BOTH_TOKEN_INVALID" -> ResolveOutcome.Err(ConflictResolutionError.KeepBothTokenInvalid)
                "FILE_VERSION_CONFLICT" -> ResolveOutcome.Err(ConflictResolutionError.VersionMismatch)
                "FILE_NOT_FOUND" -> ResolveOutcome.Err(ConflictResolutionError.FileNotFound)
                else -> ResolveOutcome.Err(ConflictResolutionError.Unknown(body.code))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: SerializationException) {
            ResolveOutcome.Err(fallback)
        } catch (_: Throwable) {
            ResolveOutcome.Err(fallback)
        }
    }
}
