# Encryption Implementation Template

Full platform-specific implementations for AES-256-CBC encryption with DispatcherProvider main-safety integration.

## Part A: Error Models & CryptoProvider Interface (commonMain)

### A1. CryptoError

```kotlin
// core/domain/security/CryptoError.kt
package com.plcoding.core.domain.security

sealed interface CryptoError : Error {
    object KeyGenerationFailed : CryptoError
    object EncryptionFailed : CryptoError
    object DecryptionFailed : CryptoError
    object InvalidCiphertext : CryptoError
}
```

### A2. EncryptedData Model

```kotlin
// core/data/security/EncryptedData.kt
package com.plcoding.core.data.security

import kotlinx.serialization.Serializable

/**
 * Container for encrypted data with IV.
 * IV is prepended to ciphertext during storage for convenience.
 * Format: [16-byte IV][Ciphertext]
 */
@Serializable
data class EncryptedData(
    val ciphertext: ByteArray,  // Encrypted data
    val iv: ByteArray,           // 16-byte IV (prepended during storage)
    val version: Int = 1         // For future key rotation
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is EncryptedData) return false
        return ciphertext.contentEquals(other.ciphertext) &&
                iv.contentEquals(other.iv) &&
                version == other.version
    }

    override fun hashCode(): Int {
        var result = ciphertext.contentHashCode()
        result = 31 * result + iv.contentHashCode()
        result = 31 * result + version
        return result
    }

    companion object {
        /**
         * Serialize EncryptedData as: [IV (16 bytes)][Ciphertext]
         */
        fun EncryptedData.toBytes(): ByteArray = iv + ciphertext

        /**
         * Deserialize from: [IV (16 bytes)][Ciphertext]
         */
        fun fromBytes(data: ByteArray): EncryptedData {
            require(data.size >= 16) { "Encrypted data must be at least 16 bytes (IV)" }
            val iv = data.copyOfRange(0, 16)
            val ciphertext = data.copyOfRange(16, data.size)
            return EncryptedData(ciphertext = ciphertext, iv = iv)
        }
    }
}
```

### A3. CryptoProvider Interface (expect)

```kotlin
// core/data/security/CryptoProvider.kt
package com.plcoding.core.data.security

import com.plcoding.core.domain.security.CryptoError

/**
 * Platform-agnostic encryption interface using AES-256-CBC.
 * All operations are suspend functions and must be called with withContext(dispatchers.default)
 * for main-thread safety. See kmp-dispatcher-provider skill.
 */
expect class CryptoProvider {
    /**
     * Encrypt plaintext using AES-256-CBC with PKCS7 padding.
     * Generates a random 16-byte IV and returns both.
     *
     * Usage:
     * ```
     * withContext(dispatchers.default) {
     *     cryptoProvider.encrypt(plaintext)
     * }
     * ```
     */
    suspend fun encrypt(plaintext: ByteArray): Result<EncryptedData, CryptoError>

    /**
     * Decrypt ciphertext using AES-256-CBC with PKCS7 padding.
     * IV must be provided separately (extracted from storage).
     *
     * Usage:
     * ```
     * withContext(dispatchers.default) {
     *     cryptoProvider.decrypt(encryptedData)
     * }
     * ```
     */
    suspend fun decrypt(encrypted: EncryptedData): Result<ByteArray, CryptoError>

    /**
     * Check if master key exists. Returns true if initialized.
     */
    fun isKeyInitialized(): Boolean
}
```

## Part B: Android Implementation (androidMain)

