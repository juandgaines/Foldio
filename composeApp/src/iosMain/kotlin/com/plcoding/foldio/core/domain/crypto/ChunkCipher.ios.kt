package com.plcoding.foldio.core.domain.crypto

import cocoapods.Clibsodium.crypto_aead_aes256gcm_decrypt
import cocoapods.Clibsodium.crypto_aead_aes256gcm_encrypt
import cocoapods.Clibsodium.crypto_auth_hmacsha256_final
import cocoapods.Clibsodium.crypto_auth_hmacsha256_init
import cocoapods.Clibsodium.crypto_auth_hmacsha256_state
import cocoapods.Clibsodium.crypto_auth_hmacsha256_update
import kotlinx.cinterop.Arena
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.UByteVar
import kotlinx.cinterop.ULongVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value

/**
 * iOS [ChunkCipher] backed by libsodium 1.0.20 (vendored XCFramework, see
 * `composeApp/build.gradle.kts`).
 *
 * - **HKDF-SHA-256** via `crypto_kdf_hkdf_sha256_extract` + `_expand`. Empty
 *   salt per ZK-guide §10.
 * - **AES-256-GCM** via `crypto_aead_aes256gcm_encrypt` / `_decrypt`. The
 *   layout libsodium produces (`ciphertext ‖ tag`, 16-byte tag-after-ct) is
 *   the IETF GCM convention shared with JCE / BouncyCastle / browser
 *   WebCrypto / the Foldio backend — bytes are wire-compatible across all
 *   four.
 */
actual fun defaultChunkCipher(): ChunkCipher = IosChunkCipher()

@OptIn(ExperimentalForeignApi::class)
internal class IosChunkCipher : ChunkCipher {

    override fun deriveNonce(
        masterKey: MasterKey,
        fileId: ByteArray,
        versionId: ByteArray,
        chunkIndex: Int,
    ): ByteArray {
        val info = chunkNonceInfo(fileId, versionId, chunkIndex)
        val ikm = masterKey.copyBytes()
        try {
            // RFC 5869 §2.2 — HKDF-Extract:
            //   PRK = HMAC-SHA-256(salt, IKM)
            // Empty salt per ZK-guide §10.
            val prk = hmacSha256(key = EMPTY_SALT, message = ikm)
            try {
                // RFC 5869 §2.3 — HKDF-Expand with L = 12 (single block since L ≤ 32):
                //   T(1) = HMAC-SHA-256(PRK, info ‖ 0x01)
                //   OKM  = first L bytes of T(1)
                val infoWithCounter = ByteArray(info.size + 1)
                info.copyInto(infoWithCounter, 0)
                infoWithCounter[info.size] = 0x01
                val t1 = hmacSha256(key = prk, message = infoWithCounter)
                infoWithCounter.fill(0)
                return t1.copyOfRange(0, ChunkCipher.NONCE_BYTES)
                    .also { t1.fill(0) }
            } finally {
                prk.fill(0)
            }
        } finally {
            ikm.fill(0)
        }
    }

    /**
     * Computes HMAC-SHA-256([key], [message]) via libsodium's streaming HMAC
     * API. Allocates one [Arena] for the 224-byte state struct; freed before
     * return.
     */
    private fun hmacSha256(key: ByteArray, message: ByteArray): ByteArray {
        val out = ByteArray(HMAC_BYTES)
        val arena = Arena()
        try {
            val state = arena.alloc<crypto_auth_hmacsha256_state>()
            // crypto_auth_hmacsha256_init accepts arbitrary key length and
            // pads / hashes per RFC 2104 §2. Empty key (size = 0) is legal
            // and gives PRK = HMAC(0x00 * 32, IKM) per RFC 5869's "if no
            // salt provided, HashLen zeros are used" guidance.
            if (key.isEmpty()) {
                val zeroKey = ByteArray(HMAC_BYTES)
                zeroKey.usePinned { kPin ->
                    val rc = crypto_auth_hmacsha256_init(
                        state.ptr,
                        kPin.addressOf(0).reinterpret<UByteVar>(),
                        zeroKey.size.convert(),
                    )
                    check(rc == 0) { "hmac_init failed (rc=$rc)" }
                }
            } else {
                key.usePinned { kPin ->
                    val rc = crypto_auth_hmacsha256_init(
                        state.ptr,
                        kPin.addressOf(0).reinterpret<UByteVar>(),
                        key.size.convert(),
                    )
                    check(rc == 0) { "hmac_init failed (rc=$rc)" }
                }
            }
            if (message.isNotEmpty()) {
                message.usePinned { mPin ->
                    val rc = crypto_auth_hmacsha256_update(
                        state.ptr,
                        mPin.addressOf(0).reinterpret<UByteVar>(),
                        message.size.convert<ULong>(),
                    )
                    check(rc == 0) { "hmac_update failed (rc=$rc)" }
                }
            }
            out.usePinned { oPin ->
                val rc = crypto_auth_hmacsha256_final(
                    state.ptr,
                    oPin.addressOf(0).reinterpret<UByteVar>(),
                )
                check(rc == 0) { "hmac_final failed (rc=$rc)" }
            }
        } finally {
            arena.clear()
        }
        return out
    }

