package com.plcoding.foldio.auth.data.token

/**
 * Interface layer over the platform-specific [SecureTokenStorage] expect class.
 *
 * Exists so that [com.plcoding.foldio.auth.data.SessionManagerImpl] and test code can
 * depend on an abstraction instead of the `expect class`, which cannot be faked from
 * `commonTest` (expect/actual declarations have no commonTest actual).
 *
 * Both platform actuals of [SecureTokenStorage] implement this interface.
 */
interface SecureTokenStore {

    /**
     * Persists the 4 session values, overwriting any previously stored session.
     *
     * The email is persisted alongside the tokens so feature flows that need the
     * current user's email (notably password-change phase 1, which must fetch
     * `/auth/params` for the user's current KDF set) can recover it across the
     * encrypted session blob without ViewModel-level wiring. Email is treated as
     * part of the session record: written by [saveTokens], removed by
     * [clearTokens], and never persisted independently. UPG-001-036/-037/-038.
     */
    suspend fun saveTokens(
        accessToken: String,
        refreshToken: String,
        userId: String,
        email: String,
    )

    /** Returns the current access token, or `null` when the user is logged out. */
    suspend fun getAccessToken(): String?

    /** Returns the current refresh token, or `null` when the user is logged out. */
    suspend fun getRefreshToken(): String?

    /** Returns the authenticated user id, or `null` when the user is logged out. */
    suspend fun getUserId(): String?

    /**
     * Returns the authenticated user's email, or `null` when the user is logged
     * out. Persisted with the rest of the session record by [saveTokens].
     */
    suspend fun getEmail(): String?

    /** Removes all persisted session values. Safe to call when already cleared. */
    suspend fun clearTokens()
}
