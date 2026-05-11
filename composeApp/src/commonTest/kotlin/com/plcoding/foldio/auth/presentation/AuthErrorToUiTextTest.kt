package com.plcoding.foldio.auth.presentation

import com.plcoding.foldio.auth.domain.AuthError
import com.plcoding.foldio.auth.test.assertDynamicEquals
import com.plcoding.foldio.auth.test.assertResourceEquals
import com.plcoding.foldio.core.domain.util.DataError
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.error_auth_inactivity_expired
import foldio.composeapp.generated.resources.error_auth_kdf_mismatch
import foldio.composeapp.generated.resources.error_auth_password_change_token_invalid
import foldio.composeapp.generated.resources.error_auth_token_reuse
import foldio.composeapp.generated.resources.error_auth_verification_token_invalid
import foldio.composeapp.generated.resources.error_email_already_registered
import foldio.composeapp.generated.resources.error_invalid_credentials
import foldio.composeapp.generated.resources.error_rate_limited_generic
import foldio.composeapp.generated.resources.error_rate_limited_with_retry
import foldio.composeapp.generated.resources.error_server
import foldio.composeapp.generated.resources.error_unauthorized
import foldio.composeapp.generated.resources.error_unknown
import kotlin.test.Test

/**
 * Maps each [AuthError] variant to its expected string-resource key. Asserts the
 * resource identity (not the resolved text) so the test stays runtime-free.
 *
 * Also pins the fallback contract: a non-AuthError [DataError] must delegate to
 * the core mapper.
 */
class AuthErrorToUiTextTest {

    @Test
    fun `KdfMismatch maps to error_auth_kdf_mismatch`() {
        val ui = (AuthError.KdfMismatch as DataError).toAuthUiText()
        assertResourceEquals(Res.string.error_auth_kdf_mismatch, ui)
    }

    @Test
    fun `InvalidCredentials maps to error_invalid_credentials`() {
        val ui = (AuthError.InvalidCredentials as DataError).toAuthUiText()
        assertResourceEquals(Res.string.error_invalid_credentials, ui)
    }

    @Test
    fun `VerificationTokenInvalid maps to error_auth_verification_token_invalid`() {
        val ui = (AuthError.VerificationTokenInvalid as DataError).toAuthUiText()
        assertResourceEquals(Res.string.error_auth_verification_token_invalid, ui)
    }

    @Test
    fun `EmailConflict maps to error_email_already_registered`() {
        val ui = (AuthError.EmailConflict as DataError).toAuthUiText()
        assertResourceEquals(Res.string.error_email_already_registered, ui)
    }

    @Test
    fun `TokenInvalid maps to error_unauthorized`() {
        val ui = (AuthError.TokenInvalid as DataError).toAuthUiText()
        assertResourceEquals(Res.string.error_unauthorized, ui)
    }

    @Test
    fun `TokenExpired maps to error_unauthorized`() {
        val ui = (AuthError.TokenExpired as DataError).toAuthUiText()
        assertResourceEquals(Res.string.error_unauthorized, ui)
    }

    @Test
    fun `InactivityExpired maps to error_auth_inactivity_expired`() {
        val ui = (AuthError.InactivityExpired as DataError).toAuthUiText()
        assertResourceEquals(Res.string.error_auth_inactivity_expired, ui)
    }

    @Test
    fun `TokenReuse maps to error_auth_token_reuse`() {
        val ui = (AuthError.TokenReuse as DataError).toAuthUiText()
        assertResourceEquals(Res.string.error_auth_token_reuse, ui)
    }

    @Test
    fun `InvalidPasswordChangeToken maps to error_auth_password_change_token_invalid`() {
        val ui = (AuthError.InvalidPasswordChangeToken as DataError).toAuthUiText()
        assertResourceEquals(Res.string.error_auth_password_change_token_invalid, ui)
    }

    @Test
    fun `RateLimited with retryAfter maps to error_rate_limited_with_retry`() {
        val ui = (AuthError.RateLimited(retryAfterSeconds = 30) as DataError).toAuthUiText()
        assertResourceEquals(Res.string.error_rate_limited_with_retry, ui)
    }

    @Test
    fun `RateLimited with null retryAfter maps to error_rate_limited_generic`() {
        val ui = (AuthError.RateLimited(retryAfterSeconds = null) as DataError).toAuthUiText()
        assertResourceEquals(Res.string.error_rate_limited_generic, ui)
    }

    @Test
    fun `RateLimited with zero retryAfter falls back to generic`() {
        val ui = (AuthError.RateLimited(retryAfterSeconds = 0) as DataError).toAuthUiText()
        assertResourceEquals(Res.string.error_rate_limited_generic, ui)
    }

    @Test
    fun `ValidationError with message surfaces dynamic message`() {
        val ui = (
            AuthError.ValidationError(
                fieldErrors = mapOf("email" to "must be valid"),
                message = "validation failed",
            ) as DataError
        ).toAuthUiText()
        assertDynamicEquals("validation failed", ui)
    }

    @Test
    fun `ValidationError without message falls back to error_unknown`() {
        val ui = (
            AuthError.ValidationError(fieldErrors = mapOf("email" to "x"), message = null)
                as DataError
        ).toAuthUiText()
        assertResourceEquals(Res.string.error_unknown, ui)
    }

    @Test
    fun `MasterKeyUnwrapFailed maps to error_unknown`() {
        val ui = (AuthError.MasterKeyUnwrapFailed as DataError).toAuthUiText()
        assertResourceEquals(Res.string.error_unknown, ui)
    }

    // --- Fallback path: non-AuthError DataError delegates to the core mapper -----

    @Test
    fun `non-AuthError DataError delegates to core mapper`() {
        val ui = (DataError.Remote.SERVER_ERROR as DataError).toAuthUiText()
        assertResourceEquals(Res.string.error_server, ui)
    }
}
