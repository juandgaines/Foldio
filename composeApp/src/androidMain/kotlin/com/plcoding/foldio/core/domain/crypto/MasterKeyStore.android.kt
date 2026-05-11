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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Android actual: hardware-backed AES-256-GCM key in the AndroidKeyStore, gated by
 * [BiometricPrompt] with [BIOMETRIC_STRONG] only.
 *
 * The master key bytes never touch disk in plaintext: enrol encrypts them under the
 * biometric-gated Keystore key and writes the GCM blob (12B IV ‖ ciphertext ‖ 16B tag)
 * to a file in the app's private files directory. `android:allowBackup="false"` on the
 * manifest gives the backup-exclusion guarantee (UPG-001-033). StrongBox is preferred
 * on supported hardware; the implementation falls back to TEE on older devices.
 */
class AndroidMasterKeyStore(
    private val context: Context,
    private val activityHolder: BiometricActivityHolder,
) : MasterKeyStore {

    private val biometricManager: BiometricManager
        get() = BiometricManager.from(context)

    private val blobFile: File
        get() = File(context.filesDir, BLOB_FILENAME)

    override suspend fun isBiometricAvailable(): Boolean = withContext(Dispatchers.Default) {
        biometricManager.canAuthenticate(BIOMETRIC_STRONG) == BiometricManager.BIOMETRIC_SUCCESS
    }

    override suspend fun hasEnrolledKey(): Boolean = withContext(Dispatchers.IO) {
        keystoreContainsAlias() && blobFile.exists()
    }

    override suspend fun enroll(masterKey: MasterKey) {
        if (!isBiometricAvailable()) {
            throw BiometricUnwrapException(BiometricUnwrapFailure.UNAVAILABLE)
        }
        // Always start fresh: re-enrolment supersedes any prior wrapped blob.
        clearInternal()

        val secretKey = createBiometricKey()
        val cipher = Cipher.getInstance(AES_GCM_NO_PADDING).apply {
            try {
                init(Cipher.ENCRYPT_MODE, secretKey)
            } catch (e: KeyPermanentlyInvalidatedException) {
                throw BiometricUnwrapException(BiometricUnwrapFailure.KEY_INVALIDATED, e)
            } catch (e: UserNotAuthenticatedException) {
                // Should not happen for ENCRYPT_MODE with our params, but guard anyway.
                throw BiometricUnwrapException(BiometricUnwrapFailure.UNAVAILABLE, e)
            }
        }

        val authenticatedCipher = authenticateWithBiometric(cipher, encrypt = true)
        val keyBytes = masterKey.copyBytes()
        val blob = try {
            val ctAndTag = authenticatedCipher.doFinal(keyBytes)
            authenticatedCipher.iv + ctAndTag
        } finally {
            keyBytes.fill(0)
        }
        withContext(Dispatchers.IO) {
            blobFile.writeBytes(blob)
        }
    }

    override suspend fun unwrap(): MasterKey {
        if (!isBiometricAvailable()) {
            throw BiometricUnwrapException(BiometricUnwrapFailure.UNAVAILABLE)
        }
        val blob = withContext(Dispatchers.IO) {
            if (!blobFile.exists()) null else blobFile.readBytes()
        } ?: throw BiometricUnwrapException(BiometricUnwrapFailure.KEY_INVALIDATED)

        if (blob.size <= IV_BYTES) {
            throw BiometricUnwrapException(BiometricUnwrapFailure.KEY_INVALIDATED)
        }
        val iv = blob.copyOfRange(0, IV_BYTES)
        val ctAndTag = blob.copyOfRange(IV_BYTES, blob.size)

        val secretKey = loadBiometricKey()
            ?: throw BiometricUnwrapException(BiometricUnwrapFailure.KEY_INVALIDATED)
        val cipher = Cipher.getInstance(AES_GCM_NO_PADDING).apply {
            try {
                init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_BITS, iv))
            } catch (e: KeyPermanentlyInvalidatedException) {
                throw BiometricUnwrapException(BiometricUnwrapFailure.KEY_INVALIDATED, e)
            }
        }

        val authenticatedCipher = authenticateWithBiometric(cipher, encrypt = false)
        val plain = authenticatedCipher.doFinal(ctAndTag)
        return try {
            MasterKey(plain)
        } finally {
            plain.fill(0)
        }
    }

    override suspend fun clear() = withContext(Dispatchers.IO) {
        clearInternal()
    }

    private fun clearInternal() {
        runCatching {
            val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            if (ks.containsAlias(KEY_ALIAS)) ks.deleteEntry(KEY_ALIAS)
        }
        runCatching { if (blobFile.exists()) blobFile.delete() }
    }

    private fun keystoreContainsAlias(): Boolean = runCatching {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        ks.containsAlias(KEY_ALIAS)
    }.getOrDefault(false)

    private fun loadBiometricKey(): SecretKey? = runCatching {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (ks.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.secretKey
    }.getOrNull()

    private fun createBiometricKey(): SecretKey {
        val builder = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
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

    /**
     * Drives [BiometricPrompt] on the current foreground activity. Suspends until the
     * user authenticates, cancels, or hardware errors out. Returns the [Cipher] supplied
     * to the [BiometricPrompt.CryptoObject]; the cipher is now usable for a single
     * doFinal() call against the biometric-gated key.
     */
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
        const val KEY_ALIAS = "foldio_master_key_biometric"
        const val KEY_SIZE_BITS = 256
        const val GCM_TAG_BITS = 128
        const val IV_BYTES = 12
        const val AES_GCM_NO_PADDING = "AES/GCM/NoPadding"
        const val BLOB_FILENAME = "foldio_master_key_biometric.blob"
    }
}
