package com.plcoding.foldio.upload.data

import com.plcoding.foldio.auth.test.FakeMasterKeyStore
import com.plcoding.foldio.core.domain.crypto.MasterKey
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertNotNull

/**
 * Unit tests for [WorkerMasterKeyProvider] — the R5.2b stub that the R5.2c
 * `UploadWorker` will consume. The provider is a thin delegate over
 * [com.plcoding.foldio.core.domain.crypto.MasterKeyStore.unwrapWorkerKey];
 * these tests pin that contract so future changes don't accidentally route
 * the Worker code path through [com.plcoding.foldio.core.domain.crypto.MasterKeyVault]
 * (which is empty after process death — exactly when a Worker would run).
 */
class WorkerMasterKeyProviderTest {

    @Test
    fun `unwrapWorkerKey returns the slot value when populated`() = runTest {
        val seeded = MasterKey(ByteArray(MasterKey.BYTES) { 7 })
        val store = FakeMasterKeyStore(initialWorkerSlot = seeded)
        val provider = WorkerMasterKeyProvider(store)

        val result = provider.unwrapWorkerKey()

        assertNotNull(result)
        assertEquals(seeded, result)
        assertEquals(1, store.unwrapWorkerKeyCallCount)
    }

    @Test
    fun `unwrapWorkerKey returns null when no slot enrolled`() = runTest {
        val store = FakeMasterKeyStore()
        val provider = WorkerMasterKeyProvider(store)

        val result = provider.unwrapWorkerKey()

        assertNull(result)
        assertEquals(1, store.unwrapWorkerKeyCallCount)
    }

    @Test
    fun `unwrapWorkerKey reflects clear plus re-enroll cycle`() = runTest {
        val first = MasterKey(ByteArray(MasterKey.BYTES) { 1 })
        val second = MasterKey(ByteArray(MasterKey.BYTES) { 2 })
        val store = FakeMasterKeyStore(initialWorkerSlot = first)
        val provider = WorkerMasterKeyProvider(store)

        assertEquals(first, provider.unwrapWorkerKey())

        store.clearWorkerKey()
        assertNull(provider.unwrapWorkerKey())

        store.enrollWorkerKey(second)
        assertEquals(second, provider.unwrapWorkerKey())
    }
}
