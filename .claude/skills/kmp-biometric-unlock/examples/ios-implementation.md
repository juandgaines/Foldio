# iOS implementation (iosMain)

Keychain `kSecClassGenericPassword` items, one per `EnrolmentKind`. Both items use:

- `kSecAttrAccessibleWhenUnlockedThisDeviceOnly` — encrypted at rest by the Secure Enclave's class key, only readable while the device is unlocked.
- `kSecAttrSynchronizable = false` — excluded from iCloud Keychain.

The BIOMETRIC item additionally carries `kSecAttrAccessControl = .biometryCurrentSet` so `SecItemCopyMatching` triggers Face ID / Touch ID. **`biometryCurrentSet` (not `biometryAny`)** — re-enrolment invalidates the item, matching Android's `setInvalidatedByBiometricEnrollment(true)`.

iOS does NOT need an activity holder — `LAContext.evaluatePolicy` is window-agnostic.

## IosMasterKeyStore

```kotlin
package com.<org>.<app>.core.data.crypto

import com.<org>.<app>.core.domain.coroutines.DispatcherProvider
import com.<org>.<app>.core.domain.crypto.*
import com.<org>.<app>.core.logging.AppLogger
import kotlinx.cinterop.*
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import platform.CoreFoundation.*
import platform.Foundation.*
import platform.LocalAuthentication.*
import platform.Security.*
import kotlin.coroutines.resume

@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
class IosMasterKeyStore(
    private val dispatchers: DispatcherProvider,
    private val logger: AppLogger,
) : MasterKeyStore {

    override suspend fun isBiometricAvailable(): Boolean = withContext(dispatchers.default) {
        val context = LAContext()
        memScoped {
            val errorRef = alloc<ObjCObjectVar<NSError?>>()
            context.canEvaluatePolicy(
                LAPolicyDeviceOwnerAuthenticationWithBiometrics,
                errorRef.ptr,
            )
        }
    }

    override suspend fun enrolledKind(): EnrolmentKind? = withContext(dispatchers.default) {
        when {
            isPresent(EnrolmentKind.DEVICE_CREDENTIAL) -> EnrolmentKind.DEVICE_CREDENTIAL
            isPresent(EnrolmentKind.BIOMETRIC) -> EnrolmentKind.BIOMETRIC
            else -> null
        }
    }

    private fun isPresent(kind: EnrolmentKind): Boolean {
        // Query without authenticating: pass an LAContext that forbids interaction.
        // The lookup returns "exists" without triggering a biometric prompt.
        val ctx = LAContext().apply { interactionNotAllowed = true }
        return memScoped {
            val query = CFDictionaryCreateMutable(
                kCFAllocatorDefault, 5,
                kCFTypeDictionaryKeyCallBacks.ptr,
                kCFTypeDictionaryValueCallBacks.ptr,
            )
            val serviceRef = CFBridgingRetain(NSString.create(string = KEYCHAIN_SERVICE))
            val accountRef = CFBridgingRetain(NSString.create(string = accountFor(kind)))
            val ctxRef = CFBridgingRetain(ctx)
            try {
                CFDictionarySetValue(query, kSecClass, kSecClassGenericPassword)
                CFDictionarySetValue(query, kSecAttrService, serviceRef)
                CFDictionarySetValue(query, kSecAttrAccount, accountRef)
                CFDictionarySetValue(query, kSecUseAuthenticationContext, ctxRef)
                val status = SecItemCopyMatching(query, null)
                // errSecSuccess: present (no auth needed, we didn't request data).
                // errSecInteractionNotAllowed (-25308): present but UI required —
                // still counts as "enrolled" for the BIOMETRIC kind.
                status == errSecSuccess || status == INTERACTION_NOT_ALLOWED
            } finally {
                CFBridgingRelease(serviceRef)
                CFBridgingRelease(accountRef)
                CFBridgingRelease(ctxRef)
                CFRelease(query)
            }
        }
    }

    override suspend fun enroll(masterKey: MasterKey, kind: EnrolmentKind) {
        if (kind == EnrolmentKind.BIOMETRIC && !isBiometricAvailable()) {
            throw BiometricUnwrapException(BiometricUnwrapFailure.UNAVAILABLE)
        }
        clearInternal()
        val keyBytes = masterKey.copyBytes()
        try {
            withContext(dispatchers.default) {
                memScoped {
                    val accessControl = if (kind == EnrolmentKind.BIOMETRIC) {
                        SecAccessControlCreateWithFlags(
                            kCFAllocatorDefault,
                            kSecAttrAccessibleWhenUnlockedThisDeviceOnly,
                            kSecAccessControlBiometryCurrentSet,
                            null,
                        ) ?: throw BiometricUnwrapException(BiometricUnwrapFailure.UNAVAILABLE)
                    } else null

                    val data = keyBytes.usePinned { pinned ->
                        NSData.dataWithBytes(pinned.addressOf(0), keyBytes.size.toULong())
                    }
                    val query = CFDictionaryCreateMutable(
                        kCFAllocatorDefault, 7,
                        kCFTypeDictionaryKeyCallBacks.ptr,
                        kCFTypeDictionaryValueCallBacks.ptr,
                    )
                    val serviceRef = CFBridgingRetain(NSString.create(string = KEYCHAIN_SERVICE))
                    val accountRef = CFBridgingRetain(NSString.create(string = accountFor(kind)))
                    val dataRef = CFBridgingRetain(data)
                    try {
                        CFDictionarySetValue(query, kSecClass, kSecClassGenericPassword)
                        CFDictionarySetValue(query, kSecAttrService, serviceRef)
                        CFDictionarySetValue(query, kSecAttrAccount, accountRef)
                        CFDictionarySetValue(query, kSecValueData, dataRef)
                        if (accessControl != null) {
                            CFDictionarySetValue(query, kSecAttrAccessControl, accessControl)
                        } else {
                            // DEVICE_CREDENTIAL: WhenUnlockedThisDeviceOnly via kSecAttrAccessible
                            // (no access-control object — bytes return without UI).
                            CFDictionarySetValue(
                                query,
                                kSecAttrAccessible,
                                kSecAttrAccessibleWhenUnlockedThisDeviceOnly,
                            )
                        }
                        CFDictionarySetValue(query, kSecAttrSynchronizable, kCFBooleanFalse)
                        val status = SecItemAdd(query, null)
                        if (status != errSecSuccess) {
                            logger.error(LOG_TAG, "SecItemAdd failed (OSStatus=$status, kind=$kind)")
                            throw BiometricUnwrapException(BiometricUnwrapFailure.UNKNOWN)
                        }
                    } finally {
                        CFBridgingRelease(serviceRef)
                        CFBridgingRelease(accountRef)
                        CFBridgingRelease(dataRef)
                        CFRelease(query)
                        if (accessControl != null) CFRelease(accessControl)
                    }
                }
            }
        } finally {
            keyBytes.fill(0)
        }
    }

    override suspend fun unwrap(): MasterKey {
        val kind = enrolledKind()
            ?: throw BiometricUnwrapException(BiometricUnwrapFailure.KEY_INVALIDATED)
        val context = LAContext()
        if (kind == EnrolmentKind.BIOMETRIC) {
            // Drive the prompt ourselves so we get a deterministic auth before
            // SecItemCopyMatching. DEVICE_CREDENTIAL skips this — the Keychain
            // returns the bytes without UI.
            evaluateBiometric(context)
        }

        return withContext(dispatchers.default) {
            memScoped {
                val query = CFDictionaryCreateMutable(
                    kCFAllocatorDefault, 6,
                    kCFTypeDictionaryKeyCallBacks.ptr,
                    kCFTypeDictionaryValueCallBacks.ptr,
                )
                val serviceRef = CFBridgingRetain(NSString.create(string = KEYCHAIN_SERVICE))
                val accountRef = CFBridgingRetain(NSString.create(string = accountFor(kind)))
                val ctxRef = CFBridgingRetain(context)
                try {
                    CFDictionarySetValue(query, kSecClass, kSecClassGenericPassword)
                    CFDictionarySetValue(query, kSecAttrService, serviceRef)
                    CFDictionarySetValue(query, kSecAttrAccount, accountRef)
                    CFDictionarySetValue(query, kSecMatchLimit, kSecMatchLimitOne)
                    CFDictionarySetValue(query, kSecReturnData, kCFBooleanTrue)
                    CFDictionarySetValue(query, kSecUseAuthenticationContext, ctxRef)

                    val result = alloc<CFTypeRefVar>()
                    val status = SecItemCopyMatching(query, result.ptr)
                    when (status) {
                        errSecSuccess -> Unit
                        errSecItemNotFound -> throw BiometricUnwrapException(BiometricUnwrapFailure.KEY_INVALIDATED)
                        else -> {
                            logger.error(LOG_TAG, "SecItemCopyMatching failed (OSStatus=$status, kind=$kind)")
                            throw BiometricUnwrapException(BiometricUnwrapFailure.UNKNOWN)
                        }
                    }

                    val nsData = CFBridgingRelease(result.value) as? NSData
                        ?: throw BiometricUnwrapException(BiometricUnwrapFailure.UNKNOWN)
                    val length = nsData.length.toInt()
                    if (length != MasterKey.BYTES) {
                        throw BiometricUnwrapException(BiometricUnwrapFailure.KEY_INVALIDATED)
                    }
                    val bytes = ByteArray(length)
                    bytes.usePinned { pinned ->
                        platform.posix.memcpy(pinned.addressOf(0), nsData.bytes, length.toULong())
                    }
                    try {
                        MasterKey(bytes)
                    } finally {
                        bytes.fill(0)
                    }
                } finally {
                    CFBridgingRelease(serviceRef)
                    CFBridgingRelease(accountRef)
                    CFBridgingRelease(ctxRef)
                    CFRelease(query)
                }
            }
        }
    }

    override suspend fun clear() = withContext(dispatchers.default) { clearInternal() }

    private fun clearInternal() {
        EnrolmentKind.entries.forEach { kind ->
            memScoped {
                val query = CFDictionaryCreateMutable(
                    kCFAllocatorDefault, 3,
                    kCFTypeDictionaryKeyCallBacks.ptr,
                    kCFTypeDictionaryValueCallBacks.ptr,
                )
                val serviceRef = CFBridgingRetain(NSString.create(string = KEYCHAIN_SERVICE))
                val accountRef = CFBridgingRetain(NSString.create(string = accountFor(kind)))
                try {
                    CFDictionarySetValue(query, kSecClass, kSecClassGenericPassword)
                    CFDictionarySetValue(query, kSecAttrService, serviceRef)
                    CFDictionarySetValue(query, kSecAttrAccount, accountRef)
                    val status = SecItemDelete(query)
                    if (status != errSecSuccess && status != errSecItemNotFound) {
                        logger.warn(LOG_TAG, "SecItemDelete returned OSStatus=$status (continuing)")
                    }
                } finally {
                    CFBridgingRelease(serviceRef)
                    CFBridgingRelease(accountRef)
                    CFRelease(query)
                }
            }
        }
    }

    private suspend fun evaluateBiometric(context: LAContext): Unit =
        suspendCancellableCoroutine { cont ->
            context.evaluatePolicy(
                LAPolicyDeviceOwnerAuthenticationWithBiometrics,
                localizedReason = AUTH_REASON,
            ) { success, error ->
                if (cont.isCompleted) return@evaluatePolicy
                if (success) cont.resume(Unit)
                else cont.resumeWith(Result.failure(mapLAError(error)))
            }
        }

    private fun mapLAError(error: NSError?): BiometricUnwrapException {
        val code = error?.code ?: return BiometricUnwrapException(BiometricUnwrapFailure.UNKNOWN)
        val failure = when (code) {
            LAErrorUserCancel, LAErrorSystemCancel, LAErrorUserFallback ->
                BiometricUnwrapFailure.USER_CANCELLED
            LAErrorAuthenticationFailed ->
                BiometricUnwrapFailure.USER_CANCELLED
            LAErrorBiometryLockout ->
                BiometricUnwrapFailure.LOCKOUT
            LAErrorBiometryNotAvailable, LAErrorBiometryNotEnrolled, LAErrorPasscodeNotSet ->
                BiometricUnwrapFailure.UNAVAILABLE
            else -> BiometricUnwrapFailure.UNKNOWN
        }
        return BiometricUnwrapException(failure)
    }

    private companion object {
        const val LOG_TAG = "MasterKeyStore"
        const val KEYCHAIN_SERVICE = "com.<org>.<app>"  // use your bundle ID
        const val AUTH_REASON = "Unlock app"

        // errSecInteractionNotAllowed is not exposed in the Kotlin/Native
        // Security bindings, so we hardcode the OSStatus value.
        const val INTERACTION_NOT_ALLOWED: Int = -25308

        fun accountFor(kind: EnrolmentKind): String = when (kind) {
            EnrolmentKind.BIOMETRIC -> "session.masterKey"
            EnrolmentKind.DEVICE_CREDENTIAL -> "session.masterKey.device"
        }
    }
}
```

## Gotchas

- **Info.plist `NSFaceIDUsageDescription`** is required for Face ID. Without it the app crashes on first Face ID prompt.
- **`@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)`** is required for `cinterop` usage.
- **`CFBridgingRetain` / `CFBridgingRelease` pairing** — every retained ref must be released in `finally`, including the `accessControl` object.
- **Cancellation:** `LAContext.evaluatePolicy` callbacks fire on background threads; the `cont.isCompleted` check guards against double-resume when the coroutine is cancelled mid-prompt.
- **iCloud sync = silent data loss across devices.** Always set `kSecAttrSynchronizable = false`. The wrapped key is device-bound by the Secure Enclave's class key; syncing it just produces unreadable data on the destination device.
