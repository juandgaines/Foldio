package com.plcoding.foldio.core.domain.crypto

import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import kotlinx.coroutines.withContext
import org.bouncycastle.crypto.generators.Argon2BytesGenerator
import org.bouncycastle.crypto.params.Argon2Parameters
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

actual open class PasswordKdf actual constructor(
    private val dispatchers: DispatcherProvider,
) {

    private val secureRandom: SecureRandom = SecureRandom()

    actual open suspend fun derive(
        password: String,
        params: KdfParams,
    ): PasswordDerivedKeys = withContext(dispatchers.default) {
        require(params.kdfFunction == KdfParams.ARGON2ID) {
            "unsupported KDF: ${params.kdfFunction}"
        }
        val passwordBytes = password.toByteArray(Charsets.UTF_8)
        val seed = ByteArray(params.outputBytes)
        try {
            val argon2Params = Argon2Parameters.Builder(Argon2Parameters.ARGON2_id)
                .withVersion(Argon2Parameters.ARGON2_VERSION_13)
                .withSalt(params.salt)
                .withMemoryAsKB(params.kdfMemoryKb)
                .withIterations(params.kdfIterations)
                .withParallelism(params.kdfParallelism)
                .build()

            Argon2BytesGenerator().apply { init(argon2Params) }
                .generateBytes(passwordBytes, seed)
            PasswordDerivedKeys.fromSeed(seed)
        } finally {
            passwordBytes.fill(0)
            seed.fill(0)
        }
    }

    actual open suspend fun wrapMasterKey(
        masterKey: MasterKey,
        wrappingKey: ByteArray,
    ): WrappedMasterKey = withContext(dispatchers.default) {
        require(wrappingKey.size == MasterKey.BYTES) {
            "wrapping key must be ${MasterKey.BYTES} bytes, was ${wrappingKey.size}"
        }
        val iv = ByteArray(WrappedMasterKey.IV_BYTES).also(secureRandom::nextBytes)
        val keyBytes = masterKey.copyBytes()
        try {
            val cipher = Cipher.getInstance(AES_GCM_NO_PADDING).apply {
                init(
                    Cipher.ENCRYPT_MODE,
                    SecretKeySpec(wrappingKey, AES),
                    GCMParameterSpec(GCM_TAG_BITS, iv),
                )
            }
            val ctAndTag = cipher.doFinal(keyBytes)
            val combined = ByteArray(WrappedMasterKey.BYTES)
            System.arraycopy(iv, 0, combined, 0, WrappedMasterKey.IV_BYTES)
            System.arraycopy(ctAndTag, 0, combined, WrappedMasterKey.IV_BYTES, ctAndTag.size)
            WrappedMasterKey(combined)
        } finally {
            keyBytes.fill(0)
        }
    }

    actual open suspend fun unwrapMasterKey(
        wrapped: WrappedMasterKey,
        wrappingKey: ByteArray,
    ): MasterKey = withContext(dispatchers.default) {
        require(wrappingKey.size == MasterKey.BYTES) {
            "wrapping key must be ${MasterKey.BYTES} bytes, was ${wrappingKey.size}"
        }
        val blob = wrapped.copyBytes()
        val iv = blob.copyOfRange(0, WrappedMasterKey.IV_BYTES)
        val ctAndTag = blob.copyOfRange(WrappedMasterKey.IV_BYTES, blob.size)
        val cipher = Cipher.getInstance(AES_GCM_NO_PADDING).apply {
            init(
                Cipher.DECRYPT_MODE,
                SecretKeySpec(wrappingKey, AES),
                GCMParameterSpec(GCM_TAG_BITS, iv),
            )
        }
        val plain = cipher.doFinal(ctAndTag)
        try {
            MasterKey(plain)
        } finally {
            plain.fill(0)
        }
    }

    actual open fun generateSalt(): ByteArray =
        ByteArray(KdfParams.SALT_BYTES).also(secureRandom::nextBytes)

    actual open fun generateMasterKey(): MasterKey {
        val bytes = ByteArray(MasterKey.BYTES).also(secureRandom::nextBytes)
        return try {
            MasterKey(bytes)
        } finally {
            bytes.fill(0)
        }
    }

    private companion object {
        const val AES = "AES"
        const val AES_GCM_NO_PADDING = "AES/GCM/NoPadding"
        const val GCM_TAG_BITS = 128
    }
}
