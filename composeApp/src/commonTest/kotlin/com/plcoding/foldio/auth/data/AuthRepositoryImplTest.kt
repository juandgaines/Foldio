package com.plcoding.foldio.auth.data

import com.plcoding.foldio.auth.data.dto.TokenResponseDto
import com.plcoding.foldio.auth.domain.AuthInfo
import com.plcoding.foldio.auth.test.FakeSessionManager
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.EmptyResult
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.core.test.TestDispatcherProvider
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Unit tests for [AuthRepositoryImpl].
 *
 * The repository is intentionally thin — it just delegates to [AuthApiService] and
 * [com.plcoding.foldio.auth.domain.SessionManager]. These tests pin the contract that:
 *   - On success, the session is persisted BEFORE the caller observes the result
 *   - On failure, the session is NEVER persisted
 *   - On logout, the session is ALWAYS cleared (even if the server call fails)
 *   - On logout without stored tokens, the network is not hit
 *   - Refresh without a stored refresh token short-circuits to UNAUTHORIZED
 */
class AuthRepositoryImplTest {

    // region login

    @Test
    fun `login success persists session and returns success`() = runTest {
        val sessionManager = FakeSessionManager()
        val api = FakeAuthApiService().apply {
            nextLoginResult = Result.Success(tokenDto())
        }
        val repo = AuthRepositoryImpl(api, sessionManager)

        val result = repo.login("user@example.com", "pw")

        assertTrue(result is Result.Success)
        assertEquals(AUTH_INFO, result.data)
        assertEquals(1, sessionManager.setSessionCallCount)
        assertEquals(AUTH_INFO, sessionManager.lastSetSessionAuthInfo)
    }

    @Test
    fun `login failure does not persist session`() = runTest {
        val sessionManager = FakeSessionManager()
        val api = FakeAuthApiService().apply {
            nextLoginResult = Result.Failure(DataError.Remote.UNAUTHORIZED)
        }
        val repo = AuthRepositoryImpl(api, sessionManager)

        val result = repo.login("user@example.com", "wrong-pw")

        assertTrue(result is Result.Failure)
        assertEquals(DataError.Remote.UNAUTHORIZED, result.error)
        assertEquals(0, sessionManager.setSessionCallCount)
        assertEquals(0, sessionManager.clearSessionCallCount)
    }

    // endregion login

    // region register

    @Test
    fun `register success persists session and returns success`() = runTest {
        val sessionManager = FakeSessionManager()
        val api = FakeAuthApiService().apply {
            nextRegisterResult = Result.Success(tokenDto())
        }
        val repo = AuthRepositoryImpl(api, sessionManager)

        val result = repo.register("new@example.com", "pw")

        assertTrue(result is Result.Success)
        assertEquals(AUTH_INFO, result.data)
        assertEquals(1, sessionManager.setSessionCallCount)
    }

    @Test
    fun `register conflict does not persist session`() = runTest {
        val sessionManager = FakeSessionManager()
        val api = FakeAuthApiService().apply {
            nextRegisterResult = Result.Failure(DataError.Remote.CONFLICT)
        }
        val repo = AuthRepositoryImpl(api, sessionManager)

        val result = repo.register("existing@example.com", "pw")

        assertTrue(result is Result.Failure)
        assertEquals(DataError.Remote.CONFLICT, result.error)
        assertEquals(0, sessionManager.setSessionCallCount)
    }

    // endregion register

    // region logout

    @Test
    fun `logout without stored tokens does not call api and clears session`() = runTest {
        val sessionManager = FakeSessionManager() // no seed -> null tokens
        val api = FakeAuthApiService()
        val repo = AuthRepositoryImpl(api, sessionManager)

        val result = repo.logout()

        assertTrue(result is Result.Success)
        assertEquals(0, api.logoutCallCount)
        assertEquals(1, sessionManager.clearSessionCallCount)
    }

    @Test
    fun `logout with stored tokens calls api with tokens and clears session on success`() = runTest {
        val sessionManager = FakeSessionManager(
            initialAccessToken = "access-abc",
            initialRefreshToken = "refresh-xyz",
            initialUserId = "user-1",
        )
        val api = FakeAuthApiService().apply {
            nextLogoutResult = Result.Success(Unit)
        }
        val repo = AuthRepositoryImpl(api, sessionManager)

        val result = repo.logout()

        assertTrue(result is Result.Success)
        assertEquals(1, api.logoutCallCount)
        assertEquals("refresh-xyz", api.lastLogoutRefreshToken)
        assertEquals("access-abc", api.lastLogoutAccessToken)
        assertEquals(1, sessionManager.clearSessionCallCount)
    }

