package com.plcoding.foldio.core.domain.crypto

import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Android [ChunkCipher] backed by JCE (`AES/GCM/NoPadding`).
 */
actual fun defaultChunkCipher(): ChunkCipher = AndroidChunkCipher()

internal class AndroidChunkCipher : ChunkCipher {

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
        // Caller-supplied bytes — do NOT zero on return (we don't own them).
        val cipher = Cipher.getInstance(AES_GCM_NO_PADDING).apply {
            init(
                Cipher.ENCRYPT_MODE,
                SecretKeySpec(key, AES),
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
        val cipher = Cipher.getInstance(AES_GCM_NO_PADDING).apply {
            init(
                Cipher.DECRYPT_MODE,
                SecretKeySpec(key, AES),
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
    }

    private companion object {
        const val AES = "AES"
        const val AES_GCM_NO_PADDING = "AES/GCM/NoPadding"
        const val GCM_TAG_BITS = 128
        const val AES_256_KEY_BYTES = 32
    }
}