```kotlin
// core/data/androidMain/kotlin/security/CryptoProvider.android.kt
package com.plcoding.core.data.security

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.plcoding.core.domain.security.CryptoError
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.IvParameterSpec
import java.security.KeyStore
import java.security.SecureRandom

/**
 * Android implementation using AndroidKeystore with AES-256-CBC-PKCS7.
 * Matches the pattern from user's Crypto object, adapted for suspend/Result.
 */
actual class CryptoProvider {
    private val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    private val alias = "secret"  // Must match AndroidKeystore entry alias
    private val algorithm = KeyProperties.KEY_ALGORITHM_AES
    private val blockMode = KeyProperties.BLOCK_MODE_CBC
    private val padding = KeyProperties.ENCRYPTION_PADDING_PKCS7
    private val transformation = "$algorithm/$blockMode/$padding"  // "AES/CBC/PKCS7"

    init {
        if (!isKeyInitialized()) {
            createKey()
        }
    }

    private fun createKey(): SecretKey {
        val spec = KeyGenParameterSpec.Builder(
            alias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setKeySize(256)
            .setBlockModes(blockMode)
            .setEncryptionPaddings(padding)
            .setRandomizedEncryptionRequired(true)
            .setUserAuthenticationRequired(false)
            .build()

        return KeyGenerator.getInstance(algorithm, "AndroidKeyStore")
            .apply { init(spec) }
            .generateKey()
    }

    private fun getKey(): SecretKey {
        val existingKey = keyStore.getEntry(alias, null) as? KeyStore.SecretKeyEntry
        return existingKey?.secretKey ?: createKey()
    }

    actual override suspend fun encrypt(plaintext: ByteArray): Result<EncryptedData, CryptoError> {
        return withContext(Dispatchers.Default) {
            try {
                val cipher = Cipher.getInstance(transformation)
                cipher.init(Cipher.ENCRYPT_MODE, getKey())

                val iv = cipher.iv  // Extract generated IV
                val encrypted = cipher.doFinal(plaintext)

                Result.Success(EncryptedData(
                    ciphertext = encrypted,
                    iv = iv
                ))
            } catch (e: Exception) {
                Result.Failure(CryptoError.EncryptionFailed)
            }
        }
    }

    actual override suspend fun decrypt(encrypted: EncryptedData): Result<ByteArray, CryptoError> {
        return withContext(Dispatchers.Default) {
            try {
                val cipher = Cipher.getInstance(transformation)
                cipher.init(
                    Cipher.DECRYPT_MODE,
                    getKey(),
                    IvParameterSpec(encrypted.iv)
                )

                val plaintext = cipher.doFinal(encrypted.ciphertext)
                Result.Success(plaintext)
            } catch (e: Exception) {
                Result.Failure(CryptoError.DecryptionFailed)
            }
        }
    }

    actual override fun isKeyInitialized(): Boolean {
        return keyStore.containsAlias(alias)
    }
}
```

## Part C: iOS Implementation (iosMain)

