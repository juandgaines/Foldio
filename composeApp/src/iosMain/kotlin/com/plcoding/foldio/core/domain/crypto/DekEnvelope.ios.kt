package com.plcoding.foldio.core.domain.crypto

import cocoapods.Clibsodium.randombytes_buf
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.usePinned

/**
 * iOS CSPRNG via libsodium's `randombytes_buf` (which under the hood reads
 * from `SecRandomCopyBytes` on Apple platforms). Same primitive
 * [PasswordKdf.ios] uses for salt + master-key generation, so the audit
 * surface is identical.
 */
@OptIn(ExperimentalForeignApi::class)
actual fun secureRandomBytes(size: Int): ByteArray {
    require(size >= 0) { "size must be ≥ 0, was $size" }
    val out = ByteArray(size)
    if (size == 0) return out
    out.usePinned { p ->
        randombytes_buf(p.addressOf(0), size.convert())
    }
    return out
}
