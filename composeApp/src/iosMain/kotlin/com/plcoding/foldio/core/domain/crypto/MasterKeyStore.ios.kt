package com.plcoding.foldio.core.domain.crypto

import co.touchlab.kermit.Logger
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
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
import platform.Foundation.NSError
import platform.Foundation.NSString
import platform.Foundation.create
import platform.Foundation.dataWithBytes
import platform.LocalAuthentication.LAContext
import platform.LocalAuthentication.LAErrorAuthenticationFailed
import platform.LocalAuthentication.LAErrorBiometryLockout
import platform.LocalAuthentication.LAErrorBiometryNotAvailable
import platform.LocalAuthentication.LAErrorBiometryNotEnrolled
import platform.LocalAuthentication.LAErrorPasscodeNotSet
import platform.LocalAuthentication.LAErrorSystemCancel
import platform.LocalAuthentication.LAErrorUserCancel
import platform.LocalAuthentication.LAErrorUserFallback
import platform.LocalAuthentication.LAPolicyDeviceOwnerAuthenticationWithBiometrics
import platform.Security.SecAccessControlCreateWithFlags
import platform.Security.SecItemAdd
import platform.Security.SecItemCopyMatching
import platform.Security.SecItemDelete
import platform.Security.errSecItemNotFound
import platform.Security.errSecSuccess
import platform.Security.kSecAccessControlBiometryCurrentSet
import platform.Security.kSecAttrAccessControl
import platform.Security.kSecAttrAccessibleWhenUnlockedThisDeviceOnly
import platform.Security.kSecAttrAccount
import platform.Security.kSecAttrService
import platform.Security.kSecAttrSynchronizable
import platform.Security.kSecClass
import platform.Security.kSecClassGenericPassword
import platform.Security.kSecMatchLimit
import platform.Security.kSecMatchLimitOne
import platform.Security.kSecReturnData
import platform.Security.kSecUseAuthenticationContext
import platform.Security.kSecValueData
import kotlin.coroutines.resume

/**
 * iOS actual: master-key bytes are stored in a Keychain item with a biometric-gated
 * access control flag (`kSecAccessControlBiometryCurrentSet`). Reading the item routes
 * through [LAContext.evaluatePolicy] under the hood. The item is non-syncable
 * (`kSecAttrSynchronizable = kCFBooleanFalse`) and accessible only after first unlock
 * on this device, satisfying UPG-001-033's "no iCloud / backup" requirement.
 *
 * Why no separate ciphertext file (as the Android side has): the Keychain on iOS is
 * already encrypted at rest by the Secure Enclave's class key, and the
 * `kSecAttrAccessibleWhenUnlockedThisDeviceOnly` accessibility class prevents the entry
 * from being written to backups or restored to a different device. The biometric ACL
 * means a successful `LAContext.evaluatePolicy` is required for `SecItemCopyMatching`
 * to return the bytes.
 */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
class IosMasterKeyStore : MasterKeyStore {

    private val logger = Logger.withTag("MasterKeyStore")

    override suspend fun isBiometricAvailable(): Boolean = withContext(Dispatchers.Default) {
        val context = LAContext()
        memScoped {
            val errorRef = alloc<kotlinx.cinterop.ObjCObjectVar<NSError?>>()
            context.canEvaluatePolicy(
                LAPolicyDeviceOwnerAuthenticationWithBiometrics,
                errorRef.ptr,
            )
        }
    }

    override suspend fun hasEnrolledKey(): Boolean = withContext(Dispatchers.Default) {
        // Query without authenticating: the entry is present iff `enroll` has run and
        // the OS has not invalidated it (e.g. via biometric set change). We pass a
        // pre-authenticated LAContext that explicitly skips UI to avoid prompting.
        val ctx = LAContext().apply {
            // localizedReason is required when evaluating; not needed for "exists?".
            interactionNotAllowed = true
        }
        memScoped {
            val query = CFDictionaryCreateMutable(
                kCFAllocatorDefault, 5,
                kCFTypeDictionaryKeyCallBacks.ptr,
                kCFTypeDictionaryValueCallBacks.ptr,
            )
            val serviceRef = CFBridgingRetain(NSString.create(string = KEYCHAIN_SERVICE))
            val accountRef = CFBridgingRetain(NSString.create(string = KEY_ACCOUNT))
            val ctxRef = CFBridgingRetain(ctx)
            try {
                CFDictionarySetValue(query, kSecClass, kSecClassGenericPassword)
                CFDictionarySetValue(query, kSecAttrService, serviceRef)
                CFDictionarySetValue(query, kSecAttrAccount, accountRef)
                CFDictionarySetValue(query, kSecUseAuthenticationContext, ctxRef)
                val status = SecItemCopyMatching(query, null)
                // errSecSuccess: present (no auth needed because we asked for no data).
                // errSecInteractionNotAllowed (-25308): present but UI required to read
                // the bytes — still counts as "enrolled".
                status == errSecSuccess || status == INTERACTION_NOT_ALLOWED
            } finally {
                CFBridgingRelease(serviceRef)
                CFBridgingRelease(accountRef)
                CFBridgingRelease(ctxRef)
                CFRelease(query)
            }
        }
    }

