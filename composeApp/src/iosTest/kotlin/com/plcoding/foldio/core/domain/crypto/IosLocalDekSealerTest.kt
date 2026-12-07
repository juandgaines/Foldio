package com.plcoding.foldio.core.domain.crypto

import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import com.plcoding.foldio.core.logging.FoldioLogger
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import platform.Security.SecKeyRef
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/**
 * ADR-038 §3: real ECIES seal/open over a software P-256 key. The key lives in memory
 * because a bare simulator test binary has no keychain entitlement to persist one.
 */
@OptIn(ExperimentalEncodingApi::class)
class IosLocalDekSealerTest {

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

    private val sealer = IosLocalDekSealer(InMemoryLocalDekKeyBackend(), dispatchers, logger)

    @Test
    fun `seal then open returns the same DEK`() = runTest {
        val dek = generateDek()

        val opened = sealer.open(sealer.seal(dek))

        assertNotNull(opened)
        assertContentEquals(dek, opened)
    }

    @Test
    fun `open after clear returns null`() = runTest {
        val localDek = sealer.seal(generateDek())

        sealer.clear()

        assertNull(sealer.open(localDek))
    }

    @Test
    fun `a sealer key created after clear cannot open older localDeks`() = runTest {
        val old = sealer.seal(generateDek())
        sealer.clear()
        sealer.seal(generateDek())

        assertNull(sealer.open(old))
    }

    @Test
    fun `open with a tampered byte returns null`() = runTest {
        val wire = Base64.decode(sealer.seal(generateDek()))
        wire[wire.size - 1] = (wire[wire.size - 1].toInt() xor 0x01).toByte()

        assertNull(sealer.open(Base64.encode(wire)))
    }

    @Test
    fun `open with malformed base64 returns null`() = runTest {
        sealer.seal(generateDek())

        assertNull(sealer.open("not base64!!"))
    }

    @Test
    fun `seal with a failing key lookup throws and never creates a key`() = runTest {
        val backend = FailingLookupBackend()
        val failing = IosLocalDekSealer(backend, dispatchers, logger)

        assertFailsWith<LocalDekSealException> { failing.seal(generateDek()) }

        assertEquals(0, backend.createCalls)
    }

    @Test
    fun `open with a failing key lookup returns null`() = runTest {
        val failing = IosLocalDekSealer(FailingLookupBackend(), dispatchers, logger)
        val localDek = sealer.seal(generateDek())

        assertNull(failing.open(localDek))
    }
}

/** Lookup fails with a non-"not found" status, e.g. a locked or broken Keychain. */
@OptIn(ExperimentalForeignApi::class)
private class FailingLookupBackend : LocalDekKeyBackend {
    var createCalls = 0

    override fun loadPrivateKey(): SecKeyRef? = throw LocalDekSealException("lookup failed (OSStatus=-25308)")

    override fun createPrivateKey(): SecKeyRef? {
        createCalls++
        return null
    }

    override fun deletePrivateKey() = Unit
}
