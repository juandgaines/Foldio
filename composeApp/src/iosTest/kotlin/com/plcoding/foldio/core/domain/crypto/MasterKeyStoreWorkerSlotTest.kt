package com.plcoding.foldio.core.domain.crypto

import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import com.plcoding.foldio.core.logging.FoldioLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/**
 * Unit test for the Worker master-key slot logic
 * (AC-R5-2b-005, AC-R5-2b-021, AC-R5-2b-022).
 *
 * Drives [IosMasterKeyStore]'s enroll/unwrap/clear worker-slot logic against an
 * [InMemoryKeychainAccess] double — the real `Security` framework can't be
 * written from a bare Kotlin/Native simulator test binary (no
 * keychain-access-group entitlement → `SecItemAdd` fails
 * `errSecMissingEntitlement`). The real-Keychain round-trip is covered by the
 * manual on-device test (AC-R5-2b-023/024). The slot is still wiped before/after
 * each test to keep the in-memory double isolated.
 */
class MasterKeyStoreWorkerSlotTest {

    private val dispatchers = object : DispatcherProvider {
        override val main = Dispatchers.Default
        override val io = Dispatchers.Default
        override val default = Dispatchers.Default
    }

    private val logger = object : FoldioLogger {
        override fun debug(tag: String, message: String, throwable: Throwable?) = Unit
        override fun info(tag: String, message: String, throwable: Throwable?) = Unit
        override fun warn(tag: String, message: String, throwable: Throwable?) = Unit
        override fun error(tag: String, message: String, throwable: Throwable?) = Unit
    }

    private val store = IosMasterKeyStore(dispatchers, logger, InMemoryKeychainAccess())

    @BeforeTest
    fun resetSlot() = runTest { store.clearWorkerKey() }

    @AfterTest
    fun cleanupSlot() = runTest { store.clearWorkerKey() }

    @Test
    fun `enroll then unwrap returns the same bytes`() = runTest {
        val seeded = MasterKey(ByteArray(MasterKey.BYTES) { i -> (i + 1).toByte() })

        store.enrollWorkerKey(seeded)
        val result = store.unwrapWorkerKey()

        assertNotNull(result)
        assertEquals(seeded, result)
    }

    @Test
    fun `unwrap returns null after clearWorkerKey`() = runTest {
        val seeded = MasterKey(ByteArray(MasterKey.BYTES) { i -> (i + 1).toByte() })
        store.enrollWorkerKey(seeded)
        assertNotNull(store.unwrapWorkerKey())

        store.clearWorkerKey()
        assertNull(store.unwrapWorkerKey())
    }

    @Test
    fun `unwrap returns null when no slot has ever been enrolled`() = runTest {
        // BeforeTest already cleared; verify the no-op + null contract.
        assertNull(store.unwrapWorkerKey())
    }

    @Test
    fun `re-enroll with different key returns the second key`() = runTest {
        val first = MasterKey(ByteArray(MasterKey.BYTES) { 1 })
        val second = MasterKey(ByteArray(MasterKey.BYTES) { 2 })

        store.enrollWorkerKey(first)
        store.enrollWorkerKey(second)
        val result = store.unwrapWorkerKey()

        assertNotNull(result)
        assertEquals(second, result)
    }

    @Test
    fun `clearWorkerKey is idempotent when no slot exists`() = runTest {
        // Two consecutive clears on empty Keychain must not throw.
        store.clearWorkerKey()
        store.clearWorkerKey()
        assertNull(store.unwrapWorkerKey())
    }
}
