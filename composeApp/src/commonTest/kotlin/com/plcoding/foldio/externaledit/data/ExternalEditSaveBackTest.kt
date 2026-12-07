package com.plcoding.foldio.externaledit.data

import com.plcoding.foldio.core.database.ExternalEditKeyDao
import com.plcoding.foldio.core.database.ExternalEditKeyEntity
import com.plcoding.foldio.core.domain.crypto.BackgroundDekPreparer
import com.plcoding.foldio.core.domain.crypto.FakeLocalDekSealer
import com.plcoding.foldio.core.domain.crypto.InMemoryMasterKeyVault
import com.plcoding.foldio.core.domain.crypto.LocalDekSealer
import com.plcoding.foldio.core.domain.crypto.MasterKey
import com.plcoding.foldio.core.domain.crypto.defaultChunkCipher
import com.plcoding.foldio.core.domain.crypto.unwrapDek
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.filemanagement.presentation.browser.FakeUploadRepository
import com.plcoding.foldio.sync.data.fakes.NoOpLogger
import com.plcoding.foldio.upload.domain.InMemorySourceFile
import com.plcoding.foldio.upload.domain.SourceFile
import com.plcoding.foldio.upload.domain.UploadError
import com.plcoding.foldio.upload.domain.UploadRepository
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * ADR-038 §4 save-back key lifecycle: prepared once per edit session in the foreground,
 * opened by the Worker with no master key, and a missing/dead key keeps the edit temp
 * (ADR-026 §6 — an edit is never lost).
 */
class ExternalEditSaveBackTest {

    private val cipher = defaultChunkCipher()
    private val masterKey = MasterKey(ByteArray(MasterKey.BYTES) { (it + 3).toByte() })
    private val vault = InMemoryMasterKeyVault().apply { set(masterKey) }
    private val sealer = FakeLocalDekSealer(cipher)
    private val dao = FakeExternalEditKeyDao()
    private val keyStore = ExternalEditKeyStore(
        dao = dao,
        preparer = BackgroundDekPreparer(vault, sealer, cipher),
        sealer = sealer,
        logger = NoOpLogger,
    )
    private val uploads = RecordingSaveBackUploads()
    private val saveBack = ExternalEditSaveBack(keyStore, uploads)
    private val source = InMemorySourceFile("edit".encodeToByteArray(), displayName = "e.txt", mimeType = "text/plain")

    private suspend fun runSaveBack() = saveBack.upload(
        docId = DOC,
        source = source,
        parentId = "parent",
        baseVersionId = "base-v",
        existingFileId = DOC,
    )

    @Test
    fun `ensureKey inserts one key whose localDek and wrappedDek hold the same DEK`() = runTest {
        assertTrue(keyStore.ensureKey(DOC))

        val row = assertNotNull(dao.rows[DOC])
        val sealed = assertNotNull(sealer.open(row.localDek))
        assertContentEquals(unwrapDek(row.wrappedDek, masterKey.copyBytes(), cipher), sealed)
    }

    @Test
    fun `ensureKey keeps the existing key so every save in a session shares it`() = runTest {
        keyStore.ensureKey(DOC)
        val first = dao.rows.getValue(DOC)

        assertTrue(keyStore.ensureKey(DOC))

        assertEquals(first, dao.rows.getValue(DOC))
    }

    @Test
    fun `ensureKey with a locked vault inserts nothing`() = runTest {
        vault.clear()

        assertFalse(keyStore.ensureKey(DOC))

        assertNull(dao.rows[DOC])
    }

    @Test
    fun `save-back uploads under the session DEK and zeroes it afterwards`() = runTest {
        keyStore.ensureKey(DOC)
        val row = dao.rows.getValue(DOC)

        val outcome = runSaveBack()

        assertEquals(SaveBackOutcome.Enqueued("upload-1"), outcome)
        assertFalse(outcome.keepsTemp)
        assertFalse(outcome.retries)
        val call = uploads.calls.single()
        assertEquals(row.wrappedDek, call.wrappedDek)
        assertContentEquals(unwrapDek(row.wrappedDek, masterKey.copyBytes(), cipher), call.dekAtCall)
        assertTrue(call.dekRef.all { it == 0.toByte() }, "the opened DEK must be zeroed")
    }

    @Test
    fun `save-back never needs the vault`() = runTest {
        keyStore.ensureKey(DOC)
        vault.clear()

        assertIs<SaveBackOutcome.Enqueued>(runSaveBack())
    }

    @Test
    fun `missing key keeps the temp and retries without uploading`() = runTest {
        val outcome = runSaveBack()

        assertEquals(SaveBackOutcome.KeyUnavailable, outcome)
        assertTrue(outcome.keepsTemp)
        assertTrue(outcome.retries, "a FAILED work would let the next open overwrite the edit")
        assertTrue(uploads.calls.isEmpty())
    }

