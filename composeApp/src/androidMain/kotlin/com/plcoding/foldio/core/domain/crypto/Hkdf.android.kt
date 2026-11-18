package com.plcoding.foldio.core.domain.crypto

import org.bouncycastle.crypto.digests.SHA256Digest
import org.bouncycastle.crypto.generators.HKDFBytesGenerator
import org.bouncycastle.crypto.params.HKDFParameters

internal actual fun hkdfSha256(ikm: ByteArray, info: String): ByteArray {
    val out = ByteArray(HKDF_SHA256_BYTES)
    // Null salt: BouncyCastle keys the extract HMAC with zeros, as RFC 5869 §2.2 specifies.
    HKDFBytesGenerator(SHA256Digest())
        .apply { init(HKDFParameters(ikm, null, info.encodeToByteArray())) }
        .generateBytes(out, 0, out.size)
    return out
}
