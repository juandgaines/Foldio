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
 * (`foldio_master_key_biometric` / `foldio_master_key_device`). The legacy
 * alias `foldio_master_key` was misnamed — kept as a *fallback read alias*
 * only for the next-launch transparent rotation; new entries always write
 * under [TOKEN_DATA_KEY_ALIAS] going forward.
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
        // Prefer the canonical alias; transparently fall back to the legacy
        // alias if a prior install wrote entries under it. The fallback path
        // exists so a session installed under the old name still decrypts on
        // the first launch after this rename.
        val canonical = keyStore.getEntry(TOKEN_DATA_KEY_ALIAS, null)
            as? KeyStore.SecretKeyEntry
        if (canonical != null) return canonical.secretKey
        val legacy = keyStore.getEntry(LEGACY_KEY_ALIAS, null)
            as? KeyStore.SecretKeyEntry
        return legacy?.secretKey ?: createKey()
    }

    private companion object {
        const val KEYSTORE_TYPE = "AndroidKeyStore"
        const val TOKEN_DATA_KEY_ALIAS = "foldio_token_data_aes"
        // Legacy alias — never delete from this constant; used only as a
        // fallback read path for sessions persisted before the rename.
        const val LEGACY_KEY_ALIAS = "foldio_master_key"
        const val KEY_SIZE = 256
        const val IV_SIZE = 16
        const val TRANSFORMATION = "AES/CBC/PKCS7Padding"
    }
}
