package com.plcoding.foldio.auth.data.token

/**
 * Platform-specific encrypted storage for the 4 session values the app cares about
 * (access token, refresh token, user id, email).
 *
 * Spec 015 mandates that session tokens are encrypted at rest. Each platform
 * satisfies that rule differently:
 *
 * - Android: the full [SessionData] is JSON-encoded then wrapped in a
 *   Keystore-backed AES-256-CBC envelope by
 *   [com.plcoding.foldio.core.data.encryption.CryptoProvider] and written to a
 *   single typed `DataStore<SessionData>` file.
 *
 * - iOS: the JSON-encoded [SessionData] is stored as a single Keychain
 *   generic-password item, which the OS already encrypts at rest. No
 *   application-level encryption is required.
 *
 * Operations are `suspend` to keep callers main-safe; implementations may perform
 * synchronous crypto on a background dispatcher internally.
 *
 * All four values are treated as a single atomic session: [saveTokens] writes
 * them as one blob, [clearTokens] removes the blob, and reading back any field
 * while the others are missing must return `null` for consistency.
 */
expect class SecureTokenStorage : SecureTokenStore {

    /**
     * Persists the 4 session values, overwriting any previously stored session.
     */
    override suspend fun saveTokens(
        accessToken: String,
        refreshToken: String,
        userId: String,
        email: String,
    )

    /** Returns the current access token, or `null` when the user is logged out. */
    override suspend fun getAccessToken(): String?

    /** Returns the current refresh token, or `null` when the user is logged out. */
    override suspend fun getRefreshToken(): String?

    /** Returns the authenticated user id, or `null` when the user is logged out. */
    override suspend fun getUserId(): String?

    /** Returns the authenticated user's email, or `null` when the user is logged out. */
    override suspend fun getEmail(): String?

    /** Removes all persisted session values. Safe to call when already cleared. */
    override suspend fun clearTokens()
}
