package com.plcoding.foldio.auth.data.token

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.plcoding.foldio.core.data.encryption.CryptoProvider
import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/**
 * Android implementation of [SecureTokenStorage].
 *
 * Each value is encrypted with the app's Keystore-backed AES-256 key via
 * [CryptoProvider] and written to DataStore Preferences as a Base64 string. This
 * gives us:
 * 1. Tokens encrypted at rest (spec 015 requirement).
 * 2. Atomic persistence via DataStore's transactional `edit { }` API.
 * 3. Hardware-backed key material when the device supports it.
 *
 * Crypto operations are CPU-bound and run on [DispatcherProvider.default] to keep
 * the main thread responsive. I/O is handled by DataStore on its own dispatcher.
 */
@OptIn(ExperimentalEncodingApi::class)
actual class SecureTokenStorage(
    private val dataStore: DataStore<Preferences>,
    private val cryptoProvider: CryptoProvider,
    private val dispatchers: DispatcherProvider,
) : SecureTokenStore {

    actual override suspend fun saveTokens(
        accessToken: String,
        refreshToken: String,
        userId: String,
        email: String,
    ) {
        val encryptedAccess = encrypt(accessToken)
        val encryptedRefresh = encrypt(refreshToken)
        val encryptedUserId = encrypt(userId)
        val encryptedEmail = encrypt(email)
        dataStore.edit { prefs ->
            prefs[KEY_ACCESS_TOKEN] = encryptedAccess
            prefs[KEY_REFRESH_TOKEN] = encryptedRefresh
            prefs[KEY_USER_ID] = encryptedUserId
            prefs[KEY_EMAIL] = encryptedEmail
        }
    }

    actual override suspend fun getAccessToken(): String? = readAndDecrypt(KEY_ACCESS_TOKEN)

    actual override suspend fun getRefreshToken(): String? = readAndDecrypt(KEY_REFRESH_TOKEN)

    actual override suspend fun getUserId(): String? = readAndDecrypt(KEY_USER_ID)

    actual override suspend fun getEmail(): String? = readAndDecrypt(KEY_EMAIL)

    actual override suspend fun clearTokens() {
        dataStore.edit { prefs ->
            prefs.remove(KEY_ACCESS_TOKEN)
            prefs.remove(KEY_REFRESH_TOKEN)
            prefs.remove(KEY_USER_ID)
            prefs.remove(KEY_EMAIL)
        }
    }

    private suspend fun encrypt(plaintext: String): String = withContext(dispatchers.default) {
        val cipherBytes = cryptoProvider.encrypt(plaintext.encodeToByteArray())
        Base64.encode(cipherBytes)
    }

    private suspend fun readAndDecrypt(key: Preferences.Key<String>): String? {
        val encoded = dataStore.data.first()[key] ?: return null
        return withContext(dispatchers.default) {
            try {
                val cipherBytes = Base64.decode(encoded)
                cryptoProvider.decrypt(cipherBytes).decodeToString()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
        }
    }

    private companion object {
        val KEY_ACCESS_TOKEN = stringPreferencesKey("secure_access_token")
        val KEY_REFRESH_TOKEN = stringPreferencesKey("secure_refresh_token")
        val KEY_USER_ID = stringPreferencesKey("secure_user_id")
        val KEY_EMAIL = stringPreferencesKey("secure_email")
    }
}
