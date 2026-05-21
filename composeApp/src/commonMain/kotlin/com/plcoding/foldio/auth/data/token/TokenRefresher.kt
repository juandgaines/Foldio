package com.plcoding.foldio.auth.data.token

import com.plcoding.foldio.auth.data.AuthApiService
import com.plcoding.foldio.auth.data.mappers.toAuthInfo
import com.plcoding.foldio.auth.domain.AuthError
import com.plcoding.foldio.auth.domain.SessionEvent
import com.plcoding.foldio.auth.domain.SessionEventBus
import com.plcoding.foldio.auth.domain.SessionManager
import com.plcoding.foldio.core.domain.crypto.MasterKeyStore
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.upload.domain.UploadRepository
import kotlinx.coroutines.CancellationException
import io.ktor.client.plugins.auth.providers.BearerTokens
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Single source of truth for "refresh the access/refresh token pair and persist
 * the result", callable from BOTH the REST [installTokenInterceptor] path (on a
 * 401 from a non-`/auth/` endpoint) AND the SSE retry path
 * ([com.plcoding.foldio.sync.data.KtorSyncRepository] on a 401/403 from
 * `/sync/events`).
 *
 * Owns [refreshMutex] — the lock around the SecureTokenStorage write step — so
 * concurrent callers (e.g. REST 401 + SSE 403 firing at the same moment) end up
 * serialised through a single network refresh; the second caller sees the
 * already-rotated tokens and returns [Outcome.AlreadyRotated] without burning a
 * second `POST /auth/refresh` (which would trigger server-side reuse detection
 * and revoke every session for the user — see spec 001 §1.4).
 *
 * Failures clear `MasterKeyStore` and the [SessionManager] session, then emit
 * the appropriate [SessionEvent] so the root snackbar can render the right
 * message before navigation gates the user back to login.
 *
 * Lazy resolution of [AuthApiService] via [authApiServiceProvider] breaks the
 * `HttpClient → AuthApiService → HttpClient` Koin cycle.
 */
