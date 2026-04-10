package com.plcoding.foldio.core.data.encryption

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import platform.CoreCrypto.CCCrypt
import platform.CoreCrypto.kCCAlgorithmAES
import platform.CoreCrypto.kCCDecrypt
import platform.CoreCrypto.kCCEncrypt
import platform.CoreCrypto.kCCOptionPKCS7Padding
import platform.CoreCrypto.kCCSuccess
import platform.CoreFoundation.CFDictionaryCreateMutable
import platform.CoreFoundation.CFDictionarySetValue
import platform.CoreFoundation.CFTypeRefVar
import platform.CoreFoundation.kCFBooleanTrue
import platform.Foundation.CFBridgingRelease
import platform.Foundation.CFBridgingRetain
import platform.Foundation.NSData
import platform.Foundation.NSString
import platform.Foundation.create
import platform.Security.SecItemAdd
import platform.Security.SecItemCopyMatching
import platform.Security.SecItemDelete
import platform.Security.SecRandomCopyBytes
import platform.Security.errSecSuccess
import platform.Security.kSecAttrAccount
import platform.Security.kSecAttrService
import platform.Security.kSecClass
import platform.Security.kSecClassGenericPassword
import platform.Security.kSecMatchLimit
import platform.Security.kSecMatchLimitOne
import platform.Security.kSecRandomDefault
import platform.Security.kSecReturnData
import platform.Security.kSecValueData
import platform.posix.size_tVar

