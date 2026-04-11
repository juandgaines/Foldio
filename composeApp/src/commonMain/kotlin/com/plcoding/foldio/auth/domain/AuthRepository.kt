package com.plcoding.foldio.auth.domain

import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.EmptyResult
import com.plcoding.foldio.core.domain.util.Result

/**
 * Contract for the authentication feature. Implementations combine the remote API
 * (AuthApiService) with local session persistence (SessionManager) so call sites only
 * ever depend on this interface.
 *
 * All methods return the project's custom [Result] type; never kotlin.Result.
 */
interface AuthRepository {

    /**
     * Authenticates with the backend using email + password. On success, the returned
     * [AuthInfo] is persisted through [SessionManager] before emitting the result.
     */
    suspend fun login(email: String, password: String): Result<AuthInfo, DataError.Remote>

    /**
     * Creates a new account and immediately logs the user in (backend returns a token pair
     * on `POST /auth/register`, status 201).
     */
    suspend fun register(email: String, password: String): Result<AuthInfo, DataError.Remote>

    /**
     * Revokes the server-side refresh token and clears the local session. The returned
     * result reflects the server call; the local session is cleared regardless so the
     * user is always logged out locally after this function returns.
     */
    suspend fun logout(): EmptyResult<DataError.Remote>

    /**
     * Requests a password reset email for the supplied address. Returns success
     * regardless of whether the email exists on the server (enumeration protection).
     */
    suspend fun requestPasswordReset(email: String): EmptyResult<DataError.Remote>

    /**
     * Confirms a password reset by supplying the token received via email and the new
     * password.
     */
    suspend fun confirmPasswordReset(token: String, newPassword: String): EmptyResult<DataError.Remote>

    /**
     * Exchanges the current refresh token for a new access/refresh token pair. The old
     * refresh token is consumed server-side, so the new pair MUST be persisted before
     * any subsequent request.
     */
    suspend fun refreshToken(): Result<AuthInfo, DataError.Remote>
}