internal open class TokenRefresher(
    private val sessionManager: SessionManager,
    private val sessionEventBus: SessionEventBus,
    private val masterKeyStore: MasterKeyStore,
    private val authApiServiceProvider: () -> AuthApiService,
    // R5.2c / ADR-011 — lazy provider so the
    // TokenRefresher ↔ HttpClient ↔ UploadApiService ↔ UploadRepository cycle
    // breaks at construction time. Same pattern as [authApiServiceProvider].
    // Called at clear-time only (not in the hot path), so the lookup cost is
    // amortised over user-facing rare events (TokenReuse, etc.).
    private val uploadRepositoryProvider: () -> UploadRepository,
) {

    /**
     * Outcome of a single [tryRefresh] call. Distinct variants for the two
     * success cases (we did the refresh vs. somebody else did and we reused
     * their tokens) so callers that need to know — e.g. the SSE
     * `justRefreshed` flag — can distinguish.
     */
    sealed interface Outcome {
        /** This caller did the network refresh and persisted the new pair. */
        data class Refreshed(val tokens: BearerTokens) : Outcome

        /** Another caller refreshed while we were queued on [refreshMutex]; reuse their pair. */
        data class AlreadyRotated(val tokens: BearerTokens) : Outcome

        /**
         * Refresh failed and the session has been cleared. The upstream session
         * gate ([SessionManager.isLoggedIn]) will flip to `false`, which closes
         * the SSE flow and routes the user back to login.
         */
        data object Failed : Outcome
    }

    /**
     * Attempts to refresh the token pair under [refreshMutex].
     *
     * @param failedAccessToken the access token that produced the auth failure
     *   that triggered this call. Used to detect the "another waiter already
     *   refreshed" race: if [SessionManager]'s current access token differs
     *   from this value at the moment we acquire the lock, we know our refresh
     *   is no longer needed and we return [Outcome.AlreadyRotated] with the
     *   new pair. Pass `null` from call sites that don't have a specific
     *   failing token in hand (e.g. SSE, where the failure was a 401/403 on a
     *   socket request that didn't expose the bearer it carried).
     */
    open suspend fun tryRefresh(failedAccessToken: String? = null): Outcome =
        refreshMutex.withLock {
            // Another waiter may already have completed a refresh while we were
            // queued. If the stored token differs from the one we sent with the
            // failing request, just use the new one instead of making another
            // network call.
            val currentAccessToken = sessionManager.getAccessToken()
            val currentRefreshToken = sessionManager.getRefreshToken()

            if (
                currentAccessToken != null &&
                currentRefreshToken != null &&
                currentAccessToken != failedAccessToken
            ) {
                return@withLock Outcome.AlreadyRotated(
                    BearerTokens(
                        accessToken = currentAccessToken,
                        refreshToken = currentRefreshToken,
                    )
                )
            }

            if (currentRefreshToken.isNullOrBlank()) {
                masterKeyStore.clear()
                // R5.2c / ADR-011 — cancel in-flight upload Workers BEFORE
                // wiping the Worker slot so they terminate cooperatively
                // rather than hitting a missing key on the next chunk read.
                cancelAllUploadsBestEffort()
                // R5.2b / ADR-011 — Worker slot wiped in lockstep with the
                // foreground enrolment so background uploads cannot continue
                // under a now-orphaned key.
                masterKeyStore.clearWorkerKey()
                sessionManager.clearSession()
                return@withLock Outcome.Failed
            }

            // Lazy service resolution breaks the HttpClient -> AuthApiService
            // -> HttpClient dependency cycle in Koin.
            when (val refreshResult =
                authApiServiceProvider().refreshToken(currentRefreshToken)) {
                is Result.Success -> {
                    val authInfo = refreshResult.data.toAuthInfo()
                    sessionManager.setSession(authInfo)
                    Outcome.Refreshed(
                        BearerTokens(
                            accessToken = authInfo.accessToken,
                            refreshToken = authInfo.refreshToken,
                        )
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
                    // R5.2c / ADR-011 — cancel in-flight upload Workers BEFORE
                    // wiping the Worker slot so they terminate cooperatively
                    // rather than hitting a missing key on the next chunk read.
                    cancelAllUploadsBestEffort()
                    // R5.2b / ADR-011 — Worker slot must be wiped on
                    // AUTH_TOKEN_REUSE / InactivityExpired / TokenExpired etc.
                    // alongside the foreground enrolment.
                    masterKeyStore.clearWorkerKey()
                    sessionManager.clearSession()
                    sessionEventBus.tryEmit(event)
                    Outcome.Failed
                }
            }
        }

    /**
     * Lazily resolves [UploadRepository] and best-effort cancels every
     * in-flight Worker. Never throws — token-refresh failure paths cannot
     * be blocked on the upload subsystem; the worst case is a Worker
     * surfacing a benign failure on its next chunk read.
     */
    private suspend fun cancelAllUploadsBestEffort() {
        try {
            uploadRepositoryProvider().cancelAllUploads()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            // Swallowed — see KDoc.
        }
    }

    private companion object {
        /**
         * Mutex that guards the persistence side of a token refresh.
         *
         * Ktor's built-in Bearer auth plugin already serializes concurrent
         * `refreshTokens { }` callbacks internally, but the SSE retry path
         * does NOT go through that plugin — it calls [tryRefresh] directly.
         * This mutex therefore guarantees that REST + SSE refresh paths
         * funnel through a single critical section:
         *
         * 1. If 10 coroutines see a 401/403 at the same time, only ONE
         *    network refresh is made.
         * 2. While one coroutine is writing new tokens to SecureTokenStorage,
         *    no other coroutine can read half-written values.
         *
         * These guarantees are critical because `POST /auth/refresh` consumes
         * the supplied refresh token on the server. Sending it twice triggers
         * reuse-detection and revokes every session for the user (see spec
         * 001 §1.4).
         */
        private val refreshMutex = Mutex()
    }
}
