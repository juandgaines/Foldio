package com.plcoding.foldio.auth.data

import com.plcoding.foldio.auth.data.dto.AuthParamsRequestDto
import com.plcoding.foldio.auth.data.dto.AuthParamsResponseDto
import com.plcoding.foldio.auth.data.dto.LoginRequest
import com.plcoding.foldio.auth.data.dto.LoginRequestDto
import com.plcoding.foldio.auth.data.dto.LoginResponseDto
import com.plcoding.foldio.auth.data.dto.LogoutRequest
import com.plcoding.foldio.auth.data.dto.PasswordChangeConfirmRequestDto
import com.plcoding.foldio.auth.data.dto.PasswordChangeRequestDto
import com.plcoding.foldio.auth.data.dto.PasswordResetConfirmRequest
import com.plcoding.foldio.auth.data.dto.PasswordResetRequestDto
import com.plcoding.foldio.auth.data.dto.RefreshTokenRequest
import com.plcoding.foldio.auth.data.dto.RegisterRequest
import com.plcoding.foldio.auth.data.dto.RegisterRequestDto
import com.plcoding.foldio.auth.data.dto.RegisterResponseDto
import com.plcoding.foldio.auth.data.dto.ResendVerificationRequestDto
import com.plcoding.foldio.auth.data.dto.TokenResponseDto
import com.plcoding.foldio.core.data.network.getEmptyAuth
import com.plcoding.foldio.core.data.network.post
import com.plcoding.foldio.core.data.network.postAuth
import com.plcoding.foldio.core.data.network.postEmpty
import com.plcoding.foldio.core.data.network.postEmptyAuth
import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.EmptyResult
import com.plcoding.foldio.core.domain.util.Result
import io.ktor.client.HttpClient
import io.ktor.client.request.header
import kotlinx.coroutines.withContext

/**
 * Ktor-based implementation of the 9 zero-knowledge `/auth/...` endpoints.
 *
 * This class lives in the data layer and never surfaces DTOs past its return values
 * — the repository maps them to domain types before anyone else sees them.
 *
 * The auth-aware variants of `post` / `get` (`postAuth`, `postEmptyAuth`,
 * `getEmptyAuth`) parse 4xx response bodies as [ApiErrorDto] and map known server
 * `code`s to typed [AuthError] variants. Their return type widens from
 * `Result<T, DataError.Remote>` to `Result<T, DataError>` because the typed auth
 * errors live alongside the core enum (see `feedback_error_layer_boundaries`).
 *
 * Refresh + logout intentionally use the legacy [post] / [postEmpty] helpers — the
 * TokenInterceptor needs to inspect typed errors there, so those two are migrated
 * to the auth-aware helpers in a follow-up commit when the interceptor branches on
 * `DataError.Auth.*`.
 */
