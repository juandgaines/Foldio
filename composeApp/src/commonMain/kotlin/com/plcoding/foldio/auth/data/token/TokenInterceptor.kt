package com.plcoding.foldio.auth.data.token

import com.plcoding.foldio.auth.data.AuthApiService
import com.plcoding.foldio.auth.domain.SessionEventBus
import com.plcoding.foldio.auth.domain.SessionManager
import com.plcoding.foldio.core.data.network.BASE_URL_HTTP
import com.plcoding.foldio.core.domain.crypto.MasterKeyStore
import com.plcoding.foldio.core.domain.session.SessionCleanupParticipant
import com.plcoding.foldio.upload.domain.UploadRepository
import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.plugins.auth.Auth
import io.ktor.client.plugins.auth.authProviders
import io.ktor.client.plugins.auth.providers.BearerAuthProvider
import io.ktor.client.plugins.auth.providers.BearerTokens
import io.ktor.client.plugins.auth.providers.bearer
import io.ktor.client.statement.request

/**
 * Installs Ktor's native Bearer auth plugin, wired to [SessionManager] and the
 * shared [TokenRefresher].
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
 * - `refreshTokens`: called on 401. Defensively guards against `/auth/` paths
 *   (the explicit `markAsRefreshTokenRequest()` on
 *   [com.plcoding.foldio.auth.data.AuthApiService.refreshToken] is the primary
 *   circuit-breaker; the path check stays as belt-and-suspenders) and then
 *   delegates to [TokenRefresher.tryRefresh]. The refresher owns the mutex,
 *   the multi-waiter short-circuit, the master-key clear, and the
 *   SessionEvent emission — so the REST and SSE refresh paths share a single
 *   implementation.
 *
 * The plugin skips `/auth/` routes entirely so the refresh call itself never
 * recurses.
 */
/**
 * Backwards-compatible overload that constructs a [TokenRefresher] from the
 * legacy three-dependency shape. Production call sites in [CoreModule] should
 * prefer the [installTokenInterceptor] overload that takes an explicit
 * [TokenRefresher] (so the refresher is also injectable into
 * `KtorSyncRepository`). This overload exists so the pre-BUG-002 test setup
 * — which knew nothing about [TokenRefresher] — still compiles without
 * modification (Rule 11).
 */
internal fun HttpClientConfig<*>.installTokenInterceptor(
    sessionManager: SessionManager,
    sessionEventBus: SessionEventBus,
    masterKeyStore: MasterKeyStore,
    authApiServiceProvider: () -> AuthApiService,
    uploadRepositoryProvider: () -> UploadRepository,
    localDekCleanup: SessionCleanupParticipant,
) {
    installTokenInterceptor(
        sessionManager = sessionManager,
        tokenRefresher = TokenRefresher(
            sessionManager = sessionManager,
            sessionEventBus = sessionEventBus,
            masterKeyStore = masterKeyStore,
            authApiServiceProvider = authApiServiceProvider,
            uploadRepositoryProvider = uploadRepositoryProvider,
            localDekCleanup = localDekCleanup,
        ),
    )
}

/**
 * Drops Ktor's cached [BearerTokens] for every installed [BearerAuthProvider]
 * on this client. Necessary after a fresh login (or any token rotation that
 * happens OUTSIDE the `Auth` plugin's own `refreshTokens` flow): the plugin
 * caches [BearerTokens] returned by `loadTokens` for the HttpClient lifetime
 * and only re-reads them on a 401 → `refreshTokens` cycle. After a login the
 * cache still holds whatever was loaded at app-startup (often `null` on a
 * cold session) — so the very next request would fire with a stale / missing
 * `Authorization` header and the server would 403. Call this from any code
 * path that writes new tokens into [SessionManager] outside the refresh flow
 * (currently: AuthRepositoryImpl.login).
 */
internal fun HttpClient.invalidateBearerCache() {
    authProviders
        .filterIsInstance<BearerAuthProvider>()
        .forEach { it.clearToken() }
}

internal fun HttpClientConfig<*>.installTokenInterceptor(
    sessionManager: SessionManager,
    tokenRefresher: TokenRefresher,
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
                // never the source of the 401 there. (Defensive: the refresh POST
                // itself is also explicitly marked via markAsRefreshTokenRequest()
                // in AuthApiService.refreshToken, which is the primary
                // circuit-breaker; this path check guards any future caller that
                // forgets the marker.)
                val path = response.request.url.encodedPath
                if (path.contains("/auth/")) {
                    return@refreshTokens null
                }

                when (val outcome = tokenRefresher.tryRefresh(oldTokens?.accessToken)) {
                    is TokenRefresher.Outcome.Refreshed -> outcome.tokens
                    is TokenRefresher.Outcome.AlreadyRotated -> outcome.tokens
                    TokenRefresher.Outcome.Failed -> null
                }
            }

            // Send the Authorization header eagerly (instead of waiting for an
            // initial 401 challenge) — but ONLY to our own backend, and never to
            // the public /auth/ endpoints.
            //
            // Scoping to BASE_URL_HTTP is load-bearing, not just hygiene: the
            // decrypt-on-access download path (R5.4) fetches the file ciphertext
            // from a PRESIGNED S3 URL on a different host. S3 rejects a presigned
            // request that ALSO carries an Authorization header (two auth
            // mechanisms → 400/403), so an unscoped `!contains("/auth/")` predicate
            // silently broke every download (the failure was also invisible — that
            // fetch carries NO_BODY_LOG_HEADER). It would also LEAK the session
            // bearer token to S3/any external host the app fetches. The token must
            // only ever go to our backend.
            sendWithoutRequest { request ->
                val url = request.url.buildString()
                url.startsWith(BASE_URL_HTTP) && "/auth/" !in url
            }
        }
    }
}
