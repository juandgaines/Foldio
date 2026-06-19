package com.plcoding.foldio.core.domain.crypto

import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import com.plcoding.foldio.core.logging.FoldioLogger
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import kotlinx.coroutines.withContext
import platform.CoreFoundation.CFDictionaryCreateMutable
import platform.CoreFoundation.CFDictionarySetValue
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
import platform.Foundation.NSString
import platform.Foundation.create
import platform.Foundation.dataWithBytes
import platform.Security.SecItemAdd
import platform.Security.SecItemCopyMatching
import platform.Security.SecItemDelete
import platform.Security.errSecItemNotFound
import platform.Security.errSecSuccess
import platform.Security.kSecAttrAccessible
import platform.Security.kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
import platform.Security.kSecAttrAccount
import platform.Security.kSecAttrService
import platform.Security.kSecAttrSynchronizable
import platform.Security.kSecClass
import platform.Security.kSecClassGenericPassword
import platform.Security.kSecMatchLimit
import platform.Security.kSecMatchLimitOne
import platform.Security.kSecReturnData
import platform.Security.kSecValueData

/**
 * Narrow seam over the Keychain "generic password" item operations the
 * Worker master-key slot needs (idempotent put / read / remove on one
 * account, all under [kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly], never
 * iCloud-synced — see ADR-011 §iOS).
 *
 * Extracting these three calls lets [IosMasterKeyStore]'s enroll/unwrap/clear
 * *logic* (account routing, byte-length validation, MasterKey wrapping) be
 * unit-tested against an in-memory double — the real `Security` framework can't
 * be written from a bare Kotlin/Native simulator test binary (no
 * keychain-access-group entitlement → `SecItemAdd` fails `errSecMissingEntitlement`).
 * The [RealKeychainAccess] path is still exercised by the manual on-device test
 * (AC-R5-2b-023/024).
 *
 * The foreground biometric slots (BIOMETRIC / DEVICE_CREDENTIAL) keep their own
 * inline `SecItem*` + `LAContext` calls in [IosMasterKeyStore] — they involve
 * `SecAccessControl` / interactive evaluation that this seam intentionally does
 * not model.
 */
interface KeychainAccess {
    /** Idempotent replace: delete any prior item for [account], then add [data]. */
    suspend fun put(account: String, data: ByteArray): Boolean

    /** Raw bytes for [account], or null when absent / on lookup failure. */
    suspend fun read(account: String): ByteArray?

    /** Delete [account]; a no-op when absent. */
    suspend fun remove(account: String)
}

/**
 * Production [KeychainAccess] backed by the real `Security` framework. Items use
 * `kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly` so a `BGTaskScheduler`
 * handler can read the slot with the screen locked after first unlock, and
 * `kSecAttrSynchronizable = false` so the bytes never reach iCloud Keychain.
 */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