    override suspend fun enroll(masterKey: MasterKey) {
        if (!isBiometricAvailable()) {
            throw BiometricUnwrapException(BiometricUnwrapFailure.UNAVAILABLE)
        }
        // Re-enrolment supersedes any prior entry.
        clearInternal()
        val keyBytes = masterKey.copyBytes()
        try {
            withContext(Dispatchers.Default) {
                memScoped {
                    val accessControl = SecAccessControlCreateWithFlags(
                        kCFAllocatorDefault,
                        kSecAttrAccessibleWhenUnlockedThisDeviceOnly,
                        kSecAccessControlBiometryCurrentSet,
                        null,
                    ) ?: throw BiometricUnwrapException(BiometricUnwrapFailure.UNAVAILABLE)

                    val data = keyBytes.usePinned { pinned ->
                        NSData.dataWithBytes(pinned.addressOf(0), keyBytes.size.toULong())
                    }
                    val query = CFDictionaryCreateMutable(
                        kCFAllocatorDefault, 7,
                        kCFTypeDictionaryKeyCallBacks.ptr,
                        kCFTypeDictionaryValueCallBacks.ptr,
                    )
                    val serviceRef = CFBridgingRetain(NSString.create(string = KEYCHAIN_SERVICE))
                    val accountRef = CFBridgingRetain(NSString.create(string = KEY_ACCOUNT))
                    val dataRef = CFBridgingRetain(data)
                    try {
                        CFDictionarySetValue(query, kSecClass, kSecClassGenericPassword)
                        CFDictionarySetValue(query, kSecAttrService, serviceRef)
                        CFDictionarySetValue(query, kSecAttrAccount, accountRef)
                        CFDictionarySetValue(query, kSecValueData, dataRef)
                        CFDictionarySetValue(query, kSecAttrAccessControl, accessControl)
                        CFDictionarySetValue(query, kSecAttrSynchronizable, kCFBooleanFalse)
                        val status = SecItemAdd(query, null)
                        if (status != errSecSuccess) {
                            logger.e { "SecItemAdd failed for master key (OSStatus=$status)" }
                            throw BiometricUnwrapException(
                                BiometricUnwrapFailure.UNKNOWN,
                            )
                        }
                    } finally {
                        CFBridgingRelease(serviceRef)
                        CFBridgingRelease(accountRef)
                        CFBridgingRelease(dataRef)
                        CFRelease(query)
                        CFRelease(accessControl)
                    }
                }
            }
        } finally {
            keyBytes.fill(0)
        }
    }

    override suspend fun unwrap(): MasterKey {
        val context = LAContext()
        // Drive the prompt ourselves so we get a deterministic auth before reading the
        // Keychain entry. Without this, SecItemCopyMatching would still trigger biometric
        // UI, but we wouldn't get to map LAError codes to BiometricUnwrapFailure.
        evaluateBiometric(context)

        return withContext(Dispatchers.Default) {
            memScoped {
                val query = CFDictionaryCreateMutable(
                    kCFAllocatorDefault, 6,
                    kCFTypeDictionaryKeyCallBacks.ptr,
                    kCFTypeDictionaryValueCallBacks.ptr,
                )
                val serviceRef = CFBridgingRetain(NSString.create(string = KEYCHAIN_SERVICE))
                val accountRef = CFBridgingRetain(NSString.create(string = KEY_ACCOUNT))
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
                        errSecItemNotFound -> {
                            throw BiometricUnwrapException(
                                BiometricUnwrapFailure.KEY_INVALIDATED,
                            )
                        }
                        else -> {
                            logger.e { "SecItemCopyMatching failed (OSStatus=$status)" }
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
                        platform.posix.memcpy(
                            pinned.addressOf(0),
                            nsData.bytes,
                            length.toULong(),
                        )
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

    override suspend fun clear() = withContext(Dispatchers.Default) {
        clearInternal()
    }

    private fun clearInternal() {
        memScoped {
            val query = CFDictionaryCreateMutable(
                kCFAllocatorDefault, 3,
                kCFTypeDictionaryKeyCallBacks.ptr,
                kCFTypeDictionaryValueCallBacks.ptr,
            )
            val serviceRef = CFBridgingRetain(NSString.create(string = KEYCHAIN_SERVICE))
            val accountRef = CFBridgingRetain(NSString.create(string = KEY_ACCOUNT))
            try {
                CFDictionarySetValue(query, kSecClass, kSecClassGenericPassword)
                CFDictionarySetValue(query, kSecAttrService, serviceRef)
                CFDictionarySetValue(query, kSecAttrAccount, accountRef)
                val status = SecItemDelete(query)
                if (status != errSecSuccess && status != errSecItemNotFound) {
                    logger.w { "SecItemDelete returned OSStatus=$status (continuing)" }
                }
            } finally {
                CFBridgingRelease(serviceRef)
                CFBridgingRelease(accountRef)
                CFRelease(query)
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
                if (success) {
                    cont.resume(Unit)
                } else {
                    cont.resumeWith(Result.failure(mapLAError(error)))
                }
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
        const val KEYCHAIN_SERVICE = "com.plcoding.foldio"
        const val KEY_ACCOUNT = "session.masterKey"
        const val AUTH_REASON = "Unlock Foldio"

        // errSecInteractionNotAllowed is not exposed in the Kotlin/Native Security
        // bindings, so we hardcode the OSStatus value.
        const val INTERACTION_NOT_ALLOWED: Int = -25308
    }
}
