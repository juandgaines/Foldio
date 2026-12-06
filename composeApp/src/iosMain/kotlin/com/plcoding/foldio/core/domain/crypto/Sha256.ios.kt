package com.plcoding.foldio.core.domain.crypto

import cocoapods.Clibsodium.crypto_hash_sha256_BYTES
import cocoapods.Clibsodium.crypto_hash_sha256_final
import cocoapods.Clibsodium.crypto_hash_sha256_init
import cocoapods.Clibsodium.crypto_hash_sha256_state
import cocoapods.Clibsodium.crypto_hash_sha256_update
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.UByteVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.usePinned

/**
 * iOS [sha256] backed by libsodium SHA-256 — the same crypto dependency
 * [CiphertextDigest]'s iOS actual uses (no new CommonCrypto cinterop). Returns
 * the raw 32-byte digest. Single-shot: the state struct lives only for this
 * call (`memScoped`), unlike the streaming digest which holds it across updates.
 */
@OptIn(ExperimentalForeignApi::class)
actual fun sha256(bytes: ByteArray): ByteArray = memScoped {
    val state = alloc<crypto_hash_sha256_state>()
    check(crypto_hash_sha256_init(state.ptr) == 0) { "crypto_hash_sha256_init failed" }
    if (bytes.isNotEmpty()) {
        bytes.usePinned { p ->
            val rc = crypto_hash_sha256_update(
                state.ptr,
                p.addressOf(0).reinterpret<UByteVar>(),
                bytes.size.convert(),
            )
            check(rc == 0) { "crypto_hash_sha256_update failed" }
        }
    }
    val out = ByteArray(crypto_hash_sha256_BYTES.toInt())
    out.usePinned { p ->
        val rc = crypto_hash_sha256_final(state.ptr, p.addressOf(0).reinterpret<UByteVar>())
        check(rc == 0) { "crypto_hash_sha256_final failed" }
    }
    out
}
