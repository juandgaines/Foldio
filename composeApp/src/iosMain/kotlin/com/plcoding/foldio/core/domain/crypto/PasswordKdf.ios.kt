package com.plcoding.foldio.core.domain.crypto

import cocoapods.Clibsodium.crypto_aead_aes256gcm_ABYTES
import cocoapods.Clibsodium.crypto_aead_aes256gcm_KEYBYTES
import cocoapods.Clibsodium.crypto_aead_aes256gcm_NPUBBYTES
import cocoapods.Clibsodium.crypto_aead_aes256gcm_encrypt
import cocoapods.Clibsodium.crypto_aead_aes256gcm_decrypt
import cocoapods.Clibsodium.crypto_pwhash
import cocoapods.Clibsodium.crypto_pwhash_ALG_ARGON2ID13
import cocoapods.Clibsodium.randombytes_buf
import cocoapods.Clibsodium.sodium_init
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ULongVar
import kotlinx.cinterop.UByteVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import kotlinx.coroutines.withContext

/**
 * iOS Argon2id KDF + AES-256-GCM master-key wrap implementation, backed by libsodium
 * (vendored via the `Clibsodium` XCFramework — see `composeApp/build.gradle.kts`).
 *
 * - Argon2id: `crypto_pwhash` with `crypto_pwhash_ALG_ARGON2ID13`. `memlimit` is bytes,
 *   so we multiply [KdfParams.kdfMemoryKb] by 1024. `opslimit` is iterations.
 * - AES-256-GCM wrap/unwrap: `crypto_aead_aes256gcm_*`. The 60-byte
 *   [WrappedMasterKey] layout (12B nonce ‖ 32B ct ‖ 16B tag) matches the IETF GCM
 *   tag-after-ct convention that libsodium and CryptoKit/JCA both produce, so blobs
 *   are byte-compatible across iOS / Android / server.
 * - Random sources go through `randombytes_buf` which is seeded by `SecRandomCopyBytes`
 *   on Apple platforms.
 */