internal open class AuthApiService(
    private val httpClient: HttpClient,
    private val dispatchers: DispatcherProvider,
) {

    // region Legacy plaintext-password endpoints — replaced in commit 3
    //
    // These methods still exist so AuthRepositoryImpl keeps compiling during the
    // staged rewrite. They are removed in the next commit alongside the repository
    // rewrite.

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

    // endregion legacy

    // region ZK endpoints

    /**
     * Fetches the salt + KDF parameters the client must use to derive `authKey` for
     * [email]. For unknown emails the server returns a deterministic synthetic salt
     * to prevent timing-based enumeration (UPG-001-060).
     */
    open suspend fun getAuthParams(
        email: String,
    ): Result<AuthParamsResponseDto, DataError> {
        return httpClient.postAuth<AuthParamsRequestDto, AuthParamsResponseDto>(
            route = "/auth/params",
            body = AuthParamsRequestDto(email = email),
        )
    }

    /**
     * Stages a new account in PENDING_VERIFICATION state. The user must click the
     * link in the verification email before they can log in. Server returns 202 +
     * `{status: "PENDING_VERIFICATION"}`.
     */
    open suspend fun registerZk(
        body: RegisterRequestDto,
    ): Result<RegisterResponseDto, DataError> {
        return httpClient.postAuth<RegisterRequestDto, RegisterResponseDto>(
            route = "/auth/register",
            body = body,
        )
    }

    /**
     * Consumes a verification token from the email link. Returns 204 on success;
     * 400 AUTH_VERIFICATION_TOKEN_INVALID if the token is unknown / expired (24h
     * TTL) / already consumed.
     */
    open suspend fun verifyEmail(
        token: String,
    ): EmptyResult<DataError> {
        return httpClient.getEmptyAuth(
            route = "/auth/verify",
            queryParams = mapOf("token" to token),
        )
    }

    /**
     * Always returns 204 regardless of whether [email] is unknown / pending /
     * verified — the server preserves no-enumeration by design (UPG-001-062).
     */
    open suspend fun resendVerification(
        email: String,
    ): EmptyResult<DataError> {
        return httpClient.postEmptyAuth<ResendVerificationRequestDto>(
            route = "/auth/verify/resend",
            body = ResendVerificationRequestDto(email = email),
        )
    }

    /**
     * Exchanges `authKey` for a token pair + the wrapped master key. The server
     * compares `SHA-256(authKey)` against its stored hash; the client derives
     * `wrappingKey` separately under a domain-separated salt to unwrap the master
     * key (see [AuthRepositoryImpl]).
     *
     * 401 AUTH_INVALID_CREDENTIALS covers all failure modes (unknown email, pending
     * account, wrong authKey) — the typed error makes the call site code clear,
     * but the UI message must remain identical for all three (UPG-001-061).
     */
    open suspend fun loginZk(
        body: LoginRequestDto,
    ): Result<LoginResponseDto, DataError> {
        return httpClient.postAuth<LoginRequestDto, LoginResponseDto>(
            route = "/auth/login",
            body = body,
        )
    }

    /**
     * Phase 1 of the password change flow: stages a new credential bundle. Requires
     * an authenticated session; the access token is attached via the standard
     * Bearer interceptor since this is a non-`/auth/` body route.
     *
     * Note: the route is `/auth/password-change`, which the TokenInterceptor's
     * `sendWithoutRequest` filter would normally skip. The repository attaches the
     * Authorization header explicitly (mirroring how [logout] attaches it) so the
     * server sees Bearer credentials despite the `/auth/` prefix.
     *
     * Server returns 202 with no body. 401 AUTH_INVALID_CREDENTIALS if oldAuthKey
     * does not match the user's current credential.
     */
    open suspend fun changePassword(
        body: PasswordChangeRequestDto,
        accessToken: String,
    ): EmptyResult<DataError> {
        return httpClient.postEmptyAuth<PasswordChangeRequestDto>(
            route = "/auth/password-change",
            body = body,
            builder = {
                header("Authorization", "Bearer $accessToken")
            },
        )
    }

    /**
     * Phase 2 of the password change flow: confirms the staged bundle using the
     * token from the email. Sessionless by design — the token is the sole
     * credential. Server returns 204 and atomically (a) promotes the new
     * credential, (b) revokes every refresh token for the user.
     */
    open suspend fun confirmPasswordChange(
        token: String,
    ): EmptyResult<DataError> {
        return httpClient.postEmptyAuth<PasswordChangeConfirmRequestDto>(
            route = "/auth/password-change/confirm",
            body = PasswordChangeConfirmRequestDto(token = token),
        )
    }

    // endregion ZK

    // region unchanged endpoints (refresh + logout)

    /**
     * Exchanges a refresh token for a new token pair. The endpoint is public;
     * callers (TokenInterceptor, AuthRepository) must ensure no stale
     * `Authorization` header is attached — the skip-auth-routes rule in the
     * interceptor handles this for normal requests.
     *
     * Critical: the new refresh token MUST be persisted before any subsequent
     * request, otherwise the server's reuse-detection will revoke every session
     * for the user.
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
     * Revokes the refresh token server-side. Requires a valid Bearer token because
     * the endpoint is authenticated; the caller attaches it explicitly via
     * [accessToken] rather than going through the interceptor, since the
     * interceptor skips `/auth/` routes.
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

    // endregion unchanged
}