    @Test
    fun `logout clears session even when api call fails`() = runTest {
        val sessionManager = FakeSessionManager(
            initialAccessToken = "access-abc",
            initialRefreshToken = "refresh-xyz",
            initialUserId = "user-1",
        )
        val api = FakeAuthApiService().apply {
            nextLogoutResult = Result.Failure(DataError.Remote.SERVER_ERROR)
        }
        val repo = AuthRepositoryImpl(api, sessionManager)

        val result = repo.logout()

        assertTrue(result is Result.Failure)
        assertEquals(DataError.Remote.SERVER_ERROR, result.error)
        assertEquals(1, api.logoutCallCount)
        // Critical: local session is ALWAYS cleared, even on server failure, so the
        // user is reliably logged out locally.
        assertEquals(1, sessionManager.clearSessionCallCount)
    }

    // endregion logout

    // region refreshToken

    @Test
    fun `refreshToken without stored refresh token returns unauthorized and skips api`() = runTest {
        val sessionManager = FakeSessionManager() // no seed -> refreshToken is null
        val api = FakeAuthApiService()
        val repo = AuthRepositoryImpl(api, sessionManager)

        val result = repo.refreshToken()

        assertTrue(result is Result.Failure)
        assertEquals(DataError.Remote.UNAUTHORIZED, result.error)
        assertEquals(0, api.refreshTokenCallCount)
        assertEquals(0, sessionManager.setSessionCallCount)
    }

    @Test
    fun `refreshToken success persists new session`() = runTest {
        val sessionManager = FakeSessionManager(
            initialAccessToken = "old-access",
            initialRefreshToken = "old-refresh",
            initialUserId = "user-1",
        )
        val api = FakeAuthApiService().apply {
            nextRefreshResult = Result.Success(
                TokenResponseDto(
                    userId = "user-1",
                    accessToken = "new-access",
                    refreshToken = "new-refresh",
                ),
            )
        }
        val repo = AuthRepositoryImpl(api, sessionManager)

        val result = repo.refreshToken()

        assertTrue(result is Result.Success)
        assertEquals("new-access", result.data.accessToken)
        assertEquals("new-refresh", result.data.refreshToken)
        assertEquals(1, api.refreshTokenCallCount)
        assertEquals("old-refresh", api.lastRefreshToken)
        assertEquals(1, sessionManager.setSessionCallCount)
    }

    @Test
    fun `refreshToken failure does not persist new session`() = runTest {
        val sessionManager = FakeSessionManager(
            initialAccessToken = "old-access",
            initialRefreshToken = "old-refresh",
            initialUserId = "user-1",
        )
        val api = FakeAuthApiService().apply {
            nextRefreshResult = Result.Failure(DataError.Remote.UNAUTHORIZED)
        }
        val repo = AuthRepositoryImpl(api, sessionManager)

        val result = repo.refreshToken()

        assertTrue(result is Result.Failure)
        assertEquals(DataError.Remote.UNAUTHORIZED, result.error)
        assertEquals(0, sessionManager.setSessionCallCount)
    }

    // endregion refreshToken

    // region password reset

    @Test
    fun `requestPasswordReset delegates to api and returns its result`() = runTest {
        val sessionManager = FakeSessionManager()
        val api = FakeAuthApiService().apply {
            nextRequestPasswordResetResult = Result.Success(Unit)
        }
        val repo = AuthRepositoryImpl(api, sessionManager)

        val result = repo.requestPasswordReset("user@example.com")

        assertTrue(result is Result.Success)
        assertEquals(1, api.requestPasswordResetCallCount)
        assertEquals("user@example.com", api.lastRequestPasswordResetEmail)
        // Password reset must NOT touch the session.
        assertEquals(0, sessionManager.setSessionCallCount)
        assertEquals(0, sessionManager.clearSessionCallCount)
    }

    @Test
    fun `requestPasswordReset propagates api failure`() = runTest {
        val sessionManager = FakeSessionManager()
        val api = FakeAuthApiService().apply {
            nextRequestPasswordResetResult = Result.Failure(DataError.Remote.TOO_MANY_REQUESTS)
        }
        val repo = AuthRepositoryImpl(api, sessionManager)

        val result = repo.requestPasswordReset("user@example.com")

        assertTrue(result is Result.Failure)
        assertEquals(DataError.Remote.TOO_MANY_REQUESTS, result.error)
    }

    @Test
    fun `confirmPasswordReset delegates to api with token and new password`() = runTest {
        val sessionManager = FakeSessionManager()
        val api = FakeAuthApiService().apply {
            nextConfirmPasswordResetResult = Result.Success(Unit)
        }
        val repo = AuthRepositoryImpl(api, sessionManager)

        val result = repo.confirmPasswordReset(
            token = "reset-token",
            newPassword = "NewP@ss123",
        )

        assertTrue(result is Result.Success)
        assertEquals(1, api.confirmPasswordResetCallCount)
        assertEquals("reset-token", api.lastConfirmPasswordResetToken)
        assertEquals("NewP@ss123", api.lastConfirmPasswordResetNewPassword)
        assertEquals(0, sessionManager.setSessionCallCount)
    }

