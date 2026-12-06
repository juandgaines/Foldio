package com.plcoding.foldio.core.domain.crypto

internal const val HKDF_SHA256_BYTES: Int = 32

/**
 * RFC 5869 HKDF-SHA-256 with an empty salt, returning one 32-byte block. [info] is a
 * fixed ASCII label: libsodium binds HKDF's `ctx` as a C string, so it can't carry
 * arbitrary bytes.
 */
internal expect fun hkdfSha256(ikm: ByteArray, info: String): ByteArray
