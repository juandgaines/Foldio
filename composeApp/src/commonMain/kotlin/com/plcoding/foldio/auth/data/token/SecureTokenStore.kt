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
     * Persists the 3 session values, overwriting any previously stored session.
     */
    suspend fun saveTokens(
        accessToken: String,
        refreshToken: String,
        userId: String,
    )

    /** Returns the current access token, or `null` when the user is logged out. */
    suspend fun getAccessToken(): String?

    /** Returns the current refresh token, or `null` when the user is logged out. */
    suspend fun getRefreshToken(): String?

    /** Returns the authenticated user id, or `null` when the user is logged out. */
    suspend fun getUserId(): String?

    /** Removes all persisted session values. Safe to call when already cleared. */
    suspend fun clearTokens()
}
