package com.plcoding.foldio.auth.data.token

import com.plcoding.foldio.auth.data.AuthApiService
import com.plcoding.foldio.auth.data.mappers.toAuthInfo
import com.plcoding.foldio.auth.domain.AuthError
import com.plcoding.foldio.auth.domain.SessionEvent
import com.plcoding.foldio.auth.domain.SessionEventBus
import com.plcoding.foldio.auth.domain.SessionManager
import com.plcoding.foldio.core.domain.crypto.MasterKeyStore
import com.plcoding.foldio.core.domain.util.Result
import io.ktor.client.HttpClientConfig
import io.ktor.client.plugins.auth.Auth
import io.ktor.client.plugins.auth.providers.BearerTokens
import io.ktor.client.plugins.auth.providers.bearer
import io.ktor.client.statement.request
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Mutex that guards the persistence side of a token refresh.
 *
 * Ktor's built-in Bearer auth plugin already serializes concurrent `refreshTokens { }`
 * callbacks internally, but we still need our own lock around the
 * `SessionManager.setSession()` / `clearSession()` calls to guarantee:
 *
 * 1. If 10 coroutines see a 401 at the same time, only ONE network refresh is made.
 *    (Ktor's internal lock handles this.)
 * 2. While one coroutine is writing new tokens to SecureTokenStorage, no other
 *    coroutine can read half-written values. (This mutex handles it.)
 *
 * These guarantees are critical because `POST /auth/refresh` consumes the supplied
 * refresh token on the server. Sending it twice triggers reuse-detection and revokes
 * every session for the user (see spec 001 §1.4).
 */
private val refreshMutex = Mutex()

/**
 * Installs Ktor's native Bearer auth plugin, wired to [SessionManager] and the
 * [AuthApiService] refresh endpoint.
 *
 * Behavior:
 *
 * - `loadTokens`: returns whatever is currently stored in [SessionManager]. Ktor
 *   attaches these as `Authorization: Bearer <accessToken>` on every request that
 *   the plugin decides to authenticate. The plugin automatically skips hosts that
 *   are not part of the known realm, but to be safe we also explicitly check for
 *   `/auth/` in `sendWithoutRequest` and return `false` there so we never attach a
 *   token to auth endpoints.
 *
 * - `refreshTokens`: called on 401. Acquires [refreshMutex] to serialize the
 *   persistence step, re-reads the current refresh token (a previous waiter may have
 *   already refreshed while we were queued), and calls `POST /auth/refresh`. On
 *   success, persists via [SessionManager.setSession] and returns the new pair. On
 *   failure, clears the session and returns `null` so the request propagates the
 *   original 401 to the caller.
 *
 * The plugin skips `/auth/` routes entirely so the refresh call itself never
 * recurses.
 */
internal fun HttpClientConfig<*>.installTokenInterceptor(
    sessionManager: SessionManager,
    sessionEventBus: SessionEventBus,
    masterKeyStore: MasterKeyStore,
    authApiServiceProvider: () -> AuthApiService,
) {
    install(Auth) {
        bearer {
            loadTokens {
                val accessToken = sessionManager.getAccessToken()
                val refreshToken = sessionManager.getRefreshToken()
                if (accessToken.isNullOrBlank() || refreshToken.isNullOrBlank()) {
                    null
                } else {
                    BearerTokens(accessToken = accessToken, refreshToken = refreshToken)
                }
            }

            refreshTokens {
                // Never attempt to refresh on an auth endpoint — the interceptor is
                // never the source of the 401 there.
                val path = response.request.url.encodedPath
                if (path.contains("/auth/")) {
                    return@refreshTokens null
                }

                refreshMutex.withLock {
                    // Another waiter may already have completed a refresh while we were
                    // queued. If the stored token differs from the one we sent with the
                    // failing request, just use the new one instead of making another
                    // network call.
                    val failedAccessToken = oldTokens?.accessToken
                    val currentAccessToken = sessionManager.getAccessToken()
                    val currentRefreshToken = sessionManager.getRefreshToken()

                    if (
                        currentAccessToken != null &&
                        currentRefreshToken != null &&
                        currentAccessToken != failedAccessToken
                    ) {
                        return@withLock BearerTokens(
                            accessToken = currentAccessToken,
                            refreshToken = currentRefreshToken,
                        )
                    }

                    if (currentRefreshToken.isNullOrBlank()) {
                        masterKeyStore.clear()
                        sessionManager.clearSession()
                        return@withLock null
                    }

                    // Lazy service resolution breaks the HttpClient -> AuthApiService
                    // -> HttpClient dependency cycle in Koin.
                    when (val refreshResult =
                        authApiServiceProvider().refreshToken(currentRefreshToken)) {
                        is Result.Success -> {
                            val authInfo = refreshResult.data.toAuthInfo()
                            sessionManager.setSession(authInfo)
                            BearerTokens(
                                accessToken = authInfo.accessToken,
                                refreshToken = authInfo.refreshToken,
                            )
                        }

                        is Result.Failure -> {
                            // Branch on the typed AuthError so the UI snackbar can
                            // render the right message before the user lands on
                            // login. SessionManager.clearSession() additionally
                            // clears MasterKeyVault + MasterKeyStore (UPG-001-024
                            // through UPG-001-026).
                            val event: SessionEvent = when (refreshResult.error) {
                                is AuthError.TokenReuse -> SessionEvent.TokenReuse
                                is AuthError.InactivityExpired -> SessionEvent.InactivityExpired
                                is AuthError.TokenExpired -> SessionEvent.TokenExpired
                                is AuthError.TokenInvalid -> SessionEvent.TokenInvalid
                                else -> SessionEvent.TokenInvalid
                            }
                            masterKeyStore.clear()
                            sessionManager.clearSession()
                            sessionEventBus.tryEmit(event)
                            null
                        }
                    }
                }
            }

            // Send the Authorization header eagerly on every non-auth endpoint
            // instead of waiting for an initial 401 challenge. Auth endpoints
            // are public and should not carry a Bearer token.
            sendWithoutRequest { request ->
                val path = request.url.buildString()
                !path.contains("/auth/")
            }
        }
    }
}