    @Test
    fun `confirmPasswordReset propagates api failure`() = runTest {
        val sessionManager = FakeSessionManager()
        val api = FakeAuthApiService().apply {
            nextConfirmPasswordResetResult = Result.Failure(DataError.Remote.BAD_REQUEST)
        }
        val repo = AuthRepositoryImpl(api, sessionManager)

        val result = repo.confirmPasswordReset("bad-token", "NewP@ss123")

        assertTrue(result is Result.Failure)
        assertEquals(DataError.Remote.BAD_REQUEST, result.error)
    }

    // endregion password reset

    // region helpers

    private companion object {
        val AUTH_INFO = AuthInfo(
            accessToken = "fake-access",
            refreshToken = "fake-refresh",
            userId = "fake-user",
        )

        fun tokenDto(): TokenResponseDto = TokenResponseDto(
            userId = "fake-user",
            accessToken = "fake-access",
            refreshToken = "fake-refresh",
        )
    }

    /**
     * Subclasses the real [AuthApiService] and overrides every public method with
     * a scripted response. The stub [HttpClient] and [TestDispatcherProvider] are
     * never actually exercised — every call is intercepted by the override.
     */
    private class FakeAuthApiService : AuthApiService(
        httpClient = HttpClient(
            MockEngine { _ ->
                respond(
                    content = "",
                    status = HttpStatusCode.OK,
                    headers = headersOf(),
                )
            },
        ),
        dispatchers = TestDispatcherProvider(),
    ) {

        var nextLoginResult: Result<TokenResponseDto, DataError.Remote> =
            Result.Failure(DataError.Remote.UNKNOWN)
        var nextRegisterResult: Result<TokenResponseDto, DataError.Remote> =
            Result.Failure(DataError.Remote.UNKNOWN)
        var nextLogoutResult: EmptyResult<DataError.Remote> = Result.Success(Unit)
        var nextRefreshResult: Result<TokenResponseDto, DataError.Remote> =
            Result.Failure(DataError.Remote.UNKNOWN)
        var nextRequestPasswordResetResult: EmptyResult<DataError.Remote> =
            Result.Success(Unit)
        var nextConfirmPasswordResetResult: EmptyResult<DataError.Remote> =
            Result.Success(Unit)

        var lastLoginEmail: String? = null
        var lastRegisterEmail: String? = null
        var lastRefreshToken: String? = null
        var lastLogoutAccessToken: String? = null
        var lastLogoutRefreshToken: String? = null
        var lastRequestPasswordResetEmail: String? = null
        var lastConfirmPasswordResetToken: String? = null
        var lastConfirmPasswordResetNewPassword: String? = null

        var loginCallCount: Int = 0
        var registerCallCount: Int = 0
        var logoutCallCount: Int = 0
        var refreshTokenCallCount: Int = 0
        var requestPasswordResetCallCount: Int = 0
        var confirmPasswordResetCallCount: Int = 0

        override suspend fun login(
            email: String,
            password: String,
        ): Result<TokenResponseDto, DataError.Remote> {
            loginCallCount++
            lastLoginEmail = email
            return nextLoginResult
        }

        override suspend fun register(
            email: String,
            password: String,
        ): Result<TokenResponseDto, DataError.Remote> {
            registerCallCount++
            lastRegisterEmail = email
            return nextRegisterResult
        }

        override suspend fun refreshToken(
            refreshToken: String,
        ): Result<TokenResponseDto, DataError.Remote> {
            refreshTokenCallCount++
            lastRefreshToken = refreshToken
            return nextRefreshResult
        }

        override suspend fun logout(
            refreshToken: String,
            accessToken: String,
        ): EmptyResult<DataError.Remote> {
            logoutCallCount++
            lastLogoutRefreshToken = refreshToken
            lastLogoutAccessToken = accessToken
            return nextLogoutResult
        }

        override suspend fun requestPasswordReset(
            email: String,
        ): EmptyResult<DataError.Remote> {
            requestPasswordResetCallCount++
            lastRequestPasswordResetEmail = email
            return nextRequestPasswordResetResult
        }

        override suspend fun confirmPasswordReset(
            token: String,
            newPassword: String,
        ): EmptyResult<DataError.Remote> {
            confirmPasswordResetCallCount++
            lastConfirmPasswordResetToken = token
            lastConfirmPasswordResetNewPassword = newPassword
            return nextConfirmPasswordResetResult
        }
    }

    // endregion helpers
}
