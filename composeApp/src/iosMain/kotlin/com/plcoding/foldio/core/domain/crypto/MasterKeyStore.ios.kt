package com.plcoding.foldio.core.domain.crypto

import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import com.plcoding.foldio.core.logging.FoldioLogger
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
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
import platform.Security.kSecAttrAccessible
import platform.Security.kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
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
 * iOS actual: master-key bytes are stored in Keychain items — one per
 * [EnrolmentKind] (foreground) plus a parallel Worker slot for background access.
 *
 * Foreground items (BIOMETRIC, DEVICE_CREDENTIAL) use
 * `kSecAttrAccessibleWhenUnlockedThisDeviceOnly` and `kSecAttrSynchronizable = false`,
 * so they're encrypted at rest by the Secure Enclave's class key and excluded from
 * iCloud Keychain / device backups (UPG-001-033). The BIOMETRIC item additionally
 * carries `kSecAttrAccessControl = .biometryCurrentSet` so `SecItemCopyMatching`
 * triggers a Face ID / Touch ID prompt; the DEVICE_CREDENTIAL item omits the access
 * control so the bytes are returned silently after first unlock.
 *
 * The Worker slot (account [WORKER_ACCOUNT]) uses the looser
 * `kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly` so that `BGTaskScheduler`
 * handlers can read it while the screen is locked after the first unlock since boot
 * — `WhenUnlocked` would block background uploads. `kSecAttrSynchronizable` is still
 * `false` (never iCloud-synced). See ADR-011.
 */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