internal class RealKeychainAccess(
    private val service: String,
    private val dispatchers: DispatcherProvider,
    private val logger: FoldioLogger,
) : KeychainAccess {

    override suspend fun put(account: String, data: ByteArray): Boolean =
        withContext(dispatchers.default) {
            // Idempotent replace: delete any prior item before adding so we never
            // hit errSecDuplicateItem on re-enrolment. Matches the
            // SecureTokenStorage pattern.
            deleteItem(account)
            memScoped {
                val nsData = data.usePinned { pinned ->
                    NSData.dataWithBytes(pinned.addressOf(0), data.size.toULong())
                }
                val query = CFDictionaryCreateMutable(
                    kCFAllocatorDefault, 6,
                    kCFTypeDictionaryKeyCallBacks.ptr,
                    kCFTypeDictionaryValueCallBacks.ptr,
                )
                val serviceRef = CFBridgingRetain(NSString.create(string = service))
                val accountRef = CFBridgingRetain(NSString.create(string = account))
                val dataRef = CFBridgingRetain(nsData)
                try {
                    CFDictionarySetValue(query, kSecClass, kSecClassGenericPassword)
                    CFDictionarySetValue(query, kSecAttrService, serviceRef)
                    CFDictionarySetValue(query, kSecAttrAccount, accountRef)
                    CFDictionarySetValue(query, kSecValueData, dataRef)
                    CFDictionarySetValue(
                        query,
                        kSecAttrAccessible,
                        kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly,
                    )
                    CFDictionarySetValue(query, kSecAttrSynchronizable, kCFBooleanFalse)
                    val status = SecItemAdd(query, null)
                    if (status != errSecSuccess) {
                        logger.error(LOG_TAG, "SecItemAdd failed for $account (OSStatus=$status)")
                    }
                    status == errSecSuccess
                } finally {
                    CFBridgingRelease(serviceRef)
                    CFBridgingRelease(accountRef)
                    CFBridgingRelease(dataRef)
                    CFRelease(query)
                }
            }
        }

    override suspend fun read(account: String): ByteArray? = withContext(dispatchers.default) {
        memScoped {
            val query = CFDictionaryCreateMutable(
                kCFAllocatorDefault, 5,
                kCFTypeDictionaryKeyCallBacks.ptr,
                kCFTypeDictionaryValueCallBacks.ptr,
            )
            val serviceRef = CFBridgingRetain(NSString.create(string = service))
            val accountRef = CFBridgingRetain(NSString.create(string = account))
            try {
                CFDictionarySetValue(query, kSecClass, kSecClassGenericPassword)
                CFDictionarySetValue(query, kSecAttrService, serviceRef)
                CFDictionarySetValue(query, kSecAttrAccount, accountRef)
                CFDictionarySetValue(query, kSecMatchLimit, kSecMatchLimitOne)
                CFDictionarySetValue(query, kSecReturnData, kCFBooleanTrue)

                val result = alloc<CFTypeRefVar>()
                val status = SecItemCopyMatching(query, result.ptr)
                when (status) {
                    errSecSuccess -> Unit
                    errSecItemNotFound -> return@memScoped null
                    else -> {
                        logger.error(LOG_TAG, "SecItemCopyMatching failed for $account (OSStatus=$status)")
                        return@memScoped null
                    }
                }
                val nsData = CFBridgingRelease(result.value) as? NSData ?: return@memScoped null
                val length = nsData.length.toInt()
                val bytes = ByteArray(length)
                if (length > 0) {
                    bytes.usePinned { pinned ->
                        platform.posix.memcpy(pinned.addressOf(0), nsData.bytes, length.toULong())
                    }
                }
                bytes
            } finally {
                CFBridgingRelease(serviceRef)
                CFBridgingRelease(accountRef)
                CFRelease(query)
            }
        }
    }

    override suspend fun remove(account: String) = withContext(dispatchers.default) {
        deleteItem(account)
    }

    private fun deleteItem(account: String) {
        memScoped {
            val query = CFDictionaryCreateMutable(
                kCFAllocatorDefault, 3,
                kCFTypeDictionaryKeyCallBacks.ptr,
                kCFTypeDictionaryValueCallBacks.ptr,
            )
            val serviceRef = CFBridgingRetain(NSString.create(string = service))
            val accountRef = CFBridgingRetain(NSString.create(string = account))
            try {
                CFDictionarySetValue(query, kSecClass, kSecClassGenericPassword)
                CFDictionarySetValue(query, kSecAttrService, serviceRef)
                CFDictionarySetValue(query, kSecAttrAccount, accountRef)
                val status = SecItemDelete(query)
                if (status != errSecSuccess && status != errSecItemNotFound) {
                    logger.warn(LOG_TAG, "SecItemDelete returned OSStatus=$status for $account (continuing)")
                }
            } finally {
                CFBridgingRelease(serviceRef)
                CFBridgingRelease(accountRef)
                CFRelease(query)
            }
        }
    }

    private companion object {
        const val LOG_TAG = "KeychainAccess"
    }
}
