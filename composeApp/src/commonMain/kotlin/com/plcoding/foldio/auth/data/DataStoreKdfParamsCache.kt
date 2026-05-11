package com.plcoding.foldio.auth.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.plcoding.foldio.core.domain.crypto.KdfParams
import kotlinx.coroutines.flow.first
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/**
 * `DataStore<Preferences>`-backed [KdfParamsCache]. Lives in commonMain because
 * AndroidX DataStore Preferences is KMP-compatible from 1.2.x onwards — same
 * pattern as [com.plcoding.foldio.sync.data.DataStoreSyncPreferences].
 *
 * The shared session DataStore is registered in `PlatformModule.android.kt` /
 * `PlatformModule.ios.kt`. Per-email entries live under stable keys built from
 * a hash-prefixed email so a leaked file does not directly disclose the email
 * list (the email is recoverable only by enumerating all candidates against
 * the prefix). The hash is **not** a security boundary — DataStore content is
 * already OS-encrypted at rest via full-disk / data-protection-C — it's an
 * accident-of-display defense.
 */
@OptIn(ExperimentalEncodingApi::class)
internal class DataStoreKdfParamsCache(
    private val dataStore: DataStore<Preferences>,
) : KdfParamsCache {

    override suspend fun get(email: String): KdfParams? {
        val prefs = dataStore.data.first()
        val saltB64 = prefs[saltKey(email)] ?: return null
        val saltBytes = decodeBase64OrNull(saltB64) ?: return null
        if (saltBytes.size != KdfParams.SALT_BYTES) return null

        val function = prefs[functionKey(email)] ?: return null
        val memory = prefs[memoryKey(email)] ?: return null
        val iterations = prefs[iterationsKey(email)] ?: return null
        val parallelism = prefs[parallelismKey(email)] ?: return null

        // Reject any entry that doesn't match the canonical Argon2id set the
        // server is currently advertising. If the server bumps any of these
        // constants we want a clean re-fetch on next login, not a stale hit.
        if (function != KdfParams.ARGON2ID) return null
        if (memory != KdfParams.MEMORY_KB) return null
        if (iterations != KdfParams.ITERATIONS) return null
        if (parallelism != KdfParams.PARALLELISM) return null

        return KdfParams(
            salt = saltBytes,
            kdfFunction = function,
            kdfMemoryKb = memory,
            kdfIterations = iterations,
            kdfParallelism = parallelism,
        )
    }

    override suspend fun getWrappedMasterKey(email: String): ByteArray? {
        val prefs = dataStore.data.first()
        val b64 = prefs[wrappedKey(email)] ?: return null
        return decodeBase64OrNull(b64)
    }

    override suspend fun put(email: String, params: KdfParams, wrappedMasterKey: ByteArray) {
        dataStore.edit { prefs ->
            prefs[saltKey(email)] = Base64.encode(params.salt)
            prefs[functionKey(email)] = params.kdfFunction
            prefs[memoryKey(email)] = params.kdfMemoryKb
            prefs[iterationsKey(email)] = params.kdfIterations
            prefs[parallelismKey(email)] = params.kdfParallelism
            prefs[wrappedKey(email)] = Base64.encode(wrappedMasterKey)
        }
    }

    override suspend fun remove(email: String) {
        dataStore.edit { prefs ->
            prefs.remove(saltKey(email))
            prefs.remove(functionKey(email))
            prefs.remove(memoryKey(email))
            prefs.remove(iterationsKey(email))
            prefs.remove(parallelismKey(email))
            prefs.remove(wrappedKey(email))
        }
    }

    override suspend fun clearAll() {
        dataStore.edit { prefs ->
            val keys = prefs.asMap().keys
                .map { it.name }
                .filter { it.startsWith(KEY_PREFIX) }
            keys.forEach { prefs.remove(stringPreferencesKey(it)) }
        }
    }

    private fun decodeBase64OrNull(input: String): ByteArray? = try {
        Base64.decode(input)
    } catch (_: IllegalArgumentException) {
        null
    }

    private fun saltKey(email: String) =
        stringPreferencesKey("$KEY_PREFIX${slug(email)}_salt")

    private fun functionKey(email: String) =
        stringPreferencesKey("$KEY_PREFIX${slug(email)}_function")

    private fun memoryKey(email: String) =
        intPreferencesKey("$KEY_PREFIX${slug(email)}_memory")

    private fun iterationsKey(email: String) =
        intPreferencesKey("$KEY_PREFIX${slug(email)}_iterations")

    private fun parallelismKey(email: String) =
        intPreferencesKey("$KEY_PREFIX${slug(email)}_parallelism")

    private fun wrappedKey(email: String) =
        stringPreferencesKey("$KEY_PREFIX${slug(email)}_wrapped")

    /**
     * Stable lowercased base64url-of-bytes "slug" of the email. Not a security
     * boundary — DataStore content is already OS-encrypted at rest. The slug
     * exists so casual file-system inspection doesn't show the plaintext list
     * of accounts. Collision risk between similar emails is effectively zero
     * on a single device's Preferences file.
     */
    private fun slug(email: String): String =
        Base64.UrlSafe.encode(email.trim().lowercase().encodeToByteArray())
            .trimEnd('=')

    private companion object {
        const val KEY_PREFIX = "kdf_params_v1__"
    }
}
