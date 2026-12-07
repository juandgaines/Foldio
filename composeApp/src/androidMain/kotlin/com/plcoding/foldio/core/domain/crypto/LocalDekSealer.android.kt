package com.plcoding.foldio.core.domain.crypto

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.ProviderException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/**
 * Android actual of [LocalDekSealer] (ADR-038 §3): AES-256-GCM under one AndroidKeyStore key
 * with no user-auth requirement, so Workers can open a `localDek` with nobody present.
 * `localDek = base64(iv(12) ‖ ciphertext ‖ tag(16))`.
 */
@OptIn(ExperimentalEncodingApi::class)
class AndroidLocalDekSealer(
    private val dispatchers: DispatcherProvider,
) : LocalDekSealer {

    // Regenerating the alias would orphan every localDek sealed so far, so creation is serialised.
    private val keyMutex = Mutex()

    override suspend fun seal(dek: ByteArray): String = withContext(dispatchers.io) {
        try {
            val key = keyMutex.withLock { loadKey() ?: createKey() }
            val cipher = Cipher.getInstance(AES_GCM_NO_PADDING).apply { init(Cipher.ENCRYPT_MODE, key) }
            Base64.encode(cipher.iv + cipher.doFinal(dek))
        } catch (e: GeneralSecurityException) {
            throw LocalDekSealException("local DEK seal failed", e)
        } catch (e: ProviderException) {
            throw LocalDekSealException("local DEK seal failed", e)
        } catch (e: IOException) {
            throw LocalDekSealException("local DEK seal failed", e)
        }
    }

    override suspend fun open(localDek: String): ByteArray? = withContext(dispatchers.io) {
        val blob = try {
            Base64.decode(localDek)
        } catch (e: IllegalArgumentException) {
            return@withContext null
        }
        if (blob.size <= IV_BYTES + TAG_BYTES) return@withContext null
        try {
            val key = keyMutex.withLock { loadKey() } ?: return@withContext null
            val cipher = Cipher.getInstance(AES_GCM_NO_PADDING).apply {
                init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, blob, 0, IV_BYTES))
            }
            cipher.doFinal(blob, IV_BYTES, blob.size - IV_BYTES)
        } catch (e: GeneralSecurityException) {
            null
        } catch (e: ProviderException) {
            null
        } catch (e: IOException) {
            null
        }
    }

    override suspend fun clear() = withContext(dispatchers.io) {
        keyMutex.withLock {
            try {
                val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
                if (ks.containsAlias(ALIAS)) ks.deleteEntry(ALIAS)
            } catch (e: GeneralSecurityException) {
                // An unopenable keystore has no key left to invalidate.
            } catch (e: ProviderException) {
                // Keystore HAL hiccup: logout must still complete.
            } catch (e: IOException) {
                // Same: nothing reachable to delete.
            }
        }
    }

    private fun loadKey(): SecretKey? {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        return (ks.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)?.secretKey
    }

    private fun createKey(): SecretKey {
        val builder = KeyGenParameterSpec.Builder(
            ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setKeySize(KEY_SIZE_BITS)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setRandomizedEncryptionRequired(true)
            .setUserAuthenticationRequired(false)
            .setIsStrongBoxBacked(true)
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        return try {
            generator.init(builder.build())
            generator.generateKey()
        } catch (e: ProviderException) {
            // StrongBoxUnavailableException is a ProviderException: fall back to the TEE.
            createTeeKey(generator, builder)
        } catch (e: GeneralSecurityException) {
            // Some OEM builds reject StrongBox with InvalidAlgorithmParameterException / KeyStoreException.
            createTeeKey(generator, builder)
        }
    }

    private fun createTeeKey(generator: KeyGenerator, builder: KeyGenParameterSpec.Builder): SecretKey {
        generator.init(builder.setIsStrongBoxBacked(false).build())
        return generator.generateKey()
    }

    private companion object {
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val ALIAS = "foldio_local_dek_key"
        const val AES_GCM_NO_PADDING = "AES/GCM/NoPadding"
        const val KEY_SIZE_BITS = 256
        const val GCM_TAG_BITS = 128
        const val IV_BYTES = 12
        const val TAG_BYTES = 16
    }
}
