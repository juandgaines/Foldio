package com.plcoding.foldio.auth.domain

import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.EmptyResult
import com.plcoding.foldio.core.domain.util.Result

/**
 * Contract for the authentication feature. Implementations combine the remote API
 * (AuthApiService) with local session persistence (SessionManager) and the Argon2id
 * key-derivation primitives so call sites only ever depend on this interface.
 *
 * The repository hides the entire ZK key-derivation choreography: callers pass the
 * user's plaintext password; the implementation fetches `kdfParams`, derives
 * `authKey` and `wrappingKey` (one Argon2id run, split by HKDF), wraps/unwraps the
 * master key, and never re-exposes any of those intermediates. The plaintext
 * password and the derived keys never leave the data layer.
 *
 * All methods return the project's custom [Result] type; never kotlin.Result.
 *
 * Error contract: failures may be either core [DataError.Remote] (network /
 * transport errors) or feature-specific [AuthError] variants (typed server `code`s
 * that the UI surfaces inline). ViewModels branch on `is AuthError -> ...` for
 * inline rendering and fall back to the core mapping for the rest.
 */
interface AuthRepository {

    /**
     * Logs the user in via the ZK flow:
     *  1. `POST /auth/params` — fetch the per-account salt + KDF parameters
     *  2. One Argon2id run, split by HKDF into `authKey` (sent) and `wrappingKey` (kept local)
     *  3. `POST /auth/login` with `{email, authKey}`
     *  4. Unwrap the returned `wrappedMasterKey` into [MasterKeyVault]
     *  5. Persist the token pair through [SessionManager]
     *
     * Returns success only after every step lands; partial state (tokens persisted
     * but vault empty, etc.) cannot be observed by the caller.
     *
     * Failure paths to expect:
     *  - [AuthError.InvalidCredentials] — wrong password OR pending-verification
     *    account OR unknown email (server is intentionally indistinguishable)
     *  - [AuthError.MasterKeyUnwrapFailed] — wrappedMasterKey decryption failed
     *    (likely a server bug; we treat it as a hard failure and clear partial state)
     *  - [DataError.Remote.NO_INTERNET] / etc. — transport failures
     */
    suspend fun login(email: String, password: String): Result<AuthInfo, DataError>

    /**
     * Stages a new account in PENDING_VERIFICATION state. The user must click the
     * link in their email before they can log in — there is no immediate session
     * after registration in the new ZK flow.
     *
     *  1. `POST /auth/params` (against the chosen email — server returns a
     *     synthetic salt for unknown emails so we can use the canonical KDF set)
     *  2. Generate a fresh client-side salt + master key
     *  3. Derive `authKey` and `wrappingKey`, wrap the master key
     *  4. `POST /auth/register` with the bundle
     *
     * Returns [Result.Success] with a placeholder [AuthInfo] on 202 — see KDoc on
     * [AuthInfo] for the placeholder semantics. The presentation layer routes to
     * [EmailVerifyScreen] on success.
     *
     * Failure paths:
     *  - [AuthError.EmailConflict] — email already registered (UI shows actionable
     *    "go to login" message)
     *  - [AuthError.KdfMismatch] — KDF parameters disagreed with server canonical set
     *  - [AuthError.ValidationError] — per-field validation errors carried in
     *    `fieldErrors`
     */
    suspend fun register(email: String, password: String): Result<RegisterResult, DataError>

    /**
     * Consumes a verification token from the email link. Returns success on 204;
     * [AuthError.VerificationTokenInvalid] on 400 (token unknown / expired /
     * already consumed). The user is NOT logged in by this call — they must
     * separately log in with their password after verification.
     */
    suspend fun verifyEmail(token: String): EmptyResult<DataError>

    /**
     * Requests a fresh verification email. Always succeeds with 204 regardless of
     * server-side state — preserves no-enumeration. The UI shows the same
     * confirmation message either way (UPG-001-062).
     */
    suspend fun resendVerification(email: String): EmptyResult<DataError>

    /**
     * Phase 1 of the password change flow. Requires an authenticated session.
     * The implementation:
     *  1. Re-derives `oldAuthKey` from [oldPassword] using the user's current KDF params
     *  2. Generates a fresh salt + new wrappingKey from [newPassword]
     *  3. Re-wraps the SAME master key (read from [MasterKeyVault]) under the new
     *     wrappingKey
     *  4. `POST /auth/password-change` with the bundle
     *
     * Returns success on 202. The user must then click a link in their email to
     * promote the staged bundle (see [confirmPasswordChange]).
     *
     * Failure paths:
     *  - [AuthError.InvalidCredentials] — `oldAuthKey` did not match the user's
     *    current credential (UI shows "Current password is incorrect")
     *  - [AuthError.KdfMismatch] — KDF params disagreed with server canonical set
     */
    suspend fun changePassword(
        oldPassword: String,
        newPassword: String,
    ): EmptyResult<DataError>

    /**
     * Phase 2 of the password change flow. Sessionless — only the [token] from the
     * confirmation email is required. On 204 the server atomically promotes the
     * staged bundle and revokes every refresh token for the user; this method then
     * proactively clears the local session + master key vault + biometric store.
     *
     * Failure paths:
     *  - [AuthError.InvalidPasswordChangeToken] — token unknown / expired / consumed
     */
    suspend fun confirmPasswordChange(token: String): EmptyResult<DataError>

    /**
     * Revokes the server-side refresh token and clears the local session +
     * MasterKeyVault + MasterKeyStore. The returned result reflects the server
     * call; the local session is cleared regardless so the user is always logged
     * out locally after this function returns.
     */
    suspend fun logout(): EmptyResult<DataError.Remote>

    /**
     * Exchanges the current refresh token for a new access/refresh token pair.
     * The old refresh token is consumed server-side, so the new pair MUST be
     * persisted before any subsequent request.
     *
     * Returns a typed [com.plcoding.foldio.auth.domain.AuthError] variant
     * (`TokenReuse`, `TokenExpired`, `InactivityExpired`, `TokenInvalid`) on a
     * 401 with the corresponding server `code`, so the [TokenInterceptor] can
     * pick the right [SessionEvent] for the user-visible snackbar before
     * routing to login.
     */
    suspend fun refreshToken(): Result<AuthInfo, DataError>

    /**
     * FIX-LOOP-5 — re-lock unlock path. Reads the cached KDF params + cached
     * `wrappedMasterKey` for the currently-logged-in account, derives the
     * wrapping key from [password], unwraps the master key, and pushes it
     * into [com.plcoding.foldio.core.domain.crypto.MasterKeyVault]. No
     * network round trip — the user proves possession of the password
     * locally via the GCM AEAD tag check on the wrapped blob.
     *
     * Returns:
     *  - `AuthError.InvalidCredentials` when no cached entry exists for the
     *    current session, the password doesn't match (AEAD tag mismatch),
     *    or anything else goes wrong with the local unwrap.
     *  - `Result.Success` after [MasterKeyVault] has been populated.
     */
    suspend fun unlockWithPassword(password: String): EmptyResult<DataError>
}

/**
 * Outcome of [AuthRepository.register]. Registration in the ZK flow does NOT
 * return a token pair — the user must verify their email and then log in
 * separately. This sealed class lets the presentation layer route to the right
 * follow-up screen without inventing a fake `AuthInfo` for the pending state.
 */
sealed interface RegisterResult {
    /**
     * Server accepted the registration and queued a verification email.
     * Presentation routes to `EmailVerifyScreen` carrying [email] so the resend
     * action has the right address.
     */
    data class PendingVerification(val email: String) : RegisterResult
}
