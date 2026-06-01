package com.plcoding.foldio.core.domain.crypto

import java.security.SecureRandom

private val secureRandom by lazy { SecureRandom() }

/**
 * JVM/Android CSPRNG via [SecureRandom]. The default-strong algorithm
 * selection is left to the platform (`SecureRandom()` no-arg ctor — the
 * AndroidOpenSSL provider on API 21+).
 */
actual fun secureRandomBytes(size: Int): ByteArray {
    require(size >= 0) { "size must be ≥ 0, was $size" }
    val out = ByteArray(size)
    secureRandom.nextBytes(out)
    return out
}
