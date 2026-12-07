package com.plcoding.foldio.core.domain.crypto

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.plcoding.foldio.auth.platform.BiometricActivityHolder
import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import com.plcoding.foldio.core.logging.FoldioLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.security.KeyStore
import javax.crypto.KeyGenerator

/**
 * ADR-038: [AndroidMasterKeyStore.purgeLegacySlots] deletes the pre-ADR-038 silent
 * master-key copies (Keystore alias + blob file for the device-credential and Worker
 * slots) on a real AndroidKeyStore, and is a no-op once they are gone.
 */
@RunWith(AndroidJUnit4::class)
class MasterKeyStoreLegacyPurgeInstrumentedTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val dispatchers = object : DispatcherProvider {
        override val main = Dispatchers.Main
        override val default = Dispatchers.Default
        override val io = Dispatchers.IO
    }

    private val logger = object : FoldioLogger {
        override fun debug(tag: String, message: String, throwable: Throwable?) = Unit
        override fun info(tag: String, message: String, throwable: Throwable?) = Unit
        override fun warn(tag: String, message: String, throwable: Throwable?) = Unit
        override fun error(tag: String, message: String, throwable: Throwable?) = Unit
    }

    // purgeLegacySlots never touches BiometricPrompt, so the holder stays empty.
    private val store = AndroidMasterKeyStore(context, BiometricActivityHolder(), dispatchers, logger)

    private val keyStore: KeyStore get() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    @After
    fun teardown() {
        LEGACY_ALIASES.forEach { if (keyStore.containsAlias(it)) keyStore.deleteEntry(it) }
        (LEGACY_FILES + BIOMETRIC_FILE).forEach { File(context.filesDir, it).delete() }
    }

    @Test
    fun purge_deletes_legacy_aliases_and_blobs_but_keeps_the_biometric_blob() = runTest {
        LEGACY_ALIASES.forEach(::createSilentKey)
        LEGACY_FILES.forEach { File(context.filesDir, it).writeBytes(ByteArray(60) { 1 }) }
        File(context.filesDir, BIOMETRIC_FILE).writeBytes(ByteArray(60) { 2 })

        store.purgeLegacySlots()

        LEGACY_ALIASES.forEach { assertFalse("$it survived purge", keyStore.containsAlias(it)) }
        LEGACY_FILES.forEach { assertFalse("$it survived purge", File(context.filesDir, it).exists()) }
        assertTrue(File(context.filesDir, BIOMETRIC_FILE).exists())
    }

    @Test
    fun purge_is_a_no_op_when_no_legacy_slot_exists() = runTest {
        store.purgeLegacySlots()
        store.purgeLegacySlots()

        LEGACY_ALIASES.forEach { assertFalse(keyStore.containsAlias(it)) }
        LEGACY_FILES.forEach { assertFalse(File(context.filesDir, it).exists()) }
    }

    private fun createSilentKey(alias: String) {
        val spec = KeyGenParameterSpec.Builder(
            alias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setKeySize(256)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setUserAuthenticationRequired(false)
            .build()
        KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(spec)
            generateKey()
        }
    }

    private companion object {
        val LEGACY_ALIASES = listOf("foldio_master_key_device", "foldio_worker_master_key")
        val LEGACY_FILES = listOf("foldio_master_key_device.blob", "worker_master_key.bin")
        const val BIOMETRIC_FILE = "foldio_master_key_biometric.blob"
    }
}
