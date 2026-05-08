package com.plcoding.foldio.auth.presentation

import com.plcoding.foldio.auth.domain.AuthError
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.presentation.util.UiText
import com.plcoding.foldio.core.presentation.util.toUiText
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.error_auth_account_pending_verification
import foldio.composeapp.generated.resources.error_auth_inactivity_expired
import foldio.composeapp.generated.resources.error_auth_kdf_mismatch
import foldio.composeapp.generated.resources.error_auth_password_change_token_invalid
import foldio.composeapp.generated.resources.error_auth_token_reuse
import foldio.composeapp.generated.resources.error_auth_verification_token_invalid
import foldio.composeapp.generated.resources.error_email_already_registered
import foldio.composeapp.generated.resources.error_invalid_credentials
import foldio.composeapp.generated.resources.error_rate_limited_generic
import foldio.composeapp.generated.resources.error_rate_limited_with_retry
import foldio.composeapp.generated.resources.error_unauthorized
import foldio.composeapp.generated.resources.error_unknown

/**
 * Feature-specific [DataError] → [UiText] mapper for the auth feature. Branches on
 * [AuthError] variants then delegates everything else to the core mapping so the
 * core/feature split documented in `feedback_error_layer_boundaries` is preserved.
 */
fun DataError.toAuthUiText(): UiText = when (this) {
    is AuthError -> mapAuthError(this)
    else -> this.toUiText()
}

private fun mapAuthError(error: AuthError): UiText = when (error) {
    AuthError.KdfMismatch -> UiText.Resource(Res.string.error_auth_kdf_mismatch)
    AuthError.InvalidCredentials -> UiText.Resource(Res.string.error_invalid_credentials)
    AuthError.VerificationTokenInvalid ->
        UiText.Resource(Res.string.error_auth_verification_token_invalid)
    AuthError.EmailConflict -> UiText.Resource(Res.string.error_email_already_registered)
    AuthError.TokenInvalid,
    AuthError.TokenExpired -> UiText.Resource(Res.string.error_unauthorized)
    AuthError.InactivityExpired ->
        UiText.Resource(Res.string.error_auth_inactivity_expired)
    AuthError.TokenReuse -> UiText.Resource(Res.string.error_auth_token_reuse)
    AuthError.InvalidPasswordChangeToken ->
        UiText.Resource(Res.string.error_auth_password_change_token_invalid)
    is AuthError.RateLimited -> {
        val retryAfter = error.retryAfterSeconds
        if (retryAfter != null && retryAfter > 0) {
            UiText.Resource(
                id = Res.string.error_rate_limited_with_retry,
                args = arrayOf<Any>(retryAfter),
            )
        } else {
            UiText.Resource(Res.string.error_rate_limited_generic)
        }
    }
    // Validation errors are handled inline per-field by the ViewModel; if a caller
    // routes one here, surface the server's free-form message with a fallback.
    is AuthError.ValidationError -> error.message
        ?.let { UiText.DynamicString(it) }
        ?: UiText.Resource(Res.string.error_unknown)
    AuthError.MasterKeyUnwrapFailed -> UiText.Resource(Res.string.error_unknown)
}

/**
 * Account-pending-verification copy lives outside [mapAuthError] because it isn't
 * an [AuthError] subtype today (the new spec models it via `LoginResult.PendingVerification`,
 * not as an error). Exposed here so login VM code that detects "pending verification"
 * can reuse the same string resource if needed for an inline banner.
 */
val PendingVerificationCopy: UiText =
    UiText.Resource(Res.string.error_auth_account_pending_verification)
