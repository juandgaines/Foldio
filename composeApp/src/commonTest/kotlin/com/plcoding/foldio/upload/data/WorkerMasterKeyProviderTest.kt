package com.plcoding.foldio.upload.data

import com.plcoding.foldio.auth.test.FakeMasterKeyStore
import com.plcoding.foldio.auth.test.FakeMasterKeyVault
import com.plcoding.foldio.core.domain.crypto.MasterKey
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertNotNull

/**
 * Unit tests for [WorkerMasterKeyProvider]. It prefers the hardware Worker slot
 * ([com.plcoding.foldio.core.domain.crypto.MasterKeyStore.unwrapWorkerKey]) and
 * falls back to the foreground [com.plcoding.foldio.core.domain.crypto.MasterKeyVault]
 * when the slot is unavailable AND the app is unlocked (device-tested: a
 * foreground save-back runs while unlocked, and the slot proved unreliable on
 * some devices). The fallback yields `null` after process death (vault empty),
 * preserving the post-death contract.
 */
class WorkerMasterKeyProviderTest {

    @Test
    fun `unwrapWorkerKey returns the slot value when populated`() = runTest {
        val seeded = MasterKey(ByteArray(MasterKey.BYTES) { 7 })
        val store = FakeMasterKeyStore(initialWorkerSlot = seeded)
        // Vault holds a DIFFERENT key — the slot must win (no fallback used).
        val vault = FakeMasterKeyVault(MasterKey(ByteArray(MasterKey.BYTES) { 9 }))
        val provider = WorkerMasterKeyProvider(store, vault)

        val result = provider.unwrapWorkerKey()

        assertNotNull(result)
        assertEquals(seeded, result)
        assertEquals(1, store.unwrapWorkerKeyCallCount)
    }

    @Test
    fun `unwrapWorkerKey returns null when slot empty and vault locked`() = runTest {
        val store = FakeMasterKeyStore()
        val provider = WorkerMasterKeyProvider(store, FakeMasterKeyVault())

        val result = provider.unwrapWorkerKey()

        assertNull(result)
        assertEquals(1, store.unwrapWorkerKeyCallCount)
    }

    @Test
    fun `unwrapWorkerKey falls back to the unlocked vault when slot empty`() = runTest {
        // Device-test scenario: foreground save-back, slot unreadable, app unlocked.
        val vaultKey = MasterKey(ByteArray(MasterKey.BYTES) { 5 })
        val store = FakeMasterKeyStore() // no worker slot
        val provider = WorkerMasterKeyProvider(store, FakeMasterKeyVault(vaultKey))

        val result = provider.unwrapWorkerKey()

        assertNotNull(result)
        assertEquals(vaultKey, result)
    }

    @Test
    fun `unwrapWorkerKey reflects clear plus re-enroll cycle`() = runTest {
        val first = MasterKey(ByteArray(MasterKey.BYTES) { 1 })
        val second = MasterKey(ByteArray(MasterKey.BYTES) { 2 })
        val store = FakeMasterKeyStore(initialWorkerSlot = first)
        // Locked vault → no fallback masks the slot lifecycle under test.
        val provider = WorkerMasterKeyProvider(store, FakeMasterKeyVault())

        assertEquals(first, provider.unwrapWorkerKey())

        store.clearWorkerKey()
        assertNull(provider.unwrapWorkerKey())

        store.enrollWorkerKey(second)
        assertEquals(second, provider.unwrapWorkerKey())
    }
}
