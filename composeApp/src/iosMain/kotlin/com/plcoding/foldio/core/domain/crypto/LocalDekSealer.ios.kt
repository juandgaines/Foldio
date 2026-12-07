package com.plcoding.foldio.core.domain.crypto

import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import com.plcoding.foldio.core.logging.FoldioLogger
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import platform.CoreFoundation.CFDataAppendBytes
import platform.CoreFoundation.CFDataCreateMutable
import platform.CoreFoundation.CFDataGetBytePtr
import platform.CoreFoundation.CFDataGetLength
import platform.CoreFoundation.CFDataGetMutableBytePtr
import platform.CoreFoundation.CFDataRef
import platform.CoreFoundation.CFDictionaryCreateMutable
import platform.CoreFoundation.CFDictionarySetValue
import platform.CoreFoundation.CFErrorGetCode
import platform.CoreFoundation.CFErrorRefVar
import platform.CoreFoundation.CFMutableDictionaryRef
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.CFTypeRefVar
import platform.CoreFoundation.kCFAllocatorDefault
import platform.CoreFoundation.kCFBooleanFalse
import platform.CoreFoundation.kCFBooleanTrue
import platform.CoreFoundation.kCFTypeDictionaryKeyCallBacks
import platform.CoreFoundation.kCFTypeDictionaryValueCallBacks
import platform.Foundation.CFBridgingRelease
import platform.Foundation.CFBridgingRetain
import platform.Foundation.NSData
import platform.Foundation.NSNumber
import platform.Foundation.NSProcessInfo
import platform.Foundation.dataWithBytes
import platform.Security.SecAccessControlCreateWithFlags
import platform.Security.SecItemCopyMatching
import platform.Security.SecItemDelete
import platform.Security.SecKeyCopyPublicKey
import platform.Security.SecKeyCreateDecryptedData
import platform.Security.SecKeyCreateEncryptedData
import platform.Security.SecKeyCreateRandomKey
import platform.Security.SecKeyRef
import platform.Security.errSecItemNotFound
import platform.Security.errSecSuccess
import platform.Security.kSecAccessControlPrivateKeyUsage
import platform.Security.kSecAttrAccessControl
import platform.Security.kSecAttrAccessible
import platform.Security.kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
import platform.Security.kSecAttrApplicationTag
import platform.Security.kSecAttrIsPermanent
import platform.Security.kSecAttrKeyClass
import platform.Security.kSecAttrKeyClassPrivate
import platform.Security.kSecAttrKeySizeInBits
import platform.Security.kSecAttrKeyType
import platform.Security.kSecAttrKeyTypeECSECPrimeRandom
import platform.Security.kSecAttrSynchronizable
import platform.Security.kSecAttrTokenID
import platform.Security.kSecAttrTokenIDSecureEnclave
import platform.Security.kSecClass
import platform.Security.kSecClassKey
import platform.Security.kSecKeyAlgorithmECIESEncryptionCofactorVariableIVX963SHA256AESGCM
import platform.Security.kSecMatchLimit
import platform.Security.kSecMatchLimitOne
import platform.Security.kSecPrivateKeyAttrs
import platform.Security.kSecReturnRef
import platform.posix.memcpy
import platform.posix.memset
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/**
 * Where the P-256 sealing key lives. A seam so the ECIES logic is testable on a simulator
 * test binary, which has no keychain entitlement to persist keys.
 *
 * Returned [SecKeyRef]s are +1 retained; the caller must `CFRelease` them.
 */
@OptIn(ExperimentalForeignApi::class)
interface LocalDekKeyBackend {
    /**
     * The private key, or null only when none exists.
     *
     * @throws LocalDekSealException on any other lookup failure, so callers never mistake an
     *   error for "absent" and mint a second key under the same tag.
     */
    fun loadPrivateKey(): SecKeyRef?

    /** Creates a new private key; null when creation fails. Only called when [loadPrivateKey] is null. */
    fun createPrivateKey(): SecKeyRef?

    fun deletePrivateKey()
}

/**
 * iOS actual of [LocalDekSealer] (ADR-038 §3): ECIES (cofactor, variable IV, X9.63 SHA-256,
 * AES-GCM) to a P-256 key that is Secure-Enclave-backed when the hardware allows.
 */