```kotlin
// core/data/iosMain/kotlin/security/CryptoProvider.ios.kt
package com.plcoding.core.data.security

import com.plcoding.core.domain.security.CryptoError
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.UByteVar
import kotlinx.cinterop.memcpy
import kotlinx.cinterop.refTo
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import platform.CoreCrypto.CCCrypt
import platform.CoreCrypto.kCCAlgorithmAES
import platform.CoreCrypto.kCCDecrypt
import platform.CoreCrypto.kCCEncrypt
import platform.CoreCrypto.kCCModeCBC
import platform.CoreCrypto.kCCOptionPKCS7Padding
import platform.Foundation.NSData
import platform.Foundation.NSMutableData
import platform.Security.SecItemAdd
import platform.Security.SecItemCopyMatching
import platform.Security.SecRandomCopyBytes
import platform.Security.kSecAttrAccount
import platform.Security.kSecClass
import platform.Security.kSecClassGenericPassword
import platform.Security.kSecRandomDefault
import platform.Security.kSecReturnData
import platform.Security.kSecValueData
import platform.Security.errSecSuccess

/**
 * iOS implementation using Keychain for key storage with CommonCrypto for AES-256-CBC.
 * Mimics Android pattern with Keychain as the secure storage backend.
 */
actual class CryptoProvider {
    private val alias = "secret"  // Match Android alias
    private val keySize = 32      // AES-256 = 32 bytes
    private val ivSize = 16       // CBC IV = 16 bytes

    init {
        if (!isKeyInitialized()) {
            generateKey()
        }
    }

    private fun generateKey() {
        val keyData = NSMutableData(capacity = keySize.toULong())!!
        SecRandomCopyBytes(
            kSecRandomDefault,
            keySize.toULong(),
            keyData.mutableBytes as? CPointer<UByteVar>
        )
        saveToKeychain(keyData as NSData)
    }

    private fun getKey(): NSData? {
        val query = mapOf(
            kSecClass to kSecClassGenericPassword,
            kSecAttrAccount to alias,
            kSecReturnData to true
        )
        var result: Any? = null
        val status = SecItemCopyMatching(
            query as Map<Any?, Any?>,
            ::result
        )
        return if (status == errSecSuccess) result as? NSData else null
    }

    private fun saveToKeychain(data: NSData) {
        val query = mapOf(
            kSecClass to kSecClassGenericPassword,
            kSecAttrAccount to alias,
            kSecValueData to data
        )
        SecItemAdd(
            query as Map<Any?, Any?>,
            null
        )
    }

    actual override suspend fun encrypt(plaintext: ByteArray): Result<EncryptedData, CryptoError> {
        return withContext(Dispatchers.Default) {
            try {
                val key = getKey() ?: return@withContext Result.Failure(CryptoError.KeyGenerationFailed)

                // Generate random IV
                val ivData = NSMutableData(capacity = ivSize.toULong())!!
                SecRandomCopyBytes(
                    kSecRandomDefault,
                    ivSize.toULong(),
                    ivData.mutableBytes as? CPointer<UByteVar>
                )
                val iv = ByteArray(ivSize)
                memcpy(iv.refTo(0), ivData.bytes, ivSize.toULong())

                // Allocate output buffer (plaintext size + padding)
                val ciphertext = ByteArray(plaintext.size + 16)
                var outLen: ULong = 0uL

                plaintext.usePinned { plainPin ->
                    ciphertext.usePinned { cipherPin ->
                        key.bytes.usePinned { keyPin ->
                            iv.usePinned { ivPin ->
                                CCCrypt(
                                    kCCEncrypt,
                                    kCCAlgorithmAES,
                                    kCCOptionPKCS7Padding,
                                    keyPin.addressOf(0),
                                    keySize.toULong(),
                                    ivPin.addressOf(0),
                                    plainPin.addressOf(0),
                                    plaintext.size.toULong(),
                                    cipherPin.addressOf(0),
                                    ciphertext.size.toULong(),
                                    ::outLen
                                )
                            }
                        }
                    }
                }

                Result.Success(EncryptedData(
                    ciphertext = ciphertext.copyOfRange(0, outLen.toInt()),
                    iv = iv
                ))
            } catch (e: Exception) {
                Result.Failure(CryptoError.EncryptionFailed)
            }
        }
    }

    actual override suspend fun decrypt(encrypted: EncryptedData): Result<ByteArray, CryptoError> {
        return withContext(Dispatchers.Default) {
            try {
                val key = getKey() ?: return@withContext Result.Failure(CryptoError.KeyGenerationFailed)

                // Allocate output buffer
                val plaintext = ByteArray(encrypted.ciphertext.size + 16)
                var outLen: ULong = 0uL

                encrypted.ciphertext.usePinned { cipherPin ->
                    plaintext.usePinned { plainPin ->
                        key.bytes.usePinned { keyPin ->
                            encrypted.iv.usePinned { ivPin ->
                                CCCrypt(
                                    kCCDecrypt,
                                    kCCAlgorithmAES,
                                    kCCOptionPKCS7Padding,
                                    keyPin.addressOf(0),
                                    keySize.toULong(),
                                    ivPin.addressOf(0),
                                    cipherPin.addressOf(0),
                                    encrypted.ciphertext.size.toULong(),
                                    plainPin.addressOf(0),
                                    plaintext.size.toULong(),
                                    ::outLen
                                )
                            }
                        }
                    }
                }

                Result.Success(plaintext.copyOfRange(0, outLen.toInt()))
            } catch (e: Exception) {
                Result.Failure(CryptoError.DecryptionFailed)
            }
        }
    }

    actual override fun isKeyInitialized(): Boolean {
        return getKey() != null
    }
}
```

## Part D: Desktop Implementation (desktopMain)

```kotlin
// core/data/desktopMain/kotlin/security/CryptoProvider.desktop.kt
package com.plcoding.core.data.security

import com.plcoding.core.domain.security.CryptoError
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.IvParameterSpec
import java.security.KeyStore
import java.security.SecureRandom

/**
 * Desktop (JVM) implementation using standard Java KeyStore with AES-256-CBC.
 */
actual class CryptoProvider {
    private val keyStore = KeyStore.getInstance(KeyStore.getDefaultType()).apply { load(null, null) }
    private val alias = "secret"
    private val transformation = "AES/CBC/PKCS7"

    init {
        if (!isKeyInitialized()) {
            createKey()
        }
    }

    private fun createKey(): SecretKey {
        return KeyGenerator.getInstance("AES")
            .apply { init(256) }
            .generateKey()
            .also {
                val entry = KeyStore.SecretKeyEntry(it)
                keyStore.setEntry(alias, entry, null)
            }
    }

    private fun getKey(): SecretKey {
        val entry = keyStore.getEntry(alias, null) as? KeyStore.SecretKeyEntry
        return entry?.secretKey ?: createKey()
    }

    actual override suspend fun encrypt(plaintext: ByteArray): Result<EncryptedData, CryptoError> {
        return withContext(Dispatchers.Default) {
            try {
                val cipher = Cipher.getInstance(transformation)
                cipher.init(Cipher.ENCRYPT_MODE, getKey())

                val iv = cipher.iv
                val encrypted = cipher.doFinal(plaintext)

                Result.Success(EncryptedData(
                    ciphertext = encrypted,
                    iv = iv
                ))
            } catch (e: Exception) {
                Result.Failure(CryptoError.EncryptionFailed)
            }
        }
    }

    actual override suspend fun decrypt(encrypted: EncryptedData): Result<ByteArray, CryptoError> {
        return withContext(Dispatchers.Default) {
            try {
                val cipher = Cipher.getInstance(transformation)
                cipher.init(
                    Cipher.DECRYPT_MODE,
                    getKey(),
                    IvParameterSpec(encrypted.iv)
                )

                val plaintext = cipher.doFinal(encrypted.ciphertext)
                Result.Success(plaintext)
            } catch (e: Exception) {
                Result.Failure(CryptoError.DecryptionFailed)
            }
        }
    }

    actual override fun isKeyInitialized(): Boolean {
        return keyStore.containsAlias(alias)
    }
}
```

