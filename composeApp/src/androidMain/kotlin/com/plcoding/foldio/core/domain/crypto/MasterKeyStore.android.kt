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
 * Android actual: AES-256-GCM keys in the AndroidKeyStore. Two aliases coexist —
 * the BIOMETRIC alias is gated by `BiometricPrompt` (BIOMETRIC_STRONG) and the
 * DEVICE_CREDENTIAL alias has no user-auth requirement so cold-start unwrap is
 * silent. Whichever kind is enrolled is the one [unwrap] uses; enrolling a new
 * kind clears the other so only one is ever active. StrongBox is preferred on
 * supported hardware; the implementation falls back to TEE on older devices.
 *
 * The blob format (12B IV ‖ ciphertext ‖ 16B tag) is the same for both kinds —
 * only the underlying key alias differs. Blobs live in the app's private files
 * directory and `android:allowBackup="false"` on the manifest gives the
 * backup-exclusion guarantee (UPG-001-033).
 */
class AndroidMasterKeyStore(
    private val context: Context,
    private val activityHolder: BiometricActivityHolder,
    private val dispatchers: DispatcherProvider,
) : MasterKeyStore {

    private val biometricManager: BiometricManager
        get() = BiometricManager.from(context)

    private fun blobFile(kind: EnrolmentKind): File =
        File(context.filesDir, blobFilenameFor(kind))

    override suspend fun isBiometricAvailable(): Boolean = withContext(dispatchers.default) {
        biometricManager.canAuthenticate(BIOMETRIC_STRONG) == BiometricManager.BIOMETRIC_SUCCESS
    }

    override suspend fun enrolledKind(): EnrolmentKind? = withContext(dispatchers.io) {
        // DEVICE_CREDENTIAL is checked first because it's the more common case
        // (default "remember me" path). Returning the first match is fine: enroll()
        // wipes the other kind so only one is ever present.
        when {
            isKindPresent(EnrolmentKind.DEVICE_CREDENTIAL) -> EnrolmentKind.DEVICE_CREDENTIAL
            isKindPresent(EnrolmentKind.BIOMETRIC) -> EnrolmentKind.BIOMETRIC
            else -> null
        }
    }

    override suspend fun enroll(masterKey: MasterKey, kind: EnrolmentKind) {
        if (kind == EnrolmentKind.BIOMETRIC && !isBiometricAvailable()) {
            throw BiometricUnwrapException(BiometricUnwrapFailure.UNAVAILABLE)
        }
        // Re-enrolment supersedes any prior wrapped blob, including the other kind.
        clearInternal()

        val secretKey = createKey(kind)
        val cipher = Cipher.getInstance(AES_GCM_NO_PADDING).apply {
            try {
                init(Cipher.ENCRYPT_MODE, secretKey)
            } catch (e: KeyPermanentlyInvalidatedException) {
                throw BiometricUnwrapException(BiometricUnwrapFailure.KEY_INVALIDATED, e)
            } catch (e: UserNotAuthenticatedException) {
                throw BiometricUnwrapException(BiometricUnwrapFailure.UNAVAILABLE, e)
            }
        }

        val finalCipher = if (kind == EnrolmentKind.BIOMETRIC) {
            authenticateWithBiometric(cipher, encrypt = true)
        } else {
            cipher
        }
        val keyBytes = masterKey.copyBytes()
        val blob = try {
            val ctAndTag = finalCipher.doFinal(keyBytes)
            finalCipher.iv + ctAndTag
        } finally {
            keyBytes.fill(0)
        }
        withContext(dispatchers.io) {
            blobFile(kind).writeBytes(blob)
        }
    }

    override suspend fun unwrap(): MasterKey {
        val kind = enrolledKind()
            ?: throw BiometricUnwrapException(BiometricUnwrapFailure.KEY_INVALIDATED)
        return unwrapKind(kind)
    }

    private suspend fun unwrapKind(kind: EnrolmentKind): MasterKey {
        if (kind == EnrolmentKind.BIOMETRIC && !isBiometricAvailable()) {
            throw BiometricUnwrapException(BiometricUnwrapFailure.UNAVAILABLE)
        }
        val blob = withContext(dispatchers.io) {
            val f = blobFile(kind)
            if (!f.exists()) null else f.readBytes()
        } ?: throw BiometricUnwrapException(BiometricUnwrapFailure.KEY_INVALIDATED)

        if (blob.size <= IV_BYTES) {
            throw BiometricUnwrapException(BiometricUnwrapFailure.KEY_INVALIDATED)
        }
        val iv = blob.copyOfRange(0, IV_BYTES)
        val ctAndTag = blob.copyOfRange(IV_BYTES, blob.size)

        val secretKey = loadKey(kind)
            ?: throw BiometricUnwrapException(BiometricUnwrapFailure.KEY_INVALIDATED)
        val cipher = Cipher.getInstance(AES_GCM_NO_PADDING).apply {
            try {
                init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_BITS, iv))
            } catch (e: KeyPermanentlyInvalidatedException) {
                throw BiometricUnwrapException(BiometricUnwrapFailure.KEY_INVALIDATED, e)
            }
        }

        val finalCipher = if (kind == EnrolmentKind.BIOMETRIC) {
            authenticateWithBiometric(cipher, encrypt = false)
        } else {
            cipher
        }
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

    override suspend fun enrollWorkerKey(masterKey: MasterKey) {
        // Replace any prior worker blob so re-enrolment (e.g. login after a
        // password change) supersedes the previous slot value.
        withContext(dispatchers.io) { clearWorkerInternal() }

        val secretKey = createWorkerKey()
        val cipher = Cipher.getInstance(AES_GCM_NO_PADDING).apply {
            init(Cipher.ENCRYPT_MODE, secretKey)
        }
        val keyBytes = masterKey.copyBytes()
        val blob = try {
            val ctAndTag = cipher.doFinal(keyBytes)
            cipher.iv + ctAndTag
        } finally {
            keyBytes.fill(0)
        }
        withContext(dispatchers.io) {
            workerBlobFile().writeBytes(blob)
        }
    }

    override suspend fun unwrapWorkerKey(): MasterKey? = withContext(dispatchers.io) {
        val f = workerBlobFile()
        if (!f.exists()) return@withContext null
        val blob = runCatching { f.readBytes() }.getOrNull() ?: return@withContext null
        if (blob.size <= IV_BYTES) return@withContext null

        val iv = blob.copyOfRange(0, IV_BYTES)
        val ctAndTag = blob.copyOfRange(IV_BYTES, blob.size)
        val secretKey = loadWorkerKey() ?: return@withContext null

        val plain = runCatching {
            val cipher = Cipher.getInstance(AES_GCM_NO_PADDING).apply {
                init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_BITS, iv))
            }
            cipher.doFinal(ctAndTag)
        }.getOrNull() ?: return@withContext null

        try {
            MasterKey(plain)
        } finally {
            plain.fill(0)
        }
    }

    override suspend fun clearWorkerKey() = withContext(dispatchers.io) {
        clearWorkerInternal()
    }

    private fun clearWorkerInternal() {
        runCatching {
            val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            if (ks.containsAlias(WORKER_ALIAS)) ks.deleteEntry(WORKER_ALIAS)
        }
        runCatching {
            val f = workerBlobFile()
            if (f.exists()) f.delete()
        }
    }

    private fun workerBlobFile(): File = File(context.filesDir, WORKER_BLOB_FILENAME)

    private fun loadWorkerKey(): SecretKey? = runCatching {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (ks.getEntry(WORKER_ALIAS, null) as? KeyStore.SecretKeyEntry)?.secretKey
    }.getOrNull()

    private fun createWorkerKey(): SecretKey {
        val builder = KeyGenParameterSpec.Builder(
            WORKER_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setKeySize(KEY_SIZE_BITS)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setRandomizedEncryptionRequired(true)
            // Worker slot: no user-auth requirement so a CoroutineWorker /
            // BGTaskScheduler handler can decrypt without a prompt. The raw key
            // never leaves the AndroidKeyStore HAL.
            .setUserAuthenticationRequired(false)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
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
            generator.init(
                builder.setIsStrongBoxBacked(false).build(),
            )
            generator.generateKey()
        }
    }

    private fun clearInternal() {
        runCatching {
            val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            EnrolmentKind.entries.forEach { kind ->
                val alias = aliasFor(kind)
                if (ks.containsAlias(alias)) ks.deleteEntry(alias)
            }
        }
        EnrolmentKind.entries.forEach { kind ->
            runCatching {
                val f = blobFile(kind)
                if (f.exists()) f.delete()
            }
        }
    }

    private fun isKindPresent(kind: EnrolmentKind): Boolean {
        val aliasPresent = runCatching {
            val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            ks.containsAlias(aliasFor(kind))
        }.getOrDefault(false)
        return aliasPresent && blobFile(kind).exists()
    }

    private fun loadKey(kind: EnrolmentKind): SecretKey? = runCatching {
        val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (ks.getEntry(aliasFor(kind), null) as? KeyStore.SecretKeyEntry)?.secretKey
    }.getOrNull()

    private fun createKey(kind: EnrolmentKind): SecretKey {
        val builder = KeyGenParameterSpec.Builder(
            aliasFor(kind),
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setKeySize(KEY_SIZE_BITS)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setRandomizedEncryptionRequired(true)

        if (kind == EnrolmentKind.BIOMETRIC) {
            builder
                .setUserAuthenticationRequired(true)
                .setInvalidatedByBiometricEnrollment(true)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                builder.setUserAuthenticationParameters(
                    /* timeout = */ 0,
                    /* type = */ KeyProperties.AUTH_BIOMETRIC_STRONG,
                )
            }
        } else {
            // DEVICE_CREDENTIAL: no user-auth requirement so unwrap is silent.
            // Encryption at rest is still enforced by the AndroidKeyStore HAL —
            // the raw key never leaves the secure hardware.
            builder.setUserAuthenticationRequired(false)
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
     * Drives [BiometricPrompt] on the current foreground activity. Only used for
     * the BIOMETRIC enrolment kind; DEVICE_CREDENTIAL skips this path entirely.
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
        const val KEY_SIZE_BITS = 256
        const val GCM_TAG_BITS = 128
        const val IV_BYTES = 12
        const val AES_GCM_NO_PADDING = "AES/GCM/NoPadding"

        fun aliasFor(kind: EnrolmentKind): String = when (kind) {
            EnrolmentKind.BIOMETRIC -> "foldio_master_key_biometric"
            EnrolmentKind.DEVICE_CREDENTIAL -> "foldio_master_key_device"
        }

        fun blobFilenameFor(kind: EnrolmentKind): String = when (kind) {
            EnrolmentKind.BIOMETRIC -> "foldio_master_key_biometric.blob"
            EnrolmentKind.DEVICE_CREDENTIAL -> "foldio_master_key_device.blob"
        }

        const val WORKER_ALIAS = "foldio_worker_master_key"
        const val WORKER_BLOB_FILENAME = "worker_master_key.bin"
    }
}
