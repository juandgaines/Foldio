package com.plcoding.foldio.core.domain.crypto

import cocoapods.Clibsodium.crypto_hash_sha256_BYTES
import cocoapods.Clibsodium.crypto_hash_sha256_final
import cocoapods.Clibsodium.crypto_hash_sha256_init
import cocoapods.Clibsodium.crypto_hash_sha256_state
import cocoapods.Clibsodium.crypto_hash_sha256_update
import kotlinx.cinterop.Arena
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.UByteVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.convert
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.usePinned

/**
 * iOS [CiphertextDigest] backed by libsodium's streaming SHA-256
 * (`crypto_hash_sha256_init` / `_update` / `_final`).
 *
 * The state struct is allocated in a long-lived [Arena] (not `memScoped`) so it
 * survives across [update] calls. The arena is freed inside [final] regardless
 * of success — and once [final] runs, the object is single-shot per spec.
 */
@OptIn(ExperimentalForeignApi::class)
actual class CiphertextDigest actual constructor() {

    private val arena = Arena()
    private val state = arena.alloc<crypto_hash_sha256_state>()
    private var finalized: Boolean = false

    init {
        val rc = crypto_hash_sha256_init(state.ptr)
        check(rc == 0) {
            arena.clear()
            "crypto_hash_sha256_init failed (rc=$rc)"
        }
    }

    actual fun update(bytes: ByteArray) {
        check(!finalized) { "CiphertextDigest already finalized" }
        if (bytes.isEmpty()) return
        bytes.usePinned { p ->
            val rc = crypto_hash_sha256_update(
                state.ptr,
                p.addressOf(0).reinterpret<UByteVar>(),
                bytes.size.convert(),
            )
            check(rc == 0) { "crypto_hash_sha256_update failed (rc=$rc)" }
        }
    }

    actual fun final(): String {
        check(!finalized) { "CiphertextDigest already finalized" }
        finalized = true
        val out = ByteArray(crypto_hash_sha256_BYTES.toInt())
        try {
            out.usePinned { p ->
                val rc = crypto_hash_sha256_final(
                    state.ptr,
                    p.addressOf(0).reinterpret<UByteVar>(),
                )
                check(rc == 0) { "crypto_hash_sha256_final failed (rc=$rc)" }
            }
        } finally {
            arena.clear()
        }
        return buildString(out.size * 2) {
            for (b in out) {
                val v = b.toInt() and 0xFF
                append(HEX[v ushr 4])
                append(HEX[v and 0x0F])
            }
        }
    }

    private companion object {
        val HEX = "0123456789abcdef".toCharArray()
    }
}
