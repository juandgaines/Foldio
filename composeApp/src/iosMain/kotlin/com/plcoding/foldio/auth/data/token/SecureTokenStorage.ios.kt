package com.plcoding.foldio.auth.data.token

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
import platform.CoreFoundation.CFTypeRefVar
import platform.CoreFoundation.kCFBooleanTrue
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
 */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
actual class SecureTokenStorage(
    private val dispatchers: DispatcherProvider,
) : SecureTokenStore {

    actual override suspend fun saveTokens(
        accessToken: String,
        refreshToken: String,
        userId: String,
    ) = withContext(dispatchers.io) {
        setItem(ACCOUNT_ACCESS_TOKEN, accessToken)
        setItem(ACCOUNT_REFRESH_TOKEN, refreshToken)
        setItem(ACCOUNT_USER_ID, userId)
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

    actual override suspend fun clearTokens() = withContext(dispatchers.io) {
        deleteItem(ACCOUNT_ACCESS_TOKEN)
        deleteItem(ACCOUNT_REFRESH_TOKEN)
        deleteItem(ACCOUNT_USER_ID)
    }

    private fun cfString(value: String) = CFBridgingRetain(NSString.create(string = value))

    private fun setItem(account: String, value: String) {
        // Delete any existing entry so we can always write the latest value.
        deleteItem(account)

        val nsString = NSString.create(string = value)
        val nsData = nsString.dataUsingEncoding(NSUTF8StringEncoding) ?: return

        val query = CFDictionaryCreateMutable(null, 5, null, null)
        CFDictionarySetValue(query, kSecClass, kSecClassGenericPassword)
        CFDictionarySetValue(query, kSecAttrService, cfString(KEYCHAIN_SERVICE))
        CFDictionarySetValue(query, kSecAttrAccount, cfString(account))
        CFDictionarySetValue(query, kSecValueData, CFBridgingRetain(nsData))
        CFDictionarySetValue(
            query,
            kSecAttrAccessible,
            kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly,
        )

        SecItemAdd(query, null)
    }

    private fun getItem(account: String): String? = memScoped {
        val query = CFDictionaryCreateMutable(null, 5, null, null)
        CFDictionarySetValue(query, kSecClass, kSecClassGenericPassword)
        CFDictionarySetValue(query, kSecAttrService, cfString(KEYCHAIN_SERVICE))
        CFDictionarySetValue(query, kSecAttrAccount, cfString(account))
        CFDictionarySetValue(query, kSecMatchLimit, kSecMatchLimitOne)
        CFDictionarySetValue(query, kSecReturnData, kCFBooleanTrue)

        val result = alloc<CFTypeRefVar>()
        val status = SecItemCopyMatching(query, result.ptr)
        if (status != errSecSuccess) return@memScoped null

        val nsData = CFBridgingRelease(result.value) as? NSData ?: return@memScoped null
        val length = nsData.length.toInt()
        if (length == 0) return@memScoped ""

        val bytes = ByteArray(length)
        bytes.usePinned { pinned ->
            platform.posix.memcpy(pinned.addressOf(0), nsData.bytes, length.toULong())
        }
        bytes.decodeToString()
    }

    private fun deleteItem(account: String) {
        val query = CFDictionaryCreateMutable(null, 3, null, null)
        CFDictionarySetValue(query, kSecClass, kSecClassGenericPassword)
        CFDictionarySetValue(query, kSecAttrService, cfString(KEYCHAIN_SERVICE))
        CFDictionarySetValue(query, kSecAttrAccount, cfString(account))
        SecItemDelete(query)
    }

    private companion object {
        const val KEYCHAIN_SERVICE = "com.plcoding.foldio"
        const val ACCOUNT_ACCESS_TOKEN = "session.accessToken"
        const val ACCOUNT_REFRESH_TOKEN = "session.refreshToken"
        const val ACCOUNT_USER_ID = "session.userId"
    }
}
