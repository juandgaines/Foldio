package com.plcoding.foldio.auth.data

import com.plcoding.foldio.auth.data.dto.LoginRequest
import com.plcoding.foldio.auth.data.dto.LogoutRequest
import com.plcoding.foldio.auth.data.dto.PasswordResetConfirmRequest
import com.plcoding.foldio.auth.data.dto.PasswordResetRequestDto
import com.plcoding.foldio.auth.data.dto.RefreshTokenRequest
import com.plcoding.foldio.auth.data.dto.RegisterRequest
import com.plcoding.foldio.auth.data.dto.TokenResponseDto
import com.plcoding.foldio.core.data.network.post
import com.plcoding.foldio.core.data.network.postEmpty
import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.EmptyResult
import com.plcoding.foldio.core.domain.util.Result
import io.ktor.client.HttpClient
import io.ktor.client.request.header
import kotlinx.coroutines.withContext

/**
 * Ktor-based implementation of the 6 `POST /auth/...` endpoints.
 *
 * This class intentionally lives in the data layer and never surfaces DTOs past its
 * return values — the repository maps them to domain types before anyone else sees
 * them. I/O work is dispatched onto [DispatcherProvider.io] so this is main-safe.
 *
 * The endpoints `/auth/password-reset/request`, `/auth/password-reset/confirm` and
 * `/auth/logout` return `204 No Content` and use [postEmpty] to avoid deserializing
 * an empty body.
 */
internal open class AuthApiService(
    private val httpClient: HttpClient,
    private val dispatchers: DispatcherProvider,
) {

    open suspend fun login(
        email: String,
        password: String,
    ): Result<TokenResponseDto, DataError.Remote> = withContext(dispatchers.io) {
        httpClient.post<LoginRequest, TokenResponseDto>(
            route = "/auth/login",
            body = LoginRequest(email = email, password = password),
        )
    }

    open suspend fun register(
        email: String,
        password: String,
    ): Result<TokenResponseDto, DataError.Remote> = withContext(dispatchers.io) {
        httpClient.post<RegisterRequest, TokenResponseDto>(
            route = "/auth/register",
            body = RegisterRequest(email = email, password = password),
        )
    }

    /**
     * Exchanges a refresh token for a new token pair. The endpoint is public; callers
     * (TokenInterceptor, AuthRepository) must ensure no stale `Authorization` header
     * is attached — the skip-auth-routes rule in the interceptor handles this for
     * normal requests.
     *
     * Critical: the new refresh token MUST be persisted before any subsequent request,
     * otherwise the server's reuse-detection will revoke every session for the user.
     */
    open suspend fun refreshToken(
        refreshToken: String,
    ): Result<TokenResponseDto, DataError.Remote> = withContext(dispatchers.io) {
        httpClient.post<RefreshTokenRequest, TokenResponseDto>(
            route = "/auth/refresh",
            body = RefreshTokenRequest(refreshToken = refreshToken),
        )
    }

    /**
     * Revokes the refresh token server-side. Requires a valid Bearer token because the
     * endpoint is authenticated; the caller attaches it explicitly via [accessToken]
     * rather than going through the interceptor, since the interceptor skips `/auth/`
     * routes.
     */
    open suspend fun logout(
        refreshToken: String,
        accessToken: String,
    ): EmptyResult<DataError.Remote> = withContext(dispatchers.io) {
        httpClient.postEmpty(
            route = "/auth/logout",
            body = LogoutRequest(refreshToken = refreshToken),
            builder = {
                header("Authorization", "Bearer $accessToken")
            },
        )
    }

    open suspend fun requestPasswordReset(
        email: String,
    ): EmptyResult<DataError.Remote> = withContext(dispatchers.io) {
        httpClient.postEmpty(
            route = "/auth/password-reset/request",
            body = PasswordResetRequestDto(email = email),
        )
    }

    open suspend fun confirmPasswordReset(
        token: String,
        newPassword: String,
    ): EmptyResult<DataError.Remote> = withContext(dispatchers.io) {
        httpClient.postEmpty(
            route = "/auth/password-reset/confirm",
            body = PasswordResetConfirmRequest(token = token, newPassword = newPassword),
        )
    }
}
