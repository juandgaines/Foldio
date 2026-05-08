package com.plcoding.foldio.core.data.network

import com.plcoding.foldio.auth.domain.AuthError
import com.plcoding.foldio.core.domain.util.DataError
import io.ktor.client.call.body
import io.ktor.client.statement.HttpResponse
import io.ktor.http.HttpHeaders

/**
 * Attempts to deserialize a 4xx response body as [ApiErrorDto]. Returns `null` on
 * any deserialization failure so callers can fall through to the legacy
 * status-code-only mapping.
 *
 * Only invoked for 4xx — 5xx and network errors map to `DataError.Remote.SERVER_ERROR`
 * / `NO_INTERNET` without a body parse (UPG-001-059).
 */
@PublishedApi internal suspend fun HttpResponse.tryParseApiErrorDto(): ApiErrorDto? {
    return try {
        body<ApiErrorDto>()
    } catch (_: Exception) {
        // Body is empty, malformed, or didn't match the envelope shape. Fall through
        // to status-code mapping. We swallow because a missing/garbled error body is
        // not itself a fatal condition — the HTTP status code still carries enough
        // information for the caller.
        null
    }
}

/**
 * Maps a parsed [ApiErrorDto] (combined with the HTTP status) to a typed [DataError].
 * Returns `null` when no mapping exists; callers fall back to status-code mapping.
 *
 * Closes DEV-001 (`VALIDATION_ERROR` `details` map preserved) + DEV-002 (`AUTH_TOKEN_REUSE`
 * distinguished from generic 401). See `docs/backend-api/09-errors.md`.
 */
@PublishedApi internal fun ApiErrorDto.toAuthDataError(retryAfterSeconds: Int?): DataError? {
    return when (code) {
        ApiErrorCodes.AUTH_KDF_MISMATCH -> AuthError.KdfMismatch
        ApiErrorCodes.AUTH_INVALID_CREDENTIALS -> AuthError.InvalidCredentials
        ApiErrorCodes.AUTH_VERIFICATION_TOKEN_INVALID -> AuthError.VerificationTokenInvalid
        ApiErrorCodes.AUTH_EMAIL_CONFLICT -> AuthError.EmailConflict
        ApiErrorCodes.AUTH_TOKEN_INVALID -> AuthError.TokenInvalid
        ApiErrorCodes.AUTH_TOKEN_EXPIRED -> AuthError.TokenExpired
        ApiErrorCodes.AUTH_INACTIVITY_EXPIRED -> AuthError.InactivityExpired
        ApiErrorCodes.AUTH_TOKEN_REUSE -> AuthError.TokenReuse
        ApiErrorCodes.INVALID_PASSWORD_CHANGE_TOKEN -> AuthError.InvalidPasswordChangeToken
        ApiErrorCodes.RATE_LIMITED -> AuthError.RateLimited(retryAfterSeconds)
        ApiErrorCodes.VALIDATION_ERROR -> AuthError.ValidationError(
            fieldErrors = details.orEmpty(),
            message = message,
        )
        else -> null
    }
}

/**
 * Reads the `Retry-After` response header and parses it as seconds. The HTTP spec
 * also allows a date format, but the Foldio backend always emits seconds (see
 * `docs/backend-api/09-errors.md` rate-limit section), so we don't need to handle
 * the date variant.
 */
@PublishedApi internal fun HttpResponse.retryAfterSeconds(): Int? =
    headers[HttpHeaders.RetryAfter]?.toIntOrNull()