@OptIn(ExperimentalForeignApi::class, ExperimentalEncodingApi::class)
class IosLocalDekSealer(
    private val backend: LocalDekKeyBackend,
    private val dispatchers: DispatcherProvider,
    private val logger: FoldioLogger,
) : LocalDekSealer {

    // Two concurrent first seals must not each create a key under the same tag.
    private val keyMutex = Mutex()

    override suspend fun seal(dek: ByteArray): String = withContext(dispatchers.default) {
        keyMutex.withLock {
            val privateKey = backend.loadPrivateKey() ?: backend.createPrivateKey()
                ?: throw LocalDekSealException("local DEK sealing key unavailable")
            try {
                val publicKey = SecKeyCopyPublicKey(privateKey)
                    ?: throw LocalDekSealException("local DEK sealing key has no public key")
                try {
                    Base64.encode(encrypt(publicKey, dek))
                } finally {
                    CFRelease(publicKey)
                }
            } finally {
                CFRelease(privateKey)
            }
        }
    }

    override suspend fun open(localDek: String): ByteArray? = withContext(dispatchers.default) {
        val sealed = try {
            Base64.decode(localDek)
        } catch (e: IllegalArgumentException) {
            return@withContext null
        }
        keyMutex.withLock {
            val privateKey = try {
                backend.loadPrivateKey()
            } catch (e: LocalDekSealException) {
                logger.warn(LOG_TAG, "sealing key lookup failed; cannot open localDek", e)
                null
            } ?: return@withLock null
            try {
                decrypt(privateKey, sealed)
            } finally {
                CFRelease(privateKey)
            }
        }
    }

    override suspend fun clear() = withContext(dispatchers.default) {
        keyMutex.withLock { backend.deletePrivateKey() }
    }

    private fun encrypt(publicKey: SecKeyRef, dek: ByteArray): ByteArray = memScoped {
        // Mutable so the plaintext copy can be zeroed after use.
        val plain = CFDataCreateMutable(kCFAllocatorDefault, 0)
            ?: throw LocalDekSealException("CFDataCreateMutable failed")
        try {
            dek.usePinned { CFDataAppendBytes(plain, it.addressOf(0).reinterpret(), dek.size.convert()) }
            val error = alloc<CFErrorRefVar>()
            val cipher = SecKeyCreateEncryptedData(
                publicKey,
                kSecKeyAlgorithmECIESEncryptionCofactorVariableIVX963SHA256AESGCM,
                plain,
                error.ptr,
            ) ?: throw LocalDekSealException("ECIES seal failed (CFError=${consumeErrorCode(error)})")
            try {
                cipher.toByteArray()
            } finally {
                CFRelease(cipher)
            }
        } finally {
            memset(CFDataGetMutableBytePtr(plain), 0, dek.size.convert())
            CFRelease(plain)
        }
    }

    private fun decrypt(privateKey: SecKeyRef, sealed: ByteArray): ByteArray? = memScoped {
        if (sealed.isEmpty()) return@memScoped null
        val input = CFDataCreateMutable(kCFAllocatorDefault, 0) ?: return@memScoped null
        try {
            sealed.usePinned { CFDataAppendBytes(input, it.addressOf(0).reinterpret(), sealed.size.convert()) }
            val error = alloc<CFErrorRefVar>()
            val plain = SecKeyCreateDecryptedData(
                privateKey,
                kSecKeyAlgorithmECIESEncryptionCofactorVariableIVX963SHA256AESGCM,
                input,
                error.ptr,
            )
            if (plain == null) {
                logger.warn(LOG_TAG, "ECIES open failed (CFError=${consumeErrorCode(error)})")
                return@memScoped null
            }
            try {
                plain.toByteArray()
            } finally {
                CFRelease(plain)
            }
        } finally {
            CFRelease(input)
        }
    }

    private companion object {
        const val LOG_TAG = "LocalDekSealer"
    }
}

/**
 * Production [LocalDekKeyBackend]: a permanent Keychain key, `AfterFirstUnlockThisDeviceOnly` so
 * background tasks can use it while the device is locked. Prefers the Secure Enclave and falls back
 * to a software key where there is none (simulator).
 */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
