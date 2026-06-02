package com.plcoding.foldio.core.domain.crypto

import cocoapods.Clibsodium.crypto_aead_aes256gcm_decrypt
import cocoapods.Clibsodium.crypto_aead_aes256gcm_encrypt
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
 * **AES-256-GCM** via `crypto_aead_aes256gcm_encrypt` / `_decrypt`. The
 * layout libsodium produces (`ciphertext ‖ tag`, 16-byte tag-after-ct) is
 * the IETF GCM convention shared with JCE / BouncyCastle / browser
 * WebCrypto / the Foldio backend — bytes are wire-compatible across all
 * four.
 */
actual fun defaultChunkCipher(): ChunkCipher = IosChunkCipher()

@OptIn(ExperimentalForeignApi::class)
internal class IosChunkCipher : ChunkCipher {

    override fun seal(
        key: ByteArray,
        nonce: ByteArray,
        aad: ByteArray,
        plaintext: ByteArray,
    ): SealedChunk {
        require(nonce.size == ChunkCipher.NONCE_BYTES) {
            "nonce must be ${ChunkCipher.NONCE_BYTES} bytes, was ${nonce.size}"
        }
        require(key.size == AES_256_KEY_BYTES) {
            "key must be $AES_256_KEY_BYTES bytes, was ${key.size}"
        }
        val ctAndTag = ByteArray(plaintext.size + ChunkCipher.TAG_BYTES)
        memScoped {
            val outLen = alloc<ULongVar>()
            val rc = plaintext.usePinned { plPin ->
                nonce.usePinned { noPin ->
                    key.usePinned { kPin ->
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
    }

    override fun open(
        key: ByteArray,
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
        require(key.size == AES_256_KEY_BYTES) {
            "key must be $AES_256_KEY_BYTES bytes, was ${key.size}"
        }
        val ctAndTag = ByteArray(ciphertext.size + tag.size).also {
            ciphertext.copyInto(it, 0)
            tag.copyInto(it, ciphertext.size)
        }
        val plain = ByteArray(ciphertext.size)
        memScoped {
            val outLen = alloc<ULongVar>()
            val rc = plain.usePinned { plPin ->
                nonce.usePinned { noPin ->
                    key.usePinned { kPin ->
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
    }

    private companion object {
        const val AES_256_KEY_BYTES = 32
    }
}