    override fun seal(
        masterKey: MasterKey,
        nonce: ByteArray,
        aad: ByteArray,
        plaintext: ByteArray,
    ): SealedChunk {
        require(nonce.size == ChunkCipher.NONCE_BYTES) {
            "nonce must be ${ChunkCipher.NONCE_BYTES} bytes, was ${nonce.size}"
        }
        val keyBytes = masterKey.copyBytes()
        val ctAndTag = ByteArray(plaintext.size + ChunkCipher.TAG_BYTES)
        try {
            memScoped {
                val outLen = alloc<ULongVar>()
                val rc = plaintext.usePinned { plPin ->
                    nonce.usePinned { noPin ->
                        keyBytes.usePinned { kPin ->
                            ctAndTag.usePinned { cPin ->
                                aad.usePinned { aadPin ->
                                    crypto_aead_aes256gcm_encrypt(
                                        cPin.addressOf(0).reinterpret<UByteVar>(),
                                        outLen.ptr,
                                        plPin.addressOf(0).reinterpret<UByteVar>(),
                                        plaintext.size.convert(),
                                        // AAD: libsodium accepts a null pointer when `adlen` is 0.
                                        if (aad.isNotEmpty()) aadPin.addressOf(0).reinterpret<UByteVar>() else null,
                                        aad.size.convert(),
                                        null,
                                        noPin.addressOf(0).reinterpret<UByteVar>(),
                                        kPin.addressOf(0).reinterpret<UByteVar>(),
                                    )
                                }
                            }
                        }
                    }
                }
                check(rc == 0) { "AES-256-GCM encrypt failed (rc=$rc)" }
                check(outLen.value.toInt() == ctAndTag.size) {
                    "unexpected ciphertext length ${outLen.value}"
                }
            }
            val ct = ByteArray(plaintext.size).also { ctAndTag.copyInto(it, 0, 0, plaintext.size) }
            val tag = ByteArray(ChunkCipher.TAG_BYTES).also {
                ctAndTag.copyInto(it, 0, plaintext.size, ctAndTag.size)
            }
            return SealedChunk(nonce = nonce, ciphertext = ct, tag = tag)
        } finally {
            keyBytes.fill(0)
        }
    }

    override fun open(
        masterKey: MasterKey,
        nonce: ByteArray,
        aad: ByteArray,
        ciphertext: ByteArray,
        tag: ByteArray,
    ): ByteArray {
        require(nonce.size == ChunkCipher.NONCE_BYTES) {
            "nonce must be ${ChunkCipher.NONCE_BYTES} bytes, was ${nonce.size}"
        }
        require(tag.size == ChunkCipher.TAG_BYTES) {
            "tag must be ${ChunkCipher.TAG_BYTES} bytes, was ${tag.size}"
        }
        val keyBytes = masterKey.copyBytes()
        val ctAndTag = ByteArray(ciphertext.size + tag.size).also {
            ciphertext.copyInto(it, 0)
            tag.copyInto(it, ciphertext.size)
        }
        val plain = ByteArray(ciphertext.size)
        try {
            memScoped {
                val outLen = alloc<ULongVar>()
                val rc = plain.usePinned { plPin ->
                    nonce.usePinned { noPin ->
                        keyBytes.usePinned { kPin ->
                            ctAndTag.usePinned { cPin ->
                                aad.usePinned { aadPin ->
                                    crypto_aead_aes256gcm_decrypt(
                                        plPin.addressOf(0).reinterpret<UByteVar>(),
                                        outLen.ptr,
                                        null,
                                        cPin.addressOf(0).reinterpret<UByteVar>(),
                                        ctAndTag.size.convert(),
                                        if (aad.isNotEmpty()) aadPin.addressOf(0).reinterpret<UByteVar>() else null,
                                        aad.size.convert(),
                                        noPin.addressOf(0).reinterpret<UByteVar>(),
                                        kPin.addressOf(0).reinterpret<UByteVar>(),
                                    )
                                }
                            }
                        }
                    }
                }
                if (rc != 0) {
                    throw AeadIntegrityException("AES-GCM tag mismatch (libsodium rc=$rc)")
                }
                check(outLen.value.toInt() == plain.size) {
                    "unexpected plaintext length ${outLen.value}"
                }
            }
            return plain
        } finally {
            keyBytes.fill(0)
        }
    }

    private companion object {
        // crypto_auth_hmacsha256_BYTES = 32
        const val HMAC_BYTES = 32
        val EMPTY_SALT = ByteArray(0)
    }
}