## Part E: Koin Registration

```kotlin
// core/data/di/SecurityModule.kt
package com.plcoding.core.data.di

import com.plcoding.core.data.security.CryptoProvider
import org.koin.core.module.dsl.singleOf
import org.koin.dsl.module

val securityModule = module {
    singleOf(::CryptoProvider)
}
```

## Part F: Usage Example

```kotlin
// Example: Encrypting an auth token with main-safety

// In a service (e.g., TokenManager)
class TokenManager(
    private val cryptoProvider: CryptoProvider,
    private val dispatchers: DispatcherProvider  // From kmp-dispatcher-provider
) {
    suspend fun saveToken(token: String): Result<Unit, CryptoError> {
        val plaintext = token.toByteArray(Charsets.UTF_8)

        // All crypto ops must be wrapped with dispatcher
        return withContext(dispatchers.default) {
            cryptoProvider.encrypt(plaintext)
        }
            .map { encrypted ->
                // Save encrypted bytes to file or database
                val encryptedBytes = encrypted.iv + encrypted.ciphertext
                // writeToStorage(encryptedBytes)
            }
    }

    suspend fun loadToken(): Result<String?, CryptoError> {
        // Read encrypted bytes from storage
        val encryptedBytes: ByteArray = ByteArray(0)  // readFromStorage()

        if (encryptedBytes.isEmpty()) return Result.Success(null)

        val encrypted = EncryptedData.fromBytes(encryptedBytes)

        return withContext(dispatchers.default) {
            cryptoProvider.decrypt(encrypted)
        }
            .map { plaintext ->
                String(plaintext, Charsets.UTF_8)
            }
    }
}

// Usage in ViewModel
class AuthViewModel(
    private val tokenManager: TokenManager
) {
    fun onLoginSuccess(token: String) {
        viewModelScope.launch {
            tokenManager.saveToken(token)  // Wrapped with dispatchers internally
                .onSuccess { /* navigation */ }
                .onFailure { error -> /* show error */ }
        }
    }
}
```

## Part G: Storage Pattern — Tokens + Encrypted Files

```kotlin
// Token storage: Use DataStore + CryptoProvider
// File storage: Use EncryptedFileManager with IV prepending

class TokenDataStore(
    private val dataStore: DataStore<Preferences>,
    private val cryptoProvider: CryptoProvider,
    private val dispatchers: DispatcherProvider
) {
    suspend fun saveAuthToken(token: String): Result<Unit, CryptoError> {
        val encrypted = withContext(dispatchers.default) {
            cryptoProvider.encrypt(token.toByteArray())
        }?

        return encrypted.map { encData ->
            dataStore.edit { preferences ->
                preferences[AUTH_TOKEN_KEY] = Base64.getEncoder().encodeToString(
                    encData.iv + encData.ciphertext
                )
            }
        }
    }
}

private val AUTH_TOKEN_KEY = stringPreferencesKey("auth_token_encrypted")
```

## Key Takeaways

1. **No EncryptedSharedPreferences** — Use DataStore + CryptoProvider instead (deprecated)
2. **IV Management** — Prepend to ciphertext for storage: `[IV (16 bytes)][Ciphertext]`
3. **Main-Safety** — Always wrap crypto ops with `withContext(dispatchers.default)`
4. **AES-256-CBC-PKCS7** — Consistent across Android, iOS, Desktop
5. **Error Handling** — Return `Result<T, CryptoError>` instead of throwing
