# Android implementation (androidMain)

Two pieces: `BiometricActivityHolder` (lifecycle bridge) and `AndroidMasterKeyStore` (AndroidKeyStore + BiometricPrompt).

## BiometricActivityHolder

`BiometricPrompt` requires a `FragmentActivity`. The `MasterKeyStore` lives in Koin as a `single` with process lifetime; it cannot hold an activity reference safely. The holder bridges the two using a `WeakReference`.

```kotlin
package com.<org>.<app>.auth.platform

import androidx.fragment.app.FragmentActivity
import java.lang.ref.WeakReference

/**
 * Bind from MainActivity.onResume; unbind from onPause. Biometric calls that
 * arrive while no activity is foregrounded fail with
 * [BiometricUnwrapFailure.UNAVAILABLE].
 *
 * Stored as a WeakReference so leaks cannot extend the activity's life.
 */
class BiometricActivityHolder {

    @Volatile
    private var ref: WeakReference<FragmentActivity>? = null

    fun bind(activity: FragmentActivity) {
        ref = WeakReference(activity)
    }

    fun unbind(activity: FragmentActivity) {
        if (ref?.get() === activity) {
            ref = null
        }
    }

    fun current(): FragmentActivity? = ref?.get()
}
```

## MainActivity wiring

`MainActivity` MUST extend `FragmentActivity` (not `ComponentActivity` — `BiometricPrompt` rejects the latter).

```kotlin
class MainActivity : FragmentActivity() {

    private val biometricActivityHolder: BiometricActivityHolder by inject()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent { App() }
    }

    override fun onResume() {
        super.onResume()
        biometricActivityHolder.bind(this)
    }

    override fun onPause() {
        biometricActivityHolder.unbind(this)
        super.onPause()
    }
}
```

Also set `android:allowBackup="false"` on `<application>` in `AndroidManifest.xml`. Without it the wrapped blob from `filesDir` ends up in Google Drive backups and survives onto devices where the AndroidKeyStore alias does not exist — unrecoverable `KEY_INVALIDATED` on first launch after restore.

## AndroidMasterKeyStore

AES-256-GCM keys in AndroidKeyStore. Two aliases, two blob files. BIOMETRIC has `setUserAuthenticationRequired(true)` + `setInvalidatedByBiometricEnrollment(true)` and routes through `BiometricPrompt`. DEVICE_CREDENTIAL has neither, so cold-start unwrap is silent.

Blob format (both kinds): `[12-byte IV][ciphertext][16-byte GCM tag]`.

```kotlin
package com.<org>.<app>.core.data.crypto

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
import com.<org>.<app>.auth.platform.BiometricActivityHolder
import com.<org>.<app>.core.domain.coroutines.DispatcherProvider
import com.<org>.<app>.core.domain.crypto.*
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
        // DEVICE_CREDENTIAL is checked first — it's the default "remember me" path.
        // enroll() wipes the other kind so only one is ever present.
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
        withContext(dispatchers.io) { blobFile(kind).writeBytes(blob) }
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

    override suspend fun clear() = withContext(dispatchers.io) { clearInternal() }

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
            // the raw key never leaves secure hardware.
            builder.setUserAuthenticationRequired(false)
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            runCatching { builder.setIsStrongBoxBacked(true) }
        }

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        return try {
            generator.init(builder.build())
            generator.generateKey()
        } catch (e: Exception) {
            // StrongBox unavailable on this device — retry without it.
            generator.init(builder.setIsStrongBoxBacked(false).build())
            generator.generateKey()
        }
    }

    private suspend fun authenticateWithBiometric(cipher: Cipher, encrypt: Boolean): Cipher {
        val activity: FragmentActivity = activityHolder.current()
            ?: throw BiometricUnwrapException(BiometricUnwrapFailure.UNAVAILABLE)
        return suspendCancellableCoroutine { cont ->
            val executor = androidx.core.content.ContextCompat.getMainExecutor(context)
            val callback = object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    val authed = result.cryptoObject?.cipher
                    if (authed != null) cont.resume(authed)
                    else cont.resumeWithException(BiometricUnwrapException(BiometricUnwrapFailure.UNKNOWN))
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    val failure = when (errorCode) {
                        BiometricPrompt.ERROR_USER_CANCELED,
                        BiometricPrompt.ERROR_NEGATIVE_BUTTON,
                        BiometricPrompt.ERROR_CANCELED -> BiometricUnwrapFailure.USER_CANCELLED
                        BiometricPrompt.ERROR_LOCKOUT,
                        BiometricPrompt.ERROR_LOCKOUT_PERMANENT -> BiometricUnwrapFailure.LOCKOUT
                        BiometricPrompt.ERROR_NO_BIOMETRICS,
                        BiometricPrompt.ERROR_HW_NOT_PRESENT,
                        BiometricPrompt.ERROR_HW_UNAVAILABLE -> BiometricUnwrapFailure.UNAVAILABLE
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
                .setTitle(if (encrypt) "Enable biometric unlock" else "Unlock app")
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

        // Namespace these with your app's package to avoid collisions across apps.
        fun aliasFor(kind: EnrolmentKind): String = when (kind) {
            EnrolmentKind.BIOMETRIC -> "<app>_master_key_biometric"
            EnrolmentKind.DEVICE_CREDENTIAL -> "<app>_master_key_device"
        }

        fun blobFilenameFor(kind: EnrolmentKind): String = when (kind) {
            EnrolmentKind.BIOMETRIC -> "<app>_master_key_biometric.blob"
            EnrolmentKind.DEVICE_CREDENTIAL -> "<app>_master_key_device.blob"
        }
    }
}
```

## Gradle dependencies (androidMain)

```kotlin
androidMain.dependencies {
    implementation("androidx.biometric:biometric:1.2.0-alpha05")
    implementation("androidx.fragment:fragment-ktx:1.8.5")
}
```
