package com.plcoding.foldio.core.domain.crypto

import android.content.Context
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.security.keystore.UserNotAuthenticatedException
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricPrompt
import androidx.fragment.app.FragmentActivity
import com.plcoding.foldio.auth.platform.BiometricActivityHolder
import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import com.plcoding.foldio.core.logging.FoldioLogger
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.ProviderException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Android actual: the master key sealed under an AndroidKeyStore AES-256-GCM key gated by
 * `BiometricPrompt` (BIOMETRIC_STRONG); StrongBox preferred, TEE fallback. Blob format
 * `iv(12) ‖ ciphertext ‖ tag(16)` in the private files dir (`allowBackup="false"`,
 * UPG-001-033).
 */
class AndroidMasterKeyStore(
    private val context: Context,
    private val activityHolder: BiometricActivityHolder,
    private val dispatchers: DispatcherProvider,
    private val logger: FoldioLogger,
) : MasterKeyStore {

    private val biometricManager: BiometricManager
        get() = BiometricManager.from(context)

    private fun blobFile(): File = File(context.filesDir, BIOMETRIC_BLOB_FILENAME)

    override suspend fun isBiometricAvailable(): Boolean = withContext(dispatchers.default) {
        biometricManager.canAuthenticate(BIOMETRIC_STRONG) == BiometricManager.BIOMETRIC_SUCCESS
    }

    override suspend fun enrolledKind(): EnrolmentKind? = withContext(dispatchers.io) {
        if (isEnrolled()) EnrolmentKind.BIOMETRIC else null
    }

    override suspend fun enroll(masterKey: MasterKey, kind: EnrolmentKind) {
        if (!isBiometricAvailable()) {
            throw BiometricUnwrapException(BiometricUnwrapFailure.UNAVAILABLE)
        }
        // Re-enrolment supersedes any prior wrapped blob.
        clearInternal()

        val secretKey = createKey()
        val cipher = Cipher.getInstance(AES_GCM_NO_PADDING).apply {
            try {
                init(Cipher.ENCRYPT_MODE, secretKey)
            } catch (e: KeyPermanentlyInvalidatedException) {
                throw BiometricUnwrapException(BiometricUnwrapFailure.KEY_INVALIDATED, e)
            } catch (e: UserNotAuthenticatedException) {
                throw BiometricUnwrapException(BiometricUnwrapFailure.UNAVAILABLE, e)
            }
        }

        val finalCipher = authenticateWithBiometric(cipher, encrypt = true)
        val keyBytes = masterKey.copyBytes()
        val blob = try {
            val ctAndTag = finalCipher.doFinal(keyBytes)
            finalCipher.iv + ctAndTag
        } finally {
            keyBytes.fill(0)
        }
        withContext(dispatchers.io) {
            blobFile().writeBytes(blob)
        }
    }

    override suspend fun unwrap(): MasterKey {
        if (enrolledKind() == null) {
            throw BiometricUnwrapException(BiometricUnwrapFailure.KEY_INVALIDATED)
        }
        if (!isBiometricAvailable()) {
            throw BiometricUnwrapException(BiometricUnwrapFailure.UNAVAILABLE)
        }
        val blob = withContext(dispatchers.io) {
            val f = blobFile()
            if (!f.exists()) null else f.readBytes()
        } ?: throw BiometricUnwrapException(BiometricUnwrapFailure.KEY_INVALIDATED)

        if (blob.size <= IV_BYTES) {
            throw BiometricUnwrapException(BiometricUnwrapFailure.KEY_INVALIDATED)
        }
        val iv = blob.copyOfRange(0, IV_BYTES)
        val ctAndTag = blob.copyOfRange(IV_BYTES, blob.size)

        val secretKey = loadKey()
            ?: throw BiometricUnwrapException(BiometricUnwrapFailure.KEY_INVALIDATED)
        val cipher = Cipher.getInstance(AES_GCM_NO_PADDING).apply {
            try {
                init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_BITS, iv))
            } catch (e: KeyPermanentlyInvalidatedException) {
                throw BiometricUnwrapException(BiometricUnwrapFailure.KEY_INVALIDATED, e)
            }
        }

        val finalCipher = authenticateWithBiometric(cipher, encrypt = false)
        val plain = finalCipher.doFinal(ctAndTag)
        return try {
            MasterKey(plain)
        } finally {
            plain.fill(0)
        }
    }

    override suspend fun clear() = withContext(dispatchers.io) {
        clearInternal()
    }

    override suspend fun purgeLegacySlots() = withContext(dispatchers.io) {
        // Each step is independent so one failure can't leave another copy behind.
        LEGACY_ALIASES.forEach { alias ->
            try {
                val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
                if (ks.containsAlias(alias)) ks.deleteEntry(alias)
            } catch (e: GeneralSecurityException) {
                logger.warn(LOG_TAG, "Legacy alias $alias not purged", e)
            } catch (e: ProviderException) {
                logger.warn(LOG_TAG, "Legacy alias $alias not purged", e)
            } catch (e: IOException) {
                logger.warn(LOG_TAG, "Legacy alias $alias not purged", e)
            }
        }
        LEGACY_BLOB_FILENAMES.forEach { name ->
            val f = File(context.filesDir, name)
            if (f.exists() && !f.delete()) logger.warn(LOG_TAG, "Legacy blob $name not purged")
        }
    }

    private fun clearInternal() {
        runCatching {
            val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            if (ks.containsAlias(BIOMETRIC_ALIAS)) ks.deleteEntry(BIOMETRIC_ALIAS)
        }
        runCatching {
            val f = blobFile()
            if (f.exists()) f.delete()
        }
    }

    private fun isEnrolled(): Boolean {
        val aliasPresent = runCatching {
            val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            ks.containsAlias(BIOMETRIC_ALIAS)
        }.getOrDefault(false)
        return aliasPresent && blobFile().exists()
    }

    private fun loadKey(): SecretKey? = runCatching {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (ks.getEntry(BIOMETRIC_ALIAS, null) as? KeyStore.SecretKeyEntry)?.secretKey
    }.getOrNull()

    private fun createKey(): SecretKey {
        val builder = KeyGenParameterSpec.Builder(
            BIOMETRIC_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setKeySize(KEY_SIZE_BITS)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setRandomizedEncryptionRequired(true)
            .setUserAuthenticationRequired(true)
            .setInvalidatedByBiometricEnrollment(true)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            builder.setUserAuthenticationParameters(
                /* timeout = */ 0,
                /* type = */ KeyProperties.AUTH_BIOMETRIC_STRONG,
            )
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            // Prefer StrongBox where available; fall back silently to TEE if not.
            runCatching { builder.setIsStrongBoxBacked(true) }
        }

        val generator = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES,
            ANDROID_KEYSTORE,
        )
        return try {
            generator.init(builder.build())
            generator.generateKey()
        } catch (e: Exception) {
            // StrongBox unavailable on this device — retry without it.
            generator.init(
                builder.setIsStrongBoxBacked(false).build(),
            )
            generator.generateKey()
        }
    }

    /** Drives [BiometricPrompt] on the current foreground activity. */
    private suspend fun authenticateWithBiometric(
        cipher: Cipher,
        encrypt: Boolean,
    ): Cipher {
        val activity: FragmentActivity = activityHolder.current()
            ?: throw BiometricUnwrapException(BiometricUnwrapFailure.UNAVAILABLE)
        return suspendCancellableCoroutine { cont ->
            val executor = androidx.core.content.ContextCompat.getMainExecutor(context)
            val callback = object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    val authed = result.cryptoObject?.cipher
                    if (authed != null) {
                        cont.resume(authed)
                    } else {
                        cont.resumeWithException(
                            BiometricUnwrapException(BiometricUnwrapFailure.UNKNOWN),
                        )
                    }
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    val failure = when (errorCode) {
                        BiometricPrompt.ERROR_USER_CANCELED,
                        BiometricPrompt.ERROR_NEGATIVE_BUTTON,
                        BiometricPrompt.ERROR_CANCELED,
                            -> BiometricUnwrapFailure.USER_CANCELLED
                        BiometricPrompt.ERROR_LOCKOUT,
                        BiometricPrompt.ERROR_LOCKOUT_PERMANENT,
                            -> BiometricUnwrapFailure.LOCKOUT
                        BiometricPrompt.ERROR_NO_BIOMETRICS,
                        BiometricPrompt.ERROR_HW_NOT_PRESENT,
                        BiometricPrompt.ERROR_HW_UNAVAILABLE,
                            -> BiometricUnwrapFailure.UNAVAILABLE
                        else -> BiometricUnwrapFailure.UNKNOWN
                    }
                    cont.resumeWithException(BiometricUnwrapException(failure))
                }

                override fun onAuthenticationFailed() {
                    // Single failed attempt — let BiometricPrompt continue prompting.
                }
            }
            val prompt = BiometricPrompt(activity, executor, callback)
            val info = BiometricPrompt.PromptInfo.Builder()
                .setTitle(if (encrypt) "Enable biometric unlock" else "Unlock Foldio")
                .setSubtitle(
                    if (encrypt) "Confirm biometric to enable unlock"
                    else "Confirm biometric to continue",
                )
                .setNegativeButtonText("Use password")
                .setAllowedAuthenticators(BIOMETRIC_STRONG)
                .setConfirmationRequired(false)
                .build()
            prompt.authenticate(info, BiometricPrompt.CryptoObject(cipher))

            cont.invokeOnCancellation {
                runCatching { prompt.cancelAuthentication() }
            }
        }
    }

    private companion object {
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val KEY_SIZE_BITS = 256
        const val GCM_TAG_BITS = 128
        const val IV_BYTES = 12
        const val AES_GCM_NO_PADDING = "AES/GCM/NoPadding"

        const val BIOMETRIC_ALIAS = "foldio_master_key_biometric"
        const val BIOMETRIC_BLOB_FILENAME = "foldio_master_key_biometric.blob"

        const val LOG_TAG = "MasterKeyStore"

        // Pre-ADR-038 silent copies of the master key; only purgeLegacySlots names them.
        val LEGACY_ALIASES = listOf("foldio_master_key_device", "foldio_worker_master_key")
        val LEGACY_BLOB_FILENAMES = listOf("foldio_master_key_device.blob", "worker_master_key.bin")
    }
}
