package com.plcoding.foldio.auth.data

import com.plcoding.foldio.auth.domain.AuthInfo
import com.plcoding.foldio.auth.domain.AuthRepository
import com.plcoding.foldio.auth.domain.SessionManager
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.EmptyResult
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.core.domain.util.map
import com.plcoding.foldio.core.domain.util.onSuccess
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async

/**
 * Default implementation of [AuthRepository].
 *
 * This class is intentionally thin: it delegates HTTP work to [AuthApiService] and
 * session persistence to [SessionManager]. The only "logic" it owns is sequencing —
 * on successful login/register/refresh we persist the new session BEFORE returning to
 * the caller, so observers of `SessionManager.currentToken` see the login happen at
 * the same moment the caller's coroutine resumes.
 */
internal class AuthRepositoryImpl(
    private val authApiService: AuthApiService,
    private val sessionManager: SessionManager,
    // Application-lifetime scope used to detach the logout sequence from the caller's
    // coroutine scope so navigation cancellation cannot abort the server call + local
    // clear mid-flight. Wired via Koin in production; defaults to a throwaway
    // SupervisorJob-backed scope so existing unit tests can construct the repository
    // without needing to pass a scope.
    private val applicationScope: CoroutineScope =
        CoroutineScope(SupervisorJob() + Dispatchers.Default),
) : AuthRepository {

    override suspend fun login(
        email: String,
        password: String,
    ): Result<AuthInfo, DataError.Remote> {
        return authApiService.login(email, password)
            .map { it.toAuthInfo() }
            .onSuccess {
                sessionManager.setSession(it)
            }
    }

    override suspend fun register(
        email: String,
        password: String,
    ): Result<AuthInfo, DataError.Remote> {
        return authApiService.register(email, password)
            .map { it.toAuthInfo() }
            .onSuccess {
                sessionManager.setSession(it)
            }
    }

    override suspend fun logout(): EmptyResult<DataError.Remote> {
        // Launch on applicationScope so navigation cancellation cannot abort the
        // logout sequence mid-flight. The async block runs to completion even if the
        // caller's scope is cancelled — the user already navigated away, but their
        // session still gets cleared on disk. We still suspend on await() so callers
        // that stay alive get the Result back.
        return applicationScope.async {
            val accessToken = sessionManager.getAccessToken()
            val refreshToken = sessionManager.getRefreshToken()

            // If we don't have tokens locally we still need to guarantee the local
            // session is cleared (matching spec 001 §1.3: "After logout, reopening
            // the app does not restore the session"). Skip the server call in that
            // case.
            if (accessToken.isNullOrBlank() || refreshToken.isNullOrBlank()) {
                sessionManager.clearSession()
                return@async Result.Success(Unit)
            }

            val result = authApiService.logout(
                refreshToken = refreshToken,
                accessToken = accessToken,
            )
            // Always clear local session, even if the server call failed. The user's
            // intent is "log me out of this device" — leaving encrypted tokens on disk
            // because the server is temporarily unreachable would surprise them.
            sessionManager.clearSession()
            result
        }.await()
    }

    override suspend fun requestPasswordReset(
        email: String,
    ): EmptyResult<DataError.Remote> = authApiService.requestPasswordReset(email)

    override suspend fun confirmPasswordReset(
        token: String,
        newPassword: String,
    ): EmptyResult<DataError.Remote> = authApiService.confirmPasswordReset(token, newPassword)

    override suspend fun refreshToken(): Result<AuthInfo, DataError.Remote> {
        val refreshToken = sessionManager.getRefreshToken()
            ?: return Result.Failure(DataError.Remote.UNAUTHORIZED)

        return authApiService.refreshToken(refreshToken)
            .map { it.toAuthInfo() }
            .onSuccess { sessionManager.setSession(it) }
    }
}