    @Test
    fun `dead key after sealer clear keeps the temp and the next open replaces the row`() = runTest {
        keyStore.ensureKey(DOC)
        val deadRow = dao.rows.getValue(DOC)
        sealer.clear()

        val outcome = runSaveBack()

        assertEquals(SaveBackOutcome.KeyUnavailable, outcome)
        assertTrue(outcome.keepsTemp)
        assertTrue(outcome.retries)
        assertTrue(keyStore.ensureKey(DOC))
        val fresh = dao.rows.getValue(DOC)
        assertTrue(fresh != deadRow, "ensureKey must replace a row that no longer opens")
        assertNotNull(sealer.open(fresh.localDek))
    }

    @Test
    fun `a transient open failure keeps the key row so the retry uploads under it`() = runTest {
        val flakySealer = FlakyOpenSealer(sealer)
        val flakyStore = ExternalEditKeyStore(
            dao = dao,
            preparer = BackgroundDekPreparer(vault, sealer, cipher),
            sealer = flakySealer,
            logger = NoOpLogger,
        )
        val flakySaveBack = ExternalEditSaveBack(flakyStore, uploads)
        flakyStore.ensureKey(DOC)
        val row = dao.rows.getValue(DOC)
        flakySealer.failNextOpen = true

        val first = flakySaveBack.upload(DOC, source, "parent", "base-v", DOC)
        val retry = flakySaveBack.upload(DOC, source, "parent", "base-v", DOC)

        assertEquals(SaveBackOutcome.KeyUnavailable, first)
        assertEquals(row, dao.rows[DOC], "a transient Keystore failure must not destroy the key")
        assertIs<SaveBackOutcome.Enqueued>(retry)
        assertEquals(row.wrappedDek, uploads.calls.single().wrappedDek)
    }

    @Test
    fun `ensureKey keeps a row that still opens`() = runTest {
        keyStore.ensureKey(DOC)
        val row = dao.rows.getValue(DOC)
        vault.clear()

        assertTrue(keyStore.ensureKey(DOC), "a live key needs no vault")
        assertEquals(row, dao.rows.getValue(DOC))
    }

    @Test
    fun `network failure keeps the temp for a retry`() = runTest {
        keyStore.ensureKey(DOC)
        uploads.next = Result.Failure(UploadError.Network(DataError.Remote.NO_INTERNET))

        val outcome = runSaveBack()

        assertEquals(SaveBackOutcome.Transient, outcome)
        assertTrue(outcome.keepsTemp)
        assertTrue(outcome.retries)
    }

    @Test
    fun `terminal upload failure releases the temp`() = runTest {
        keyStore.ensureKey(DOC)
        uploads.next = Result.Failure(UploadError.VaultLocked)

        val outcome = runSaveBack()

        assertEquals(SaveBackOutcome.Terminal(UploadError.VaultLocked), outcome)
        assertFalse(outcome.keepsTemp)
        assertFalse(outcome.retries)
    }

    @Test
    fun `discardKey deletes the row`() = runTest {
        keyStore.ensureKey(DOC)

        saveBack.discardKey(DOC)

        assertNull(dao.rows[DOC])
    }

    @Test
    fun `clearAll drops every key`() = runTest {
        keyStore.ensureKey(DOC)
        keyStore.ensureKey("doc-2")

        keyStore.clearAll()

        assertTrue(dao.rows.isEmpty())
    }

    private companion object {
        const val DOC = "doc-1"
    }
}

/** Fails one [open] like a transient Keystore hiccup, then delegates. */
private class FlakyOpenSealer(private val delegate: LocalDekSealer) : LocalDekSealer by delegate {
    var failNextOpen = false

    override suspend fun open(localDek: String): ByteArray? {
        if (failNextOpen) {
            failNextOpen = false
            return null
        }
        return delegate.open(localDek)
    }
}

internal class FakeExternalEditKeyDao : ExternalEditKeyDao {
    val rows = mutableMapOf<String, ExternalEditKeyEntity>()
    override suspend fun upsert(entity: ExternalEditKeyEntity) { rows[entity.docId] = entity }
    override suspend fun get(docId: String): ExternalEditKeyEntity? = rows[docId]
    override suspend fun delete(docId: String) { rows.remove(docId) }
    override suspend fun clearAll() = rows.clear()
}

private class RecordingSaveBackUploads(
    base: UploadRepository = FakeUploadRepository(),
) : UploadRepository by base {
    class Call(val dekRef: ByteArray, val dekAtCall: ByteArray, val wrappedDek: String)

    val calls = mutableListOf<Call>()
    var next: Result<String, UploadError> = Result.Success("upload-1")

    override suspend fun uploadExternalEdit(
        source: SourceFile,
        parentId: String?,
        baseVersionId: String,
        existingFileId: String,
        dek: ByteArray,
        wrappedDek: String,
    ): Result<String, UploadError> {
        calls += Call(dekRef = dek, dekAtCall = dek.copyOf(), wrappedDek = wrappedDek)
        return next
    }
}
