// TODO(R5.2c-followup): wire androidInstrumentedTest source set + runner.
// composeApp currently has no androidInstrumentedTest sourceSet declared in
// build.gradle.kts and no test instrumentation runner configured; this file
// will not be discovered by `:androidApp:connectedDebugAndroidTest` until that
// infra lands. Tracked as deferred work out of R5.2b per team-lead direction.
package com.plcoding.foldio.core.domain.crypto

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import com.plcoding.foldio.auth.platform.BiometricActivityHolder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class MasterKeyStoreWorkerSlotInstrumentedTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val dispatchers = object : DispatcherProvider {
        override val main = Dispatchers.Main
        override val default = Dispatchers.Default
        override val io = Dispatchers.IO
    }
    // Worker-slot methods never touch BiometricPrompt, so the holder stays empty.
    private val activityHolder = BiometricActivityHolder()

    private fun newStore(): AndroidMasterKeyStore =
        AndroidMasterKeyStore(context, activityHolder, dispatchers)

    @Before
    fun setup() = runTest {
        newStore().clearWorkerKey()
    }

    @After
    fun teardown() = runTest {
        newStore().clearWorkerKey()
    }

    @Test
    fun enroll_then_unwrap_returns_same_bytes() = runTest {
        val keyBytes = ByteArray(MasterKey.BYTES) { it.toByte() }
        val store = newStore()

        store.enrollWorkerKey(MasterKey(keyBytes))
        val unwrapped = store.unwrapWorkerKey()

        assertNotNull("expected non-null worker key after enrol", unwrapped)
        assertArrayEquals(keyBytes, unwrapped!!.copyBytes())
    }

    @Test
    fun clearWorkerKey_then_unwrap_returns_null() = runTest {
        val keyBytes = ByteArray(MasterKey.BYTES) { 7 }
        val store = newStore()

        store.enrollWorkerKey(MasterKey(keyBytes))
        store.clearWorkerKey()

        assertNull(store.unwrapWorkerKey())
        // Synchronous clear contract (AC-R5-2b-031): the blob file must be gone
        // by the time clearWorkerKey() returns — no async fan-out.
        val blob = File(context.filesDir, "worker_master_key.bin")
        assert(!blob.exists()) { "worker_master_key.bin still exists after clearWorkerKey()" }
    }

    @Test
    fun unwrap_after_cold_start_returns_same_key() = runTest {
        val keyBytes = ByteArray(MasterKey.BYTES) { (it * 3).toByte() }

        newStore().enrollWorkerKey(MasterKey(keyBytes))
        // New store instance simulates process restart: Keystore alias + blob
        // both survive across the boundary.
        val coldUnwrapped = newStore().unwrapWorkerKey()

        assertNotNull("expected non-null worker key after cold-start", coldUnwrapped)
        assertArrayEquals(keyBytes, coldUnwrapped!!.copyBytes())
    }
}
