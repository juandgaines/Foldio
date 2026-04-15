package com.plcoding.foldio.core.database

import android.content.Context
import com.plcoding.foldio.core.data.encryption.CryptoProvider
import java.io.File
import java.security.SecureRandom

/**
 * Android implementation: 32-byte random passphrase, wrapped with the Android
 * Keystore-backed `CryptoProvider`, ciphertext persisted to the app's files
 * directory (internal storage — not readable by other apps or users).
 */
actual class DatabasePassphraseProvider(
    private val context: Context,
    private val cryptoProvider: CryptoProvider,
) {

    actual fun getPassphrase(): ByteArray {
        val file = File(context.filesDir, PASSPHRASE_FILENAME)
        if (file.exists()) {
            return cryptoProvider.decrypt(file.readBytes())
        }
        val passphrase = generateRandomBytes(PASSPHRASE_BYTES)
        val ciphertext = cryptoProvider.encrypt(passphrase)
        file.writeBytes(ciphertext)
        return passphrase
    }

    private fun generateRandomBytes(size: Int): ByteArray {
        val bytes = ByteArray(size)
        SecureRandom().nextBytes(bytes)
        return bytes
    }

    private companion object {
        const val PASSPHRASE_FILENAME = "foldio.db.key"
        const val PASSPHRASE_BYTES = 32
    }
}
