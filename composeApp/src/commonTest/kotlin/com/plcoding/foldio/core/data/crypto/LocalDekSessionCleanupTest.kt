package com.plcoding.foldio.core.data.crypto

import com.plcoding.foldio.core.database.ExternalEditKeyEntity
import com.plcoding.foldio.core.domain.crypto.FakeLocalDekSealer
import com.plcoding.foldio.core.domain.crypto.LocalDekSealer
import com.plcoding.foldio.externaledit.data.FakeExternalEditKeyDao
import com.plcoding.foldio.sync.data.fakes.NoOpLogger
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LocalDekSessionCleanupTest {

    private val dao = FakeExternalEditKeyDao()

    @Test
    fun `session clear invalidates every localDek and drops the key rows`() = runTest {
        val sealer = FakeLocalDekSealer()
        val localDek = sealer.seal(ByteArray(32) { 7 })
        dao.upsert(ExternalEditKeyEntity("doc-1", "wrapped", localDek, createdAt = 0L))
        assertNotNull(sealer.open(localDek))

        LocalDekSessionCleanup(sealer, dao, NoOpLogger).onSessionCleared()

        assertNull(sealer.open(localDek))
        assertTrue(dao.rows.isEmpty())
    }

    @Test
    fun `a throwing sealer clear still drops the rows and never aborts logout`() = runTest {
        dao.upsert(ExternalEditKeyEntity("doc-1", "wrapped", "local", createdAt = 0L))

        LocalDekSessionCleanup(ThrowingClearSealer(), dao, NoOpLogger).onSessionCleared()

        assertTrue(dao.rows.isEmpty())
    }
}

/** Keystore hiccup stand-in: [clear] throws like an Android `ProviderException`. */
internal class ThrowingClearSealer : LocalDekSealer {
    var clearCallCount: Int = 0
        private set

    override suspend fun seal(dek: ByteArray): String = error("unused")
    override suspend fun open(localDek: String): ByteArray? = null
    override suspend fun clear() {
        clearCallCount++
        throw IllegalStateException("keystore unavailable")
    }
}
