package com.plcoding.foldio.auth.data.token

import co.touchlab.kermit.Logger
import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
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
import platform.CoreFoundation.kCFBooleanTrue
import platform.CoreFoundation.kCFTypeDictionaryKeyCallBacks
import platform.CoreFoundation.kCFTypeDictionaryValueCallBacks
import platform.Foundation.CFBridgingRelease
import platform.Foundation.CFBridgingRetain
import platform.Foundation.NSData
import platform.Foundation.NSString
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.create
import platform.Foundation.dataUsingEncoding
import platform.Security.SecItemAdd
import platform.Security.SecItemCopyMatching
import platform.Security.SecItemDelete
import platform.Security.errSecItemNotFound
import platform.Security.errSecSuccess
import platform.Security.kSecAttrAccessible
import platform.Security.kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
import platform.Security.kSecAttrAccount
import platform.Security.kSecAttrService
import platform.Security.kSecClass
import platform.Security.kSecClassGenericPassword
import platform.Security.kSecMatchLimit
import platform.Security.kSecMatchLimitOne
import platform.Security.kSecReturnData
import platform.Security.kSecValueData

/**
 * iOS implementation of [SecureTokenStorage] backed by Keychain Services.
 *
 * Each of the 3 values is stored as a `kSecClassGenericPassword` item under the
 * service `com.plcoding.foldio` with distinct `kSecAttrAccount` values. Keychain
 * entries are encrypted at rest by the OS, so we do not layer additional
 * application-level encryption on top.
 *
 * Accessibility is set to `kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly` so
 * tokens are readable after the user has unlocked the device once after boot and
 * are never copied to iCloud Keychain / backups — matching the "local only"
 * expectation for session credentials in spec 015.
 *
 * All Keychain calls are C interop and synchronous. We wrap them on
 * [DispatcherProvider.io] so callers can treat this class as main-safe.
 *
 * Memory management notes:
 * - `CFDictionaryCreateMutable` is called with `kCFTypeDictionaryKeyCallBacks` /
 *   `kCFTypeDictionaryValueCallBacks` so Core Foundation retains/releases every
 *   value we insert. Each `CFBridgingRetain` is paired with an immediate
 *   `CFBridgingRelease` after insertion to drop our extra +1, and every mutable
 *   dictionary is released via `CFRelease` once we're done with it.
 * - Every `SecItem*` call has its `OSStatus` inspected. Writes (`SecItemAdd`) that
 *   fail for anything other than the expected "already exists" race are logged
 *   and thrown so the caller surfaces the failure instead of silently returning
 *   a broken session. Reads treat `errSecItemNotFound` as "no token persisted".
 */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
