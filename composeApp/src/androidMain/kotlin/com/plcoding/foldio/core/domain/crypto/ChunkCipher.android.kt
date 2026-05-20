package com.plcoding.foldio.core.domain.crypto

import org.bouncycastle.crypto.digests.SHA256Digest
import org.bouncycastle.crypto.generators.HKDFBytesGenerator
import org.bouncycastle.crypto.params.HKDFParameters
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Android [ChunkCipher] backed by JCE (`AES/GCM/NoPadding`) for the AEAD and
 * BouncyCastle's [HKDFBytesGenerator] for the nonce derivation.
 *
 * Why BouncyCastle for HKDF: the JDK ships HMAC-SHA-256 but not RFC 5869 HKDF
 * as a top-level primitive — HKDF would otherwise be hand-rolled
 * `extract = HMAC(salt, ikm)` + `expand = HMAC(prk, T(n-1) || info || n)`,
 * which is exactly what we want to avoid per the "no hand-rolled crypto"
 * project rule. BouncyCastle is already on the classpath for Argon2id.
 */
actual fun defaultChunkCipher(): ChunkCipher = AndroidChunkCipher()

internal class AndroidChunkCipher : ChunkCipher {

    override fun deriveNonce(
        masterKey: MasterKey,
        fileId: ByteArray,
        versionId: ByteArray,
        chunkIndex: Int,
    ): ByteArray {
        val info = chunkNonceInfo(fileId, versionId, chunkIndex)
        val ikm = masterKey.copyBytes()
        try {
            val hkdf = HKDFBytesGenerator(SHA256Digest())
            // RFC 5869: salt is allowed to be empty; the ZK-guide spec uses an empty salt.
            hkdf.init(HKDFParameters(ikm, EMPTY_SALT, info))
            val out = ByteArray(ChunkCipher.NONCE_BYTES)
            hkdf.generateBytes(out, 0, out.size)
            return out
        } finally {
            ikm.fill(0)
        }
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
        try {
            val cipher = Cipher.getInstance(AES_GCM_NO_PADDING).apply {
                init(
                    Cipher.ENCRYPT_MODE,
                    SecretKeySpec(keyBytes, AES),
                    GCMParameterSpec(GCM_TAG_BITS, nonce),
                )
                updateAAD(aad)
            }
            val ctAndTag = cipher.doFinal(plaintext)
            val ctLen = ctAndTag.size - ChunkCipher.TAG_BYTES
            check(ctLen == plaintext.size) {
                "ciphertext length ($ctLen) did not match plaintext length (${plaintext.size})"
            }
            val ct = ByteArray(ctLen).also { ctAndTag.copyInto(it, 0, 0, ctLen) }
            val tag = ByteArray(ChunkCipher.TAG_BYTES).also {
                ctAndTag.copyInto(it, 0, ctLen, ctAndTag.size)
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
        try {
            val cipher = Cipher.getInstance(AES_GCM_NO_PADDING).apply {
                init(
                    Cipher.DECRYPT_MODE,
                    SecretKeySpec(keyBytes, AES),
                    GCMParameterSpec(GCM_TAG_BITS, nonce),
                )
                updateAAD(aad)
            }
            val ctAndTag = ByteArray(ciphertext.size + tag.size).also {
                ciphertext.copyInto(it, 0)
                tag.copyInto(it, ciphertext.size)
            }
            return try {
                cipher.doFinal(ctAndTag)
            } catch (e: AEADBadTagException) {
                throw AeadIntegrityException("AES-GCM tag mismatch: ${e.message}")
            }
        } finally {
            keyBytes.fill(0)
        }
    }

    private companion object {
        const val AES = "AES"
        const val AES_GCM_NO_PADDING = "AES/GCM/NoPadding"
        const val GCM_TAG_BITS = 128
        val EMPTY_SALT = ByteArray(0)
    }
}
