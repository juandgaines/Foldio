@file:OptIn(ExperimentalForeignApi::class)

package com.plcoding.foldio.core.database

import com.plcoding.foldio.core.data.encryption.CryptoProvider
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import platform.Foundation.NSData
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSURL
import platform.Foundation.NSURLIsExcludedFromBackupKey
import platform.Foundation.NSUserDomainMask
import platform.Foundation.create
import platform.Foundation.dataWithContentsOfFile
import platform.Foundation.fileURLWithPath
import platform.Foundation.writeToFile
import platform.Security.SecRandomCopyBytes
import platform.Security.kSecRandomDefault

/**
 * iOS implementation: 32-byte random passphrase, wrapped with the iOS
 * Keychain-backed `CryptoProvider`, ciphertext persisted to the app's
 * document directory (private to the app container).
 *
 * Used only in the Desquared SQLCipher primary path (Step 2.6e). In the
 * Data Protection fallback path, this class is registered in Koin but
 * never invoked — SQLCipher is not active on iOS in that path.
 */
actual class DatabasePassphraseProvider(
    private val cryptoProvider: CryptoProvider,
) {

    @OptIn(BetaInteropApi::class)
    actual fun getPassphrase(): ByteArray {
        val path = documentDirectory() + "/" + PASSPHRASE_FILENAME
        val existing = NSData.dataWithContentsOfFile(path)
        if (existing != null) {
            val bytes = ByteArray(existing.length.toInt())
            bytes.usePinned { pinned ->
                platform.posix.memcpy(pinned.addressOf(0), existing.bytes, existing.length)
            }
            return cryptoProvider.decrypt(bytes)
        }

        val passphrase = generateRandomBytes(PASSPHRASE_BYTES)
        val ciphertext = cryptoProvider.encrypt(passphrase)

        val ciphertextData = ciphertext.usePinned { pinned ->
            NSData.create(bytes = pinned.addressOf(0), length = ciphertext.size.toULong())
        }
        // writeToFile returns false on disk-full / permission failure. Ignoring
        // it means a subsequent launch can't recover the passphrase, and the
        // encrypted DB becomes unopenable — fail fast instead (PR #14 review).
        val wrote = ciphertextData.writeToFile(path, atomically = true)
        check(wrote) { "Failed to persist database passphrase ciphertext to $path" }

        // Exclude the wrapped-passphrase file from iCloud / iTunes backups.
        // Keychain entries (where the unwrap key lives) don't sync by default
        // (kSecAttrSynchronizable = false), so restoring to new hardware
        // would hand the ciphertext over without the key → silent decrypt
        // failure at launch. Excluding the ciphertext keeps the DB + key
        // lifecycle local to the device (PR #14 review).
        excludeFromBackup(path)

        return passphrase
    }

    private fun excludeFromBackup(path: String) {
        val url = NSURL.fileURLWithPath(path)
        // The setResourceValue variant takes NSError**; passing null for the
        // error pointer is allowed by the API and we don't surface failures
        // here (the file is already written — this is best-effort metadata).
        url.setResourceValue(true, forKey = NSURLIsExcludedFromBackupKey, error = null)
    }

    private fun documentDirectory(): String {
        val url: NSURL? = NSFileManager.defaultManager.URLForDirectory(
            directory = NSDocumentDirectory,
            inDomain = NSUserDomainMask,
            appropriateForURL = null,
            create = false,
            error = null,
        )
        return requireNotNull(url?.path)
    }

    private fun generateRandomBytes(size: Int): ByteArray {
        val bytes = ByteArray(size)
        bytes.usePinned { pinned ->
            val status = SecRandomCopyBytes(kSecRandomDefault, size.toULong(), pinned.addressOf(0))
            require(status == 0) { "SecRandomCopyBytes failed with status $status" }
        }
        return bytes
    }

    private companion object {
        const val PASSPHRASE_FILENAME = "foldio.db.key"
        const val PASSPHRASE_BYTES = 32
    }
}