class IosMasterKeyStore(
    private val dispatchers: DispatcherProvider,
    private val logger: FoldioLogger,
) : MasterKeyStore {

    override suspend fun isBiometricAvailable(): Boolean = withContext(dispatchers.default) {
        val context = LAContext()
        memScoped {
            val errorRef = alloc<kotlinx.cinterop.ObjCObjectVar<NSError?>>()
            context.canEvaluatePolicy(
                LAPolicyDeviceOwnerAuthenticationWithBiometrics,
                errorRef.ptr,
            )
        }
    }

    override suspend fun enrolledKind(): EnrolmentKind? = withContext(dispatchers.default) {
        // DEVICE_CREDENTIAL first because it's the more common case (default
        // "remember me" path). enroll() wipes the other kind so only one is ever
        // present at a time.
        when {
            isPresent(EnrolmentKind.DEVICE_CREDENTIAL) -> EnrolmentKind.DEVICE_CREDENTIAL
            isPresent(EnrolmentKind.BIOMETRIC) -> EnrolmentKind.BIOMETRIC
            else -> null
        }
    }

    private fun isPresent(kind: EnrolmentKind): Boolean {
        // Query without authenticating: pass an LAContext that forbids interaction
        // so the lookup returns "exists" without triggering a biometric prompt.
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
                // errSecSuccess: present (we didn't request data, so no auth needed).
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
        // Re-enrolment supersedes any prior entry of either kind.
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
                    } else {
                        null
                    }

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
                            // DEVICE_CREDENTIAL: WhenUnlockedThisDeviceOnly is set via
                            // kSecAttrAccessible directly (no access-control object).
                            CFDictionarySetValue(
                                query,
                                kSecAttrAccessible,
                                kSecAttrAccessibleWhenUnlockedThisDeviceOnly,
                            )
                        }
                        CFDictionarySetValue(query, kSecAttrSynchronizable, kCFBooleanFalse)
                        val status = SecItemAdd(query, null)
                        if (status != errSecSuccess) {
                            logger.error(LOG_TAG, "SecItemAdd failed for master key (OSStatus=$status, kind=$kind)")
                            throw BiometricUnwrapException(
                                BiometricUnwrapFailure.UNKNOWN,
                            )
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
                        errSecItemNotFound -> {
                            throw BiometricUnwrapException(
                                BiometricUnwrapFailure.KEY_INVALIDATED,
                            )
                        }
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

    override suspend fun clear() = withContext(dispatchers.default) {
        clearInternal()
    }

    override suspend fun enrollWorkerKey(masterKey: MasterKey) {
        val keyBytes = masterKey.copyBytes()
        try {
            withContext(dispatchers.default) {
                // Idempotent replace: delete any prior item before adding so we never
                // hit errSecDuplicateItem on re-enrolment (login / cold-start refresh
                // / password change). Matches the SecureTokenStorage pattern.
                deleteWorkerItem()
                memScoped {
                    val data = keyBytes.usePinned { pinned ->
                        NSData.dataWithBytes(pinned.addressOf(0), keyBytes.size.toULong())
                    }
                    val query = CFDictionaryCreateMutable(
                        kCFAllocatorDefault, 6,
                        kCFTypeDictionaryKeyCallBacks.ptr,
                        kCFTypeDictionaryValueCallBacks.ptr,
                    )
                    val serviceRef = CFBridgingRetain(NSString.create(string = KEYCHAIN_SERVICE))
                    val accountRef = CFBridgingRetain(NSString.create(string = WORKER_ACCOUNT))
                    val dataRef = CFBridgingRetain(data)
                    try {
                        CFDictionarySetValue(query, kSecClass, kSecClassGenericPassword)
                        CFDictionarySetValue(query, kSecAttrService, serviceRef)
                        CFDictionarySetValue(query, kSecAttrAccount, accountRef)
                        CFDictionarySetValue(query, kSecValueData, dataRef)
                        // AfterFirstUnlock (NOT WhenUnlocked) so BGTaskScheduler can
                        // read the slot with the screen locked — see ADR-011 §iOS.
                        CFDictionarySetValue(
                            query,
                            kSecAttrAccessible,
                            kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly,
                        )
                        CFDictionarySetValue(query, kSecAttrSynchronizable, kCFBooleanFalse)
                        val status = SecItemAdd(query, null)
                        if (status != errSecSuccess) {
                            logger.error(
                                LOG_TAG,
                                "SecItemAdd failed for worker master key (OSStatus=$status)",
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
        } finally {
            keyBytes.fill(0)
        }
    }

    override suspend fun unwrapWorkerKey(): MasterKey? = withContext(dispatchers.default) {
        memScoped {
            val query = CFDictionaryCreateMutable(
                kCFAllocatorDefault, 5,
                kCFTypeDictionaryKeyCallBacks.ptr,
                kCFTypeDictionaryValueCallBacks.ptr,
            )
            val serviceRef = CFBridgingRetain(NSString.create(string = KEYCHAIN_SERVICE))
            val accountRef = CFBridgingRetain(NSString.create(string = WORKER_ACCOUNT))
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
                        logger.error(
                            LOG_TAG,
                            "SecItemCopyMatching failed for worker master key (OSStatus=$status)",
                        )
                        return@memScoped null
                    }
                }

                val nsData = CFBridgingRelease(result.value) as? NSData
                    ?: return@memScoped null
                val length = nsData.length.toInt()
                if (length != MasterKey.BYTES) return@memScoped null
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
                CFRelease(query)
            }
        }
    }

    override suspend fun clearWorkerKey() = withContext(dispatchers.default) {
        deleteWorkerItem()
    }

    private fun deleteWorkerItem() {
        memScoped {
            val query = CFDictionaryCreateMutable(
                kCFAllocatorDefault, 3,
                kCFTypeDictionaryKeyCallBacks.ptr,
                kCFTypeDictionaryValueCallBacks.ptr,
            )
            val serviceRef = CFBridgingRetain(NSString.create(string = KEYCHAIN_SERVICE))
            val accountRef = CFBridgingRetain(NSString.create(string = WORKER_ACCOUNT))
            try {
                CFDictionarySetValue(query, kSecClass, kSecClassGenericPassword)
                CFDictionarySetValue(query, kSecAttrService, serviceRef)
                CFDictionarySetValue(query, kSecAttrAccount, accountRef)
                val status = SecItemDelete(query)
                if (status != errSecSuccess && status != errSecItemNotFound) {
                    logger.warn(
                        LOG_TAG,
                        "SecItemDelete returned OSStatus=$status for worker master key (continuing)",
                    )
                }
            } finally {
                CFBridgingRelease(serviceRef)
                CFBridgingRelease(accountRef)
                CFRelease(query)
            }
        }
    }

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
                        logger.warn(LOG_TAG, "SecItemDelete returned OSStatus=$status for kind=$kind (continuing)")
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
        const val LOG_TAG = "MasterKeyStore"
        const val KEYCHAIN_SERVICE = "com.plcoding.foldio"
        const val AUTH_REASON = "Unlock Foldio"

        // errSecInteractionNotAllowed is not exposed in the Kotlin/Native Security
        // bindings, so we hardcode the OSStatus value.
        const val INTERACTION_NOT_ALLOWED: Int = -25308

        const val WORKER_ACCOUNT = "worker.masterKey"

        fun accountFor(kind: EnrolmentKind): String = when (kind) {
            EnrolmentKind.BIOMETRIC -> "session.masterKey"
            EnrolmentKind.DEVICE_CREDENTIAL -> "session.masterKey.device"
        }
    }
}
