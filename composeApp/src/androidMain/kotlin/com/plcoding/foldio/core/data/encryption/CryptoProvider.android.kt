package com.plcoding.foldio.core.data.encryption

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.IvParameterSpec

/**
 * Hardware-backed AES-256-CBC encryption for **token-auth data only**
 * (access token, refresh token, user id, email — see [SecureTokenStorage]).
 *
 * Naming note (FIX-LOOP-7 plan item 2a): the Keystore alias is
 * [TOKEN_DATA_KEY_ALIAS] = `"foldio_token_data_aes"`, NOT the master key.
 * The actual master key is wrapped under separate Keystore aliases inside
 * [com.plcoding.foldio.core.domain.crypto.AndroidMasterKeyStore]
 * (`foldio_master_key_biometric` / `foldio_master_key_device`). The
 * previous alias `foldio_master_key` was misnamed and never shipped to
 * production, so there is no fallback read path — a fresh install / app
 * reopen after this change derives a new key under the canonical alias.
 */
actual class CryptoProvider {

    private val keyStore = KeyStore.getInstance(KEYSTORE_TYPE).apply { load(null) }

    init {
        if (!keyStore.containsAlias(TOKEN_DATA_KEY_ALIAS)) {
            createKey()
        }
    }

    actual fun encrypt(data: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getKey())
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(data)
        return iv + ciphertext
    }

    actual fun decrypt(data: ByteArray): ByteArray {
        val iv = data.copyOfRange(0, IV_SIZE)
        val ciphertext = data.copyOfRange(IV_SIZE, data.size)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, getKey(), IvParameterSpec(iv))
        return cipher.doFinal(ciphertext)
    }

    actual fun generateKey(): ByteArray {
        val key = createKey()
        return key.encoded ?: ByteArray(0)
    }

    private fun createKey(): SecretKey {
        val spec = KeyGenParameterSpec.Builder(
            TOKEN_DATA_KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setKeySize(KEY_SIZE)
            .setBlockModes(KeyProperties.BLOCK_MODE_CBC)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_PKCS7)
            .setRandomizedEncryptionRequired(true)
            .setUserAuthenticationRequired(false)
            .build()

        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_TYPE)
            .apply { init(spec) }
            .generateKey()
    }

    private fun getKey(): SecretKey {
        val entry = keyStore.getEntry(TOKEN_DATA_KEY_ALIAS, null)
            as? KeyStore.SecretKeyEntry
        return entry?.secretKey ?: createKey()
    }

    private companion object {
        const val KEYSTORE_TYPE = "AndroidKeyStore"
        const val TOKEN_DATA_KEY_ALIAS = "foldio_token_data_aes"
        const val KEY_SIZE = 256
        const val IV_SIZE = 16
        const val TRANSFORMATION = "AES/CBC/PKCS7Padding"
    }
}
