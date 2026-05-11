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
     *
     * The optional [email] argument is persisted alongside the tokens when supplied
     * (login provides it, refresh does not — refresh leaves the previously persisted
     * email untouched). UPG-001-036/-037/-038 — password-change phase 1 reads this
     * back via [getEmail] to fetch `/auth/params` for the user's current KDF set.
     *
     * ## Implementations MUST clear `MasterKeyStore` at every session-loss path
     *
     * [clearSession] does NOT clear [com.plcoding.foldio.core.domain.crypto.MasterKeyStore]
     * to keep platform dependencies out of [SessionManager] (the store has different
     * constructor shapes per platform; injecting it here would force an `expect class`
     * dependency into the test surface). Every caller that triggers a session clear
     * MUST also call `MasterKeyStore.clear()` *before or after* `clearSession()` so
     * the biometric-wrapped key cannot be used to silently continue a no-longer-valid
     * session. Current call sites that uphold this invariant:
     *
     * - `AuthRepositoryImpl.logout()` — calls `masterKeyStore.clear()` before
     *   `sessionManager.clearSession()`.
     * - `AuthRepositoryImpl.confirmPasswordChange()` — clears vault + store + session
     *   in that order.
     * - `installTokenInterceptor` (TokenInterceptor) — on `AUTH_TOKEN_REUSE` /
     *   `AUTH_INACTIVITY_EXPIRED` / `AUTH_TOKEN_EXPIRED`, clears master-key store
     *   then session.
     *
     * Future call sites (e.g. an SSE `SESSION_REVOKED` handler in Wave 3,
     * logout-all-devices) MUST follow the same pattern. See WARN-001 in the
     * UPG-001 code review.
     */
    suspend fun setSession(authInfo: AuthInfo, email: String? = null)

    /**
     * Clears persistent storage and emits `null` on [currentToken]. Safe to call when
     * already logged out.
     *
     * **Important:** This intentionally does NOT clear
     * [com.plcoding.foldio.core.domain.crypto.MasterKeyStore]. See the [setSession]
     * KDoc for the contract callers must follow.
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

    /**
     * Returns the email of the authenticated user, or `null` when logged out.
     * UPG-001-036/-037/-038 — password-change phase 1 needs this to fetch
     * `/auth/params` for the user's current KDF set.
     */
    suspend fun getEmail(): String?
}
