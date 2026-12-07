package com.plcoding.foldio.core.domain.crypto

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.security.KeyStore
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/** ADR-038 §3 against the real AndroidKeyStore (StrongBox, else TEE). */
@OptIn(ExperimentalEncodingApi::class)
@RunWith(AndroidJUnit4::class)
class LocalDekSealerInstrumentedTest {

    private val dispatchers = object : DispatcherProvider {
        override val main = Dispatchers.Main
        override val default = Dispatchers.Default
        override val io = Dispatchers.IO
    }

    private fun newSealer(): AndroidLocalDekSealer = AndroidLocalDekSealer(dispatchers)

    @Before
    fun setup() = runTest { newSealer().clear() }

    @After
    fun teardown() = runTest { newSealer().clear() }

    @Test
    fun seal_then_open_returns_same_dek() = runTest {
        val dek = generateDek()
        val sealer = newSealer()

        val opened = sealer.open(sealer.seal(dek))

        assertNotNull(opened)
        assertArrayEquals(dek, opened)
    }

    @Test
    fun open_after_cold_start_returns_same_dek() = runTest {
        val dek = generateDek()

        val localDek = newSealer().seal(dek)
        // A new instance stands in for a process restart: only the Keystore alias survives.
        val opened = newSealer().open(localDek)

        assertNotNull(opened)
        assertArrayEquals(dek, opened)
    }

    @Test
    fun clear_then_open_returns_null_and_deletes_alias() = runTest {
        val sealer = newSealer()
        val localDek = sealer.seal(generateDek())

        sealer.clear()

        assertNull(sealer.open(localDek))
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        assertFalse("sealing key alias survived clear()", ks.containsAlias("foldio_local_dek_key"))
    }

    @Test
    fun tampered_byte_returns_null() = runTest {
        val sealer = newSealer()
        val wire = Base64.decode(sealer.seal(generateDek()))
        wire[wire.size - 1] = (wire[wire.size - 1].toInt() xor 0x01).toByte()

        assertNull(sealer.open(Base64.encode(wire)))
    }

    @Test
    fun malformed_local_dek_returns_null() = runTest {
        val sealer = newSealer()
        sealer.seal(generateDek())

        assertNull(sealer.open("not base64!!"))
        assertNull(sealer.open(Base64.encode(ByteArray(4))))
    }
}