@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
actual class CryptoProvider {

    init {
        if (loadKeyFromKeychain() == null) {
            val key = generateRandomBytes(KEY_SIZE)
            saveKeyToKeychain(key)
        }
    }

    actual fun encrypt(data: ByteArray): ByteArray {
        val key = loadKeyFromKeychain()
            ?: throw IllegalStateException("Encryption key not found in Keychain")
        val iv = generateRandomBytes(IV_SIZE)
        val outputSize = data.size + BLOCK_SIZE
        val output = ByteArray(outputSize)

        val bytesEncrypted = memScoped {
            val dataOutMoved = alloc<size_tVar>()
            val status = data.usePinned { dataPinned ->
                key.usePinned { keyPinned ->
                    iv.usePinned { ivPinned ->
                        output.usePinned { outputPinned ->
                            CCCrypt(
                                kCCEncrypt,
                                kCCAlgorithmAES,
                                kCCOptionPKCS7Padding,
                                keyPinned.addressOf(0),
                                key.size.toULong(),
                                ivPinned.addressOf(0),
                                dataPinned.addressOf(0),
                                data.size.toULong(),
                                outputPinned.addressOf(0),
                                outputSize.toULong(),
                                dataOutMoved.ptr
                            )
                        }
                    }
                }
            }
            require(status == kCCSuccess) { "CCCrypt encrypt failed with status $status" }
            dataOutMoved.value.toInt()
        }

        return iv + output.copyOfRange(0, bytesEncrypted)
    }

    actual fun decrypt(data: ByteArray): ByteArray {
        require(data.size > IV_SIZE) { "Encrypted data must be longer than IV size" }
        val key = loadKeyFromKeychain()
            ?: throw IllegalStateException("Encryption key not found in Keychain")
        val iv = data.copyOfRange(0, IV_SIZE)
        val ciphertext = data.copyOfRange(IV_SIZE, data.size)
        val outputSize = ciphertext.size + BLOCK_SIZE
        val output = ByteArray(outputSize)

        val bytesDecrypted = memScoped {
            val dataOutMoved = alloc<size_tVar>()
            val status = ciphertext.usePinned { cipherPinned ->
                key.usePinned { keyPinned ->
                    iv.usePinned { ivPinned ->
                        output.usePinned { outputPinned ->
                            CCCrypt(
                                kCCDecrypt,
                                kCCAlgorithmAES,
                                kCCOptionPKCS7Padding,
                                keyPinned.addressOf(0),
                                key.size.toULong(),
                                ivPinned.addressOf(0),
                                cipherPinned.addressOf(0),
                                ciphertext.size.toULong(),
                                outputPinned.addressOf(0),
                                outputSize.toULong(),
                                dataOutMoved.ptr
                            )
                        }
                    }
                }
            }
            require(status == kCCSuccess) { "CCCrypt decrypt failed with status $status" }
            dataOutMoved.value.toInt()
        }

        return output.copyOfRange(0, bytesDecrypted)
    }

    actual fun generateKey(): ByteArray {
        val key = generateRandomBytes(KEY_SIZE)
        deleteKeyFromKeychain()
        saveKeyToKeychain(key)
        return key
    }

    private fun generateRandomBytes(size: Int): ByteArray {
        val bytes = ByteArray(size)
        bytes.usePinned { pinned ->
            val status = SecRandomCopyBytes(kSecRandomDefault, size.toULong(), pinned.addressOf(0))
            require(status == 0) { "SecRandomCopyBytes failed with status $status" }
        }
        return bytes
    }

    private fun cfStringRef(value: String) = CFBridgingRetain(NSString.create(string = value))

    private fun loadKeyFromKeychain(): ByteArray? = memScoped {
        val query = CFDictionaryCreateMutable(null, 5, null, null)
        CFDictionarySetValue(query, kSecClass, kSecClassGenericPassword)
        CFDictionarySetValue(query, kSecAttrService, cfStringRef(KEYCHAIN_SERVICE))
        CFDictionarySetValue(query, kSecAttrAccount, cfStringRef(KEYCHAIN_ACCOUNT))
        CFDictionarySetValue(query, kSecMatchLimit, kSecMatchLimitOne)
        CFDictionarySetValue(query, kSecReturnData, kCFBooleanTrue)

        val result = alloc<CFTypeRefVar>()
        val status = SecItemCopyMatching(query, result.ptr)
        if (status != errSecSuccess) return@memScoped null

        val nsData = CFBridgingRelease(result.value) as? NSData ?: return@memScoped null
        if (nsData.length.toInt() != KEY_SIZE) return@memScoped null

        val bytes = ByteArray(KEY_SIZE)
        bytes.usePinned { pinned ->
            platform.posix.memcpy(pinned.addressOf(0), nsData.bytes, KEY_SIZE.toULong())
        }
        bytes
    }

    private fun saveKeyToKeychain(key: ByteArray) {
        val keyData = key.usePinned { pinned ->
            NSData.create(bytes = pinned.addressOf(0), length = key.size.toULong())
        }

        val query = CFDictionaryCreateMutable(null, 4, null, null)
        CFDictionarySetValue(query, kSecClass, kSecClassGenericPassword)
        CFDictionarySetValue(query, kSecAttrService, cfStringRef(KEYCHAIN_SERVICE))
        CFDictionarySetValue(query, kSecAttrAccount, cfStringRef(KEYCHAIN_ACCOUNT))
        CFDictionarySetValue(query, kSecValueData, CFBridgingRetain(keyData))

        SecItemAdd(query, null)
    }

    private fun deleteKeyFromKeychain() {
        val query = CFDictionaryCreateMutable(null, 3, null, null)
        CFDictionarySetValue(query, kSecClass, kSecClassGenericPassword)
        CFDictionarySetValue(query, kSecAttrService, cfStringRef(KEYCHAIN_SERVICE))
        CFDictionarySetValue(query, kSecAttrAccount, cfStringRef(KEYCHAIN_ACCOUNT))

        SecItemDelete(query)
    }

    private companion object {
        const val KEYCHAIN_SERVICE = "com.plcoding.foldio"
        const val KEYCHAIN_ACCOUNT = "foldio_master_key"
        const val KEY_SIZE = 32
        const val IV_SIZE = 16
        const val BLOCK_SIZE = 16
    }
}
