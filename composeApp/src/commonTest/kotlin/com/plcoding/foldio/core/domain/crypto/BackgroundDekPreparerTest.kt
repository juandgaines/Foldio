package com.plcoding.foldio.core.domain.crypto

import kotlinx.coroutines.test.runTest
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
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
}

/** Seals under a fixed in-memory AES key; [clear] drops it, so later opens return null. */
@OptIn(ExperimentalEncodingApi::class)
private class FakeLocalDekSealer(private val cipher: ChunkCipher) : LocalDekSealer {
    private var deviceKey: ByteArray? = null

    override suspend fun seal(dek: ByteArray): String {
        val key = deviceKey ?: secureRandomBytes(32).also { deviceKey = it }
        val nonce = secureRandomBytes(ChunkCipher.NONCE_BYTES)
        return Base64.encode(cipher.seal(key, nonce, ByteArray(0), dek).toWireBytes())
    }

    override suspend fun open(localDek: String): ByteArray? {
        val key = deviceKey ?: return null
        val wire = Base64.decode(localDek)
        val nonceEnd = ChunkCipher.NONCE_BYTES
        val tagStart = wire.size - ChunkCipher.TAG_BYTES
        return try {
            cipher.open(
                key = key,
                nonce = wire.copyOfRange(0, nonceEnd),
                aad = ByteArray(0),
                ciphertext = wire.copyOfRange(nonceEnd, tagStart),
                tag = wire.copyOfRange(tagStart, wire.size),
            )
        } catch (e: AeadIntegrityException) {
            null
        }
    }

    override suspend fun clear() {
        deviceKey = null
    }
}