class KeychainLocalDekKeyBackend(
    private val logger: FoldioLogger,
) : LocalDekKeyBackend {

    override fun loadPrivateKey(): SecKeyRef? = memScoped {
        val tag = CFBridgingRetain(APPLICATION_TAG.toNSData())
        val query = newDictionary()
        try {
            CFDictionarySetValue(query, kSecClass, kSecClassKey)
            CFDictionarySetValue(query, kSecAttrApplicationTag, tag)
            CFDictionarySetValue(query, kSecAttrKeyType, kSecAttrKeyTypeECSECPrimeRandom)
            CFDictionarySetValue(query, kSecAttrKeyClass, kSecAttrKeyClassPrivate)
            CFDictionarySetValue(query, kSecMatchLimit, kSecMatchLimitOne)
            CFDictionarySetValue(query, kSecReturnRef, kCFBooleanTrue)
            val result = alloc<CFTypeRefVar>()
            when (val status = SecItemCopyMatching(query, result.ptr)) {
                errSecSuccess -> result.value?.reinterpret()
                errSecItemNotFound -> null
                else -> throw LocalDekSealException("sealing key lookup failed (OSStatus=$status)")
            }
        } finally {
            CFBridgingRelease(tag)
            CFRelease(query)
        }
    }

    override fun createPrivateKey(): SecKeyRef? {
        createKey(secureEnclave = true)?.let {
            logger.info(LOG_TAG, "Created Secure Enclave sealing key")
            return it
        }
        return createKey(secureEnclave = false)?.also {
            if (isSimulator()) {
                logger.warn(LOG_TAG, "Secure Enclave unavailable; created software sealing key")
            } else {
                // Expected only on the simulator; on a device this downgrade lasts until logout.
                logger.error(
                    LOG_TAG,
                    "Secure Enclave key creation failed on a device; localDeks are sealed by a " +
                        "software Keychain key until logout",
                )
            }
        }
    }

    private fun isSimulator(): Boolean =
        NSProcessInfo.processInfo.environment["SIMULATOR_DEVICE_NAME"] != null

    override fun deletePrivateKey() {
        memScoped {
            val tag = CFBridgingRetain(APPLICATION_TAG.toNSData())
            val query = newDictionary()
            try {
                CFDictionarySetValue(query, kSecClass, kSecClassKey)
                CFDictionarySetValue(query, kSecAttrApplicationTag, tag)
                val status = SecItemDelete(query)
                if (status != errSecSuccess && status != errSecItemNotFound) {
                    logger.warn(LOG_TAG, "SecItemDelete returned OSStatus=$status for sealing key")
                }
            } finally {
                CFBridgingRelease(tag)
                CFRelease(query)
            }
        }
    }

    private fun createKey(secureEnclave: Boolean): SecKeyRef? = memScoped {
        val tag = CFBridgingRetain(APPLICATION_TAG.toNSData())
        val keySize = CFBridgingRetain(NSNumber(int = KEY_SIZE_BITS))
        val privateAttrs = newDictionary()
        val params = newDictionary()
        // .privateKeyUsage only: no user presence, so background tasks can open localDeks.
        val accessControl = if (secureEnclave) {
            SecAccessControlCreateWithFlags(
                kCFAllocatorDefault,
                kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly,
                kSecAccessControlPrivateKeyUsage,
                null,
            ) ?: return@memScoped null
        } else {
            null
        }
        try {
            CFDictionarySetValue(privateAttrs, kSecAttrIsPermanent, kCFBooleanTrue)
            CFDictionarySetValue(privateAttrs, kSecAttrApplicationTag, tag)
            if (accessControl != null) {
                CFDictionarySetValue(privateAttrs, kSecAttrAccessControl, accessControl)
            } else {
                CFDictionarySetValue(privateAttrs, kSecAttrAccessible, kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly)
            }
            CFDictionarySetValue(params, kSecAttrKeyType, kSecAttrKeyTypeECSECPrimeRandom)
            CFDictionarySetValue(params, kSecAttrKeySizeInBits, keySize)
            CFDictionarySetValue(params, kSecAttrSynchronizable, kCFBooleanFalse)
            if (secureEnclave) CFDictionarySetValue(params, kSecAttrTokenID, kSecAttrTokenIDSecureEnclave)
            CFDictionarySetValue(params, kSecPrivateKeyAttrs, privateAttrs)
            val error = alloc<CFErrorRefVar>()
            SecKeyCreateRandomKey(params, error.ptr).also {
                if (it == null) {
                    logger.warn(
                        LOG_TAG,
                        "SecKeyCreateRandomKey failed (secureEnclave=$secureEnclave, CFError=${consumeErrorCode(error)})",
                    )
                }
            }
        } finally {
            CFBridgingRelease(tag)
            CFBridgingRelease(keySize)
            CFRelease(privateAttrs)
            CFRelease(params)
            if (accessControl != null) CFRelease(accessControl)
        }
    }

    private companion object {
        const val LOG_TAG = "LocalDekKeyBackend"
        const val APPLICATION_TAG = "com.plcoding.foldio.local_dek_key"
        const val KEY_SIZE_BITS = 256
    }
}

@OptIn(ExperimentalForeignApi::class)
private fun newDictionary(): CFMutableDictionaryRef? = CFDictionaryCreateMutable(
    kCFAllocatorDefault, 0,
    kCFTypeDictionaryKeyCallBacks.ptr,
    kCFTypeDictionaryValueCallBacks.ptr,
)

@OptIn(ExperimentalForeignApi::class)
private fun CFDataRef.toByteArray(): ByteArray {
    val length = CFDataGetLength(this).toInt()
    val bytes = ByteArray(length)
    if (length > 0) {
        bytes.usePinned { memcpy(it.addressOf(0), CFDataGetBytePtr(this), length.convert()) }
    }
    return bytes
}

@OptIn(ExperimentalForeignApi::class)
private fun consumeErrorCode(error: CFErrorRefVar): Long? {
    val ref = error.value ?: return null
    return try {
        CFErrorGetCode(ref)
    } finally {
        CFRelease(ref)
    }
}

@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
private fun String.toNSData(): NSData {
    val bytes = encodeToByteArray()
    return bytes.usePinned { NSData.dataWithBytes(it.addressOf(0), bytes.size.convert()) }
}
