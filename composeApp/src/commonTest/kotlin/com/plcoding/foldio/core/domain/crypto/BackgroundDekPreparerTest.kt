package com.plcoding.foldio.core.domain.crypto

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** ADR-038 §4: the preparer hands background jobs a DEK in both envelopes, never the master key. */
class BackgroundDekPreparerTest {

    private val cipher = defaultChunkCipher()
    private val masterKey = MasterKey(ByteArray(MasterKey.BYTES) { (it + 1).toByte() })
    private val vault = InMemoryMasterKeyVault()
    private val sealer = FakeLocalDekSealer(cipher)
    private val preparer = BackgroundDekPreparer(vault, sealer, cipher)

    @Test
    fun `prepareNew with a locked vault returns null`() = runTest {
        assertNull(preparer.prepareNew())
    }

    @Test
    fun `prepareExisting with a locked vault returns null`() = runTest {
        val wrapped = wrapDek(generateDek(), masterKey.copyBytes(), cipher)

        assertNull(preparer.prepareExisting(wrapped))
    }

    @Test
    fun `prepareExisting seals the same DEK the wrappedDek holds`() = runTest {
        vault.set(masterKey)
        val dek = generateDek()
        val wrapped = wrapDek(dek, masterKey.copyBytes(), cipher)

        val prepared = assertNotNull(preparer.prepareExisting(wrapped))

        assertEquals(wrapped, prepared.wrappedDek)
        val opened = assertNotNull(sealer.open(prepared.localDek))
        assertContentEquals(unwrapDek(prepared.wrappedDek, masterKey.copyBytes(), cipher), opened)
        assertContentEquals(dek, opened)
    }

    @Test
    fun `prepareNew envelopes agree on one fresh DEK`() = runTest {
        vault.set(masterKey)

        val prepared = assertNotNull(preparer.prepareNew())

        val opened = assertNotNull(sealer.open(prepared.localDek))
        assertEquals(DEK_BYTES, opened.size)
        assertContentEquals(unwrapDek(prepared.wrappedDek, masterKey.copyBytes(), cipher), opened)
    }

    @Test
    fun `prepareNew drops the result when logout clears the vault mid-seal`() = runTest {
        vault.set(masterKey)
        val racing = BackgroundDekPreparer(vault, LogoutDuringSealSealer(sealer, vault), cipher)

        assertNull(racing.prepareNew())
    }

    @Test
    fun `prepareExisting drops the result when logout clears the vault mid-seal`() = runTest {
        vault.set(masterKey)
        val wrapped = wrapDek(generateDek(), masterKey.copyBytes(), cipher)
        val racing = BackgroundDekPreparer(vault, LogoutDuringSealSealer(sealer, vault), cipher)

        assertNull(racing.prepareExisting(wrapped))
    }
}

/** Simulates a logout landing while the platform seal is in flight. */
private class LogoutDuringSealSealer(
    private val delegate: LocalDekSealer,
    private val vault: MasterKeyVault,
) : LocalDekSealer by delegate {
    override suspend fun seal(dek: ByteArray): String = delegate.seal(dek).also { vault.clear() }
}
