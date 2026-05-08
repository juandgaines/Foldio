package com.plcoding.foldio.core.data.network

import kotlinx.serialization.Serializable

/**
 * Server-side 4xx error envelope. Every Foldio backend route returns errors in this
 * shape (see `docs/backend-api/09-errors.md`):
 *
 * ```json
 * { "code": "AUTH_INVALID_CREDENTIALS", "message": "...", "details": { ... } }
 * ```
 *
 * `details` is an open-ended map populated only for `VALIDATION_ERROR` responses
 * (one entry per offending field). Other codes leave it empty.
 *
 * Used by [responseToResult] to map known error codes to typed [com.plcoding.foldio.core.domain.util.DataError]
 * variants — closing DEV-001 (validation details previously dropped) and DEV-002
 * (`AUTH_TOKEN_REUSE` previously indistinguishable from a generic 401).
 */
@Serializable
data class ApiErrorDto(
    val code: String? = null,
    val message: String? = null,
    val details: Map<String, String>? = null,
)

/**
 * Canonical server error code constants. Centralised here so call sites that branch
 * on the code (TokenInterceptor, AuthRepository) reference a single source of truth
 * instead of stringly-typed literals scattered across the data layer.
 */
object ApiErrorCodes {
    // Auth
    const val AUTH_KDF_MISMATCH = "AUTH_KDF_MISMATCH"
    const val AUTH_INVALID_CREDENTIALS = "AUTH_INVALID_CREDENTIALS"
    const val AUTH_VERIFICATION_TOKEN_INVALID = "AUTH_VERIFICATION_TOKEN_INVALID"
    const val AUTH_EMAIL_CONFLICT = "AUTH_EMAIL_CONFLICT"
    const val AUTH_TOKEN_INVALID = "AUTH_TOKEN_INVALID"
    const val AUTH_TOKEN_EXPIRED = "AUTH_TOKEN_EXPIRED"
    const val AUTH_INACTIVITY_EXPIRED = "AUTH_INACTIVITY_EXPIRED"
    const val AUTH_TOKEN_REUSE = "AUTH_TOKEN_REUSE"
    const val INVALID_PASSWORD_CHANGE_TOKEN = "INVALID_PASSWORD_CHANGE_TOKEN"

    // Generic
    const val VALIDATION_ERROR = "VALIDATION_ERROR"
    const val RATE_LIMITED = "RATE_LIMITED"
}
