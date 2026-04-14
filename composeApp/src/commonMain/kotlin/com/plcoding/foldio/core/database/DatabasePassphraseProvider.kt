package com.plcoding.foldio.core.database

/**
 * Provides the SQLCipher passphrase for the Foldio Room database.
 *
 * First access generates a random 32-byte passphrase and persists the
 * ciphertext via `CryptoProvider` (backed by Android Keystore or iOS Keychain).
 * Subsequent accesses return the same decrypted bytes.
 *
 * The raw passphrase bytes never touch disk in plaintext — only the
 * `CryptoProvider`-wrapped ciphertext is persisted.
 *
 * Used by:
 *  - `DatabaseFactory.android.kt` → `SupportOpenHelperFactory(passphrase)` (Step 2.6d)
 *  - `DatabaseFactory.ios.kt` → `SqlCipherNativeDriver(passphrase)` (Step 2.6e primary path)
 *    or unused in the Data Protection fallback path.
 */
expect class DatabasePassphraseProvider {
    fun getPassphrase(): ByteArray
}
