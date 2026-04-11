package com.plcoding.foldio.auth.domain

import kotlinx.coroutines.flow.StateFlow

/**
 * App-wide source of truth for the current authenticated session.
 *
 * Implementations are expected to hydrate from encrypted persistent storage on first
 * access and keep [currentToken] / [isLoggedIn] in sync with both login/logout flows
 * and transparent token refreshes performed by the HTTP layer.
 */
interface SessionManager {

    /**
     * Latest access token, or `null` when the user is logged out.
     * Observers (UI, interceptor) should react to changes from this flow rather than
     * polling [getAccessToken].
     */
    val currentToken: StateFlow<String?>

    /** Convenience flow derived from [currentToken]. */
    val isLoggedIn: StateFlow<Boolean>

    /**
     * Emits `false` until the implementation has attempted to load persisted tokens
     * from secure storage on startup, then flips to `true` — regardless of whether the
     * user is logged in. Consumers (e.g. `App.kt`'s root NavHost gate) should wait for
     * this to become `true` before making routing decisions based on [isLoggedIn], so
     * the login screen doesn't briefly flash during a cold start with a persisted
     * session.
     */
    val isHydrated: StateFlow<Boolean>

    /**
     * Persists the given [authInfo] (encrypted) and publishes the new access token on
     * [currentToken]. Called on login, register, and every successful token refresh.
     */
    suspend fun setSession(authInfo: AuthInfo)

    /**
     * Clears persistent storage and emits `null` on [currentToken]. Safe to call when
     * already logged out.
     */
    suspend fun clearSession()

    /**
     * Returns the current access token from secure storage. Suspends because the first
     * call may need to decrypt the stored ciphertext. Returns `null` when logged out.
     */
    suspend fun getAccessToken(): String?

    /**
     * Returns the current refresh token from secure storage. Used by the TokenInterceptor
     * when it needs to obtain a new access token on a 401 response.
     */
    suspend fun getRefreshToken(): String?

    /**
     * Returns the id of the authenticated user, or `null` when logged out.
     */
    suspend fun getUserId(): String?
}
