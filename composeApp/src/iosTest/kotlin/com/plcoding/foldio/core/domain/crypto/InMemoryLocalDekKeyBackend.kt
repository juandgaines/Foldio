package com.plcoding.foldio.core.domain.crypto

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.reinterpret
import platform.CoreFoundation.CFDictionaryCreateMutable
import platform.CoreFoundation.CFDictionarySetValue
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.CFRetain
import platform.CoreFoundation.kCFAllocatorDefault
import platform.CoreFoundation.kCFTypeDictionaryKeyCallBacks
import platform.CoreFoundation.kCFTypeDictionaryValueCallBacks
import platform.Foundation.CFBridgingRelease
import platform.Foundation.CFBridgingRetain
import platform.Foundation.NSNumber
import platform.Security.SecKeyCreateRandomKey
import platform.Security.SecKeyRef
import platform.Security.kSecAttrKeySizeInBits
import platform.Security.kSecAttrKeyType
import platform.Security.kSecAttrKeyTypeECSECPrimeRandom
import kotlinx.cinterop.ptr

/** Non-permanent software P-256 key: the real ECIES math without a keychain entitlement. */
@OptIn(ExperimentalForeignApi::class)
internal class InMemoryLocalDekKeyBackend : LocalDekKeyBackend {
    private var key: SecKeyRef? = null

    override fun loadPrivateKey(): SecKeyRef? = key?.let { CFRetain(it)?.reinterpret() }

    override fun createPrivateKey(): SecKeyRef? {
        val params = CFDictionaryCreateMutable(
            kCFAllocatorDefault, 0,
            kCFTypeDictionaryKeyCallBacks.ptr,
            kCFTypeDictionaryValueCallBacks.ptr,
        )
        val keySize = CFBridgingRetain(NSNumber(int = 256))
        try {
            CFDictionarySetValue(params, kSecAttrKeyType, kSecAttrKeyTypeECSECPrimeRandom)
            CFDictionarySetValue(params, kSecAttrKeySizeInBits, keySize)
            val created = SecKeyCreateRandomKey(params, null) ?: return null
            key = created
            return CFRetain(created)?.reinterpret()
        } finally {
            CFBridgingRelease(keySize)
            CFRelease(params)
        }
    }

    override fun deletePrivateKey() {
        key?.let { CFRelease(it) }
        key = null
    }
}
