package com.plcoding.foldio.core.domain.crypto

import cocoapods.Clibsodium.crypto_kdf_hkdf_sha256_expand
import cocoapods.Clibsodium.crypto_kdf_hkdf_sha256_extract
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.UByteVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.usePinned

@OptIn(ExperimentalForeignApi::class)
internal actual fun hkdfSha256(ikm: ByteArray, info: String): ByteArray {
    val prk = ByteArray(HKDF_SHA256_BYTES)
    val out = ByteArray(HKDF_SHA256_BYTES)
    try {
        prk.usePinned { prkPin ->
            ikm.usePinned { ikmPin ->
                // Null salt: libsodium keys the extract HMAC with zeros, as RFC 5869 §2.2 specifies.
                val rc = crypto_kdf_hkdf_sha256_extract(
                    prkPin.addressOf(0).reinterpret<UByteVar>(),
                    null,
                    0UL,
                    ikmPin.addressOf(0).reinterpret<UByteVar>(),
                    ikm.size.convert(),
                )
                check(rc == 0) { "HKDF extract failed (rc=$rc)" }
            }
            out.usePinned { outPin ->
                val rc = crypto_kdf_hkdf_sha256_expand(
                    outPin.addressOf(0).reinterpret<UByteVar>(),
                    out.size.convert(),
                    info,
                    info.encodeToByteArray().size.convert(),
                    prkPin.addressOf(0).reinterpret<UByteVar>(),
                )
                check(rc == 0) { "HKDF expand failed (rc=$rc)" }
            }
        }
    } finally {
        prk.fill(0)
    }
    return out
}
