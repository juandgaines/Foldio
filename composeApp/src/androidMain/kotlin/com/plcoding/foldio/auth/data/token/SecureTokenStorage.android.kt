package com.plcoding.foldio.auth.data.token

import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/**
 * Android implementation of [SecureTokenStorage].
 *
 * FIX-LOOP-7 plan (2b) — single-blob session storage. The 4 per-field
 * encrypted Preferences strings the previous implementation maintained are
 * replaced by a single `DataStore<SessionData>` typed store backed by
 * [EncryptedSessionDataSerializer], which JSON-encodes the whole
 * [SessionData] then wraps it in [com.plcoding.foldio.core.data.encryption.CryptoProvider]'s
 * AES-256-CBC envelope before writing.
 *
 * Result:
 *  - 1 encrypt + 1 write per save (was 4 + 4).
 *  - 1 read + 1 decrypt per load (was 4 + 4).
 *  - Atomicity is "write-or-not" — `DataStore.updateData { }` is
 *    transactional at the typed-blob level; partial corruption is no longer
 *    a representable state.
 *  - Schema migrations (adding fields) become additive `@Serializable`
 *    changes with default values (lenient JSON parse handles missing keys).
 *
 * Crypto runs on [DispatcherProvider.default] via the DataStore's own
 * dispatcher (DataStore serialises reads/writes onto its internal
 * `Dispatchers.IO`-derived scope). The decode/decrypt CPU cost is small
 * enough not to need an extra `withContext` wrap, but we wrap reads
 * defensively so a slow decrypt doesn't block the caller's coroutine.
 */
actual class SecureTokenStorage(
    private val sessionDataStore: SessionDataStore,
    private val dispatchers: DispatcherProvider,
) : SecureTokenStore {

    // Unwrap the Koin-disambiguation wrapper once; the rest of the class treats
    // it as a plain DataStore<SessionData>.
    private val dataStore = sessionDataStore.delegate

    actual override suspend fun saveTokens(
        accessToken: String,
        refreshToken: String,
        userId: String,
        email: String,
    ) {
        dataStore.updateData {
            SessionData(
                accessToken = accessToken,
                refreshToken = refreshToken,
                userId = userId,
                email = email,
            )
        }
    }

    actual override suspend fun getAccessToken(): String? = read { it.accessToken }

    actual override suspend fun getRefreshToken(): String? = read { it.refreshToken }

    actual override suspend fun getUserId(): String? = read { it.userId }

    actual override suspend fun getEmail(): String? = read { it.email }

    actual override suspend fun clearTokens() {
        dataStore.updateData { SessionData.EMPTY }
    }

    /**
     * Reads the current [SessionData] snapshot once and pulls the requested
     * field. Empty strings → `null` so the rest of the auth flow keeps its
     * "absent token == not logged in" semantics.
     */
    private suspend inline fun read(crossinline selector: (SessionData) -> String): String? =
        withContext(dispatchers.default) {
            val data = dataStore.data.first()
            selector(data).takeIf { it.isNotEmpty() }
        }
}