actual class SecureTokenStorage(
    private val dispatchers: DispatcherProvider,
) : SecureTokenStore {

    private val logger = Logger.withTag("SecureTokenStorage")

    actual override suspend fun saveTokens(
        accessToken: String,
        refreshToken: String,
        userId: String,
        email: String,
    ) = withContext(dispatchers.io) {
        setItem(ACCOUNT_ACCESS_TOKEN, accessToken)
        setItem(ACCOUNT_REFRESH_TOKEN, refreshToken)
        setItem(ACCOUNT_USER_ID, userId)
        setItem(ACCOUNT_EMAIL, email)
    }

    actual override suspend fun getAccessToken(): String? = withContext(dispatchers.io) {
        getItem(ACCOUNT_ACCESS_TOKEN)
    }

    actual override suspend fun getRefreshToken(): String? = withContext(dispatchers.io) {
        getItem(ACCOUNT_REFRESH_TOKEN)
    }

    actual override suspend fun getUserId(): String? = withContext(dispatchers.io) {
        getItem(ACCOUNT_USER_ID)
    }

    actual override suspend fun getEmail(): String? = withContext(dispatchers.io) {
        getItem(ACCOUNT_EMAIL)
    }

    actual override suspend fun clearTokens() = withContext(dispatchers.io) {
        deleteItem(ACCOUNT_ACCESS_TOKEN)
        deleteItem(ACCOUNT_REFRESH_TOKEN)
        deleteItem(ACCOUNT_USER_ID)
        deleteItem(ACCOUNT_EMAIL)
    }

    private fun setItem(account: String, value: String) {
        // Delete any existing entry so we can always write the latest value.
        deleteItem(account)

        val nsString = NSString.create(string = value)
        val nsData = nsString.dataUsingEncoding(NSUTF8StringEncoding)
            ?: error("Failed to encode Keychain value for $account as UTF-8 data")

        memScoped {
            val query = CFDictionaryCreateMutable(
                allocator = null,
                capacity = 5,
                keyCallBacks = kCFTypeDictionaryKeyCallBacks.ptr,
                valueCallBacks = kCFTypeDictionaryValueCallBacks.ptr,
            )
            // Each CFBridgingRetain returns a +1 CFTypeRef. After CFDictionarySetValue
            // has retained it (via the managed value callbacks), we drop our +1 with
            // CFBridgingRelease so the only remaining retain is the dictionary's.
            val serviceRef = CFBridgingRetain(NSString.create(string = KEYCHAIN_SERVICE))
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

                val status = SecItemAdd(query, null)
                if (status != errSecSuccess) {
                    logger.e {
                        "SecItemAdd failed for account=$account (OSStatus=$status)"
                    }
                    throw IllegalStateException(
                        "Keychain write failed for $account: OSStatus=$status",
                    )
                }
            } finally {
                CFBridgingRelease(serviceRef)
                CFBridgingRelease(accountRef)
                CFBridgingRelease(dataRef)
                CFRelease(query)
            }
        }
    }

    private fun getItem(account: String): String? = memScoped {
        val query = CFDictionaryCreateMutable(
            allocator = null,
            capacity = 5,
            keyCallBacks = kCFTypeDictionaryKeyCallBacks.ptr,
            valueCallBacks = kCFTypeDictionaryValueCallBacks.ptr,
        )
        val serviceRef = CFBridgingRetain(NSString.create(string = KEYCHAIN_SERVICE))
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
                    logger.e {
                        "SecItemCopyMatching failed for account=$account (OSStatus=$status)"
                    }
                    return@memScoped null
                }
            }

            val nsData = CFBridgingRelease(result.value) as? NSData
                ?: return@memScoped null
            val length = nsData.length.toInt()
            if (length == 0) return@memScoped ""

            val bytes = ByteArray(length)
            bytes.usePinned { pinned ->
                platform.posix.memcpy(pinned.addressOf(0), nsData.bytes, length.toULong())
            }
            bytes.decodeToString()
        } finally {
            CFBridgingRelease(serviceRef)
            CFBridgingRelease(accountRef)
            CFRelease(query)
        }
    }

    private fun deleteItem(account: String) {
        memScoped {
            val query = CFDictionaryCreateMutable(
                allocator = null,
                capacity = 3,
                keyCallBacks = kCFTypeDictionaryKeyCallBacks.ptr,
                valueCallBacks = kCFTypeDictionaryValueCallBacks.ptr,
            )
            val serviceRef = CFBridgingRetain(NSString.create(string = KEYCHAIN_SERVICE))
            val accountRef = CFBridgingRetain(NSString.create(string = account))
            try {
                CFDictionarySetValue(query, kSecClass, kSecClassGenericPassword)
                CFDictionarySetValue(query, kSecAttrService, serviceRef)
                CFDictionarySetValue(query, kSecAttrAccount, accountRef)

                val status = SecItemDelete(query)
                // errSecItemNotFound is expected when no prior value exists — treat as success.
                if (status != errSecSuccess && status != errSecItemNotFound) {
                    logger.e {
                        "SecItemDelete failed for account=$account (OSStatus=$status)"
                    }
                    throw IllegalStateException(
                        "Keychain delete failed for $account: OSStatus=$status",
                    )
                }
            } finally {
                CFBridgingRelease(serviceRef)
                CFBridgingRelease(accountRef)
                CFRelease(query)
            }
        }
    }

    private companion object {
        const val KEYCHAIN_SERVICE = "com.plcoding.foldio"
        const val ACCOUNT_ACCESS_TOKEN = "session.accessToken"
        const val ACCOUNT_REFRESH_TOKEN = "session.refreshToken"
        const val ACCOUNT_USER_ID = "session.userId"
        const val ACCOUNT_EMAIL = "session.email"
    }
}
