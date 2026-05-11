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
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString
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
 * FIX-LOOP-7 plan (2b) — single-blob session storage. The previous iOS
 * implementation kept 4 separate `kSecClassGenericPassword` items (one per
 * field), incurring 4 Keychain round-trips per save/load. This rewrite
 * serialises the whole [SessionData] as JSON and stores it as a single
 * Keychain item under [ACCOUNT_SESSION_V2], with an in-memory cache so the
 * 4 per-field getters resolve to cheap field reads after the first load.
 *
 * Accessibility stays at `kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly`
 * so the blob is readable after first unlock post-boot and never copied to
 * iCloud Keychain / device backups — matching spec 015's "local only"
 * expectation for session credentials.
 *
 * No app-level encryption is layered on top: Keychain's class-key encryption
 * is the trust boundary on iOS. (Android wraps the blob in a separate
 * `CryptoProvider` AES envelope because DataStore writes to a plain file in
 * the app sandbox; iOS doesn't need that extra layer.)
 *
 * Legacy migration: the 4 old per-field accounts (`session.accessToken`,
 * `session.refreshToken`, `session.userId`, `session.email`) are
 * best-effort `SecItemDelete`d on the first save under the new schema —
 * idempotent and cheap. Never shipped to production, so no compatibility
 * window is needed beyond that.
 *
 * All Keychain calls are C interop and synchronous. We wrap them on
 * [DispatcherProvider.io] so callers can treat this class as main-safe.
 * Concurrent saves/reads are serialised through [mutex] to keep the
 * in-memory cache coherent with the on-disk Keychain item.
 */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
actual class SecureTokenStorage(
    private val dispatchers: DispatcherProvider,
) : SecureTokenStore {

    private val logger = Logger.withTag("SecureTokenStorage")
    private val mutex = Mutex()

    // null = not yet loaded from Keychain; SessionData.EMPTY = loaded, no session.
    private var cached: SessionData? = null
    private var legacyPurged = false

    actual override suspend fun saveTokens(
        accessToken: String,
        refreshToken: String,
        userId: String,
        email: String,
    ) = withContext(dispatchers.io) {
        mutex.withLock {
            val session = SessionData(
                accessToken = accessToken,
                refreshToken = refreshToken,
                userId = userId,
                email = email,
            )
            writeSession(session)
            cached = session
            purgeLegacyAccountsIfNeeded()
        }
    }

    actual override suspend fun getAccessToken(): String? = readField { it.accessToken }

    actual override suspend fun getRefreshToken(): String? = readField { it.refreshToken }

    actual override suspend fun getUserId(): String? = readField { it.userId }

    actual override suspend fun getEmail(): String? = readField { it.email }

    actual override suspend fun clearTokens() = withContext(dispatchers.io) {
        mutex.withLock {
            deleteItem(ACCOUNT_SESSION_V2)
            cached = SessionData.EMPTY
        }
    }

    /**
     * Returns the requested field from the cached [SessionData], loading
     * from Keychain on first access. Empty strings become `null` so the
     * rest of the auth flow keeps its "absent token == not logged in"
     * semantics.
     */
    private suspend inline fun readField(crossinline selector: (SessionData) -> String): String? =
        withContext(dispatchers.io) {
            val data = mutex.withLock {
                cached ?: loadSession().also { cached = it }
            }
            selector(data).takeIf { it.isNotEmpty() }
        }

    private fun loadSession(): SessionData {
        val bytes = readItem(ACCOUNT_SESSION_V2) ?: return SessionData.EMPTY
        if (bytes.isEmpty()) return SessionData.EMPTY
        return try {
            SessionData.Json.decodeFromString<SessionData>(bytes.decodeToString())
        } catch (_: SerializationException) {
            logger.e { "Failed to decode session JSON from Keychain — treating as logged out" }
            SessionData.EMPTY
        }
    }

    private fun writeSession(session: SessionData) {
        val json = SessionData.Json.encodeToString(session)
        setItem(ACCOUNT_SESSION_V2, json)
    }

    /**
     * Best-effort delete of the 4 legacy per-field accounts on first save
     * under the new schema. Idempotent — `errSecItemNotFound` is treated as
     * success. Only runs once per process to keep saves cheap.
     */
    private fun purgeLegacyAccountsIfNeeded() {
        if (legacyPurged) return
        legacyPurged = true
        LEGACY_ACCOUNTS.forEach { account ->
            try {
                deleteItem(account)
            } catch (_: Throwable) {
                // Legacy entries that fail to delete are harmless — the new
                // single-account read path doesn't consult them. Swallow.
            }
        }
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

    private fun readItem(account: String): ByteArray? = memScoped {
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
            if (length == 0) return@memScoped ByteArray(0)

            val bytes = ByteArray(length)
            bytes.usePinned { pinned ->
                platform.posix.memcpy(pinned.addressOf(0), nsData.bytes, length.toULong())
            }
            bytes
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
        const val ACCOUNT_SESSION_V2 = "session.v2"
        val LEGACY_ACCOUNTS = listOf(
            "session.accessToken",
            "session.refreshToken",
            "session.userId",
            "session.email",
        )
    }
}