@OptIn(ExperimentalForeignApi::class)
actual open class PasswordKdf actual constructor(
    private val dispatchers: DispatcherProvider,
) {

    init {
        // Idempotent. Returns 0 on success, 1 if already initialized, -1 on hard failure.
        check(sodium_init() >= 0) { "libsodium failed to initialize" }
    }

    actual open suspend fun derive(
        password: String,
        params: KdfParams,
    ): PasswordDerivedKeys = withContext(dispatchers.default) {
        require(params.kdfFunction == KdfParams.ARGON2ID) {
            "unsupported KDF: ${params.kdfFunction}"
        }
        require(params.salt.size == KdfParams.SALT_BYTES) {
            "salt must be ${KdfParams.SALT_BYTES} bytes"
        }
        require(params.kdfParallelism == 1) {
            "libsodium's crypto_pwhash only supports parallelism=1; got ${params.kdfParallelism}"
        }

        // libsodium's crypto_pwhash exposes `const char *` for password; cinterop binds
        // that to `String?`. Kotlin/Native handles UTF-8 encoding into a temporary
        // buffer it owns, so we cannot zero the bytes ourselves — best-effort only
        // (per the expect KDoc). The salt is fixed-length and passed as bytes.
        val seed = ByteArray(params.outputBytes)
        val passwordByteCount = password.encodeToByteArray().size
        try {
            seed.usePinned { outPin ->
                params.salt.usePinned { saltPin ->
                    val rc = crypto_pwhash(
                        outPin.addressOf(0).reinterpret<UByteVar>(),
                        seed.size.convert(),
                        password,
                        passwordByteCount.toULong(),
                        saltPin.addressOf(0).reinterpret<UByteVar>(),
                        params.kdfIterations.toULong(),
                        (params.kdfMemoryKb.toULong() * 1024UL).convert(),
                        crypto_pwhash_ALG_ARGON2ID13,
                    )
                    check(rc == 0) {
                        "Argon2id derivation failed (rc=$rc) — likely OOM at memlimit=${params.kdfMemoryKb}KB"
                    }
                }
            }
            PasswordDerivedKeys.fromSeed(seed)
        } finally {
            seed.fill(0)
        }
    }

    actual open suspend fun wrapMasterKey(
        masterKey: MasterKey,
        wrappingKey: ByteArray,
    ): WrappedMasterKey = withContext(dispatchers.default) {
        require(wrappingKey.size == crypto_aead_aes256gcm_KEYBYTES.toInt()) {
            "wrapping key must be ${crypto_aead_aes256gcm_KEYBYTES} bytes"
        }

        val nonce = ByteArray(crypto_aead_aes256gcm_NPUBBYTES.toInt())
        nonce.usePinned { p ->
            randombytes_buf(p.addressOf(0), nonce.size.convert())
        }

        val plain = masterKey.copyBytes()
        val cipherAndTag = ByteArray(plain.size + crypto_aead_aes256gcm_ABYTES.toInt())
        try {
            memScoped {
                val cipherLen = alloc<ULongVar>()
                val rc = plain.usePinned { plPin ->
                    nonce.usePinned { noPin ->
                        wrappingKey.usePinned { kPin ->
                            cipherAndTag.usePinned { cPin ->
                                crypto_aead_aes256gcm_encrypt(
                                    cPin.addressOf(0).reinterpret<UByteVar>(),
                                    cipherLen.ptr,
                                    plPin.addressOf(0).reinterpret<UByteVar>(),
                                    plain.size.convert(),
                                    null, 0UL,
                                    null,
                                    noPin.addressOf(0).reinterpret<UByteVar>(),
                                    kPin.addressOf(0).reinterpret<UByteVar>(),
                                )
                            }
                        }
                    }
                }
                check(rc == 0) { "AES-256-GCM encrypt failed (rc=$rc)" }
                check(cipherLen.value.toInt() == cipherAndTag.size) {
                    "unexpected ciphertext length ${cipherLen.value}"
                }
            }
            val combined = ByteArray(WrappedMasterKey.BYTES)
            nonce.copyInto(combined, 0)
            cipherAndTag.copyInto(combined, nonce.size)
            WrappedMasterKey(combined)
        } finally {
            plain.fill(0)
        }
    }

    actual open suspend fun unwrapMasterKey(
        wrapped: WrappedMasterKey,
        wrappingKey: ByteArray,
    ): MasterKey = withContext(dispatchers.default) {
        require(wrappingKey.size == crypto_aead_aes256gcm_KEYBYTES.toInt()) {
            "wrapping key must be ${crypto_aead_aes256gcm_KEYBYTES} bytes"
        }
        val blob = wrapped.copyBytes()
        val nonce = blob.copyOfRange(0, WrappedMasterKey.IV_BYTES)
        val cipherAndTag = blob.copyOfRange(WrappedMasterKey.IV_BYTES, blob.size)

        val plain = ByteArray(MasterKey.BYTES)
        memScoped {
            val plainLen = alloc<ULongVar>()
            val rc = plain.usePinned { plPin ->
                nonce.usePinned { noPin ->
                    wrappingKey.usePinned { kPin ->
                        cipherAndTag.usePinned { cPin ->
                            crypto_aead_aes256gcm_decrypt(
                                plPin.addressOf(0).reinterpret<UByteVar>(),
                                plainLen.ptr,
                                null,
                                cPin.addressOf(0).reinterpret<UByteVar>(),
                                cipherAndTag.size.convert(),
                                null, 0UL,
                                noPin.addressOf(0).reinterpret<UByteVar>(),
                                kPin.addressOf(0).reinterpret<UByteVar>(),
                            )
                        }
                    }
                }
            }
            // rc != 0 means tag mismatch — wrong wrapping key.
            check(rc == 0) { "AES-256-GCM decrypt failed (rc=$rc)" }
        }
        try {
            MasterKey(plain)
        } finally {
            plain.fill(0)
        }
    }

    actual open fun generateSalt(): ByteArray {
        val out = ByteArray(KdfParams.SALT_BYTES)
        out.usePinned { p ->
            randombytes_buf(p.addressOf(0), out.size.convert())
        }
        return out
    }

    actual open fun generateMasterKey(): MasterKey {
        val bytes = ByteArray(MasterKey.BYTES)
        bytes.usePinned { p ->
            randombytes_buf(p.addressOf(0), bytes.size.convert())
        }
        return try {
            MasterKey(bytes)
        } finally {
            bytes.fill(0)
        }
    }
}
