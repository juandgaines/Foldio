package com.plcoding.foldio.auth.domain

import com.plcoding.foldio.core.domain.util.DataError

/**
 * Feature-scoped typed errors for the auth flows. Each variant maps 1:1 to a known
 * `code` in the server's 4xx error envelope (see `docs/backend-api/01-authentication.md`
 * + `docs/backend-api/09-errors.md`).
 *
 * Implements [DataError] so it can flow through the same `Result<*, DataError>`
 * channels as core Remote/Local errors. ViewModels branch on these variants for
 * inline error rendering; the generic core mapping in
 * [com.plcoding.foldio.core.presentation.util.toUiText] keeps an `else -> error_unknown`
 * catch-all so an un-mapped variant still renders safely.
 *
 * Closes:
 * - DEV-001 (server `VALIDATION_ERROR` details now parsed; per-field errors carried
 *   via [ValidationError.fieldErrors])
 * - DEV-002 (`AUTH_TOKEN_REUSE` distinguished from generic `UNAUTHORIZED`)
 */
sealed interface AuthError : DataError {

    /** `400 AUTH_KDF_MISMATCH` — submitted KDF params don't match the canonical set. */
    object KdfMismatch : AuthError

    /** `401 AUTH_INVALID_CREDENTIALS` — covers unknown email, pending account, wrong authKey. */
    object InvalidCredentials : AuthError

    /** `400 AUTH_VERIFICATION_TOKEN_INVALID` — token unknown / expired / consumed. */
    object VerificationTokenInvalid : AuthError

    /** `409 AUTH_EMAIL_CONFLICT` — email already registered. */
    object EmailConflict : AuthError

    /** `401 AUTH_TOKEN_INVALID` — refresh token shape unparseable / no record. */
    object TokenInvalid : AuthError

    /** `401 AUTH_TOKEN_EXPIRED` — refresh token past its expiry. */
    object TokenExpired : AuthError

    /** `401 AUTH_INACTIVITY_EXPIRED` — refresh-token last-used > 30 days ago. */
    object InactivityExpired : AuthError

    /** `401 AUTH_TOKEN_REUSE` — token replay; server has revoked all sessions for the user. */
    object TokenReuse : AuthError

    /** `401 INVALID_PASSWORD_CHANGE_TOKEN` — confirm-change token unknown / expired / consumed. */
    object InvalidPasswordChangeToken : AuthError

    /**
     * `429 RATE_LIMITED` — caller exceeded the per-(email, IP) bucket. The
     * `Retry-After` header value is preserved when present so the UI can render a
     * countdown.
     */
    data class RateLimited(val retryAfterSeconds: Int?) : AuthError

    /**
     * `400 VALIDATION_ERROR` — generic field-level validation failure with per-field
     * messages. Closes DEV-001 by surfacing the server's `details` map verbatim so
     * ViewModels can render inline errors next to the offending field.
     */
    data class ValidationError(
        val fieldErrors: Map<String, String>,
        val message: String? = null,
    ) : AuthError

    /**
     * Master-key unwrap failure — the wrappedMasterKey returned by the server (or
     * persisted in MasterKeyStore) could not be decrypted under the derived wrapping
     * key. Distinct from [InvalidCredentials] because the credential check has
     * already passed: this is a client-side or storage-corruption issue.
     */
    object MasterKeyUnwrapFailed : AuthError
}
