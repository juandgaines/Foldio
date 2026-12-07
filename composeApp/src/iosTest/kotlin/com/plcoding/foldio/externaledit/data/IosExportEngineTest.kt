package com.plcoding.foldio.externaledit.data

import com.plcoding.foldio.core.database.DownloadDao
import com.plcoding.foldio.core.database.DownloadEntity
import com.plcoding.foldio.core.database.ExportJobDao
import com.plcoding.foldio.core.database.ExportJobEntity
import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import com.plcoding.foldio.core.domain.crypto.BackgroundDekPreparer
import com.plcoding.foldio.core.domain.crypto.FakeLocalDekSealer
import com.plcoding.foldio.core.domain.crypto.FileDecryptor
import com.plcoding.foldio.core.domain.crypto.InMemoryMasterKeyVault
import com.plcoding.foldio.core.domain.crypto.MasterKey
import com.plcoding.foldio.core.domain.crypto.defaultChunkCipher
import com.plcoding.foldio.core.domain.crypto.generateDek
import com.plcoding.foldio.core.domain.crypto.wrapDek
import com.plcoding.foldio.core.domain.download.DownloadUrlInfo
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.core.logging.FoldioLogger
import com.plcoding.foldio.downloads.data.DownloadApiService
import com.plcoding.foldio.downloads.data.InMemoryDownloadDao
import com.plcoding.foldio.downloads.data.IosFileDownloadCacheStore
import com.plcoding.foldio.downloads.domain.DownloadCacheStore
import com.plcoding.foldio.downloads.domain.DownloadState
import com.plcoding.foldio.core.database.DownloadEntity as CacheRow
import com.plcoding.foldio.externaledit.domain.ExportJobState
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock

/**
 * Unit coverage for the #298 [IosExportEngine] durable-state-machine. Drives
 * the transitions through fakes for every side-effecting seam (URLSession
 * transfer, plaintext sink, notifications) + an in-memory ExportJobDao, so no
 * UIKit / NSURLSession / Keychain runtime is required.
 *
 * Note: [IosExportEngine] reads/writes Documents-backed cipher temps via raw
 * POSIX for the NETWORK path's staging only on the cache-hit branch; the
 * network path here is exercised up to "row persisted + transfer started",
 * which is the part that doesn't touch the filesystem.
 */
class IosExportEngineTest {

    private val key = MasterKey(ByteArray(MasterKey.BYTES) { 7 })
    private val cipher = defaultChunkCipher()
    private val vault = InMemoryMasterKeyVault().apply { set(key) }
    private val sealer = FakeLocalDekSealer(cipher)
    private val dek = generateDek()
    private val wrappedDek = wrapDek(dek.copyOf(), key.copyBytes(), cipher)

    @Test
    fun network_enqueue_persists_AWAITING_BYTES_and_starts_transfer() = runTest {
        val dao = FakeExportJobDao()
        val transfer = RecordingTransfer(nextTaskId = 42L)
        val engine = engine(
            exportJobDao = dao,
            apiService = StubApi(urlResult = Result.Success(urlInfo(wrappedDek))),
            transfer = transfer,
        )

        engine.enqueueExport("file-1", "v1", "doc.txt", "text/plain")

        assertEquals(1, transfer.startedUrls.size)
        assertEquals(1, dao.rows.size)
        val row = dao.rows.values.single()
        assertEquals(ExportJobState.AWAITING_BYTES.name, row.state)
        assertEquals(wrappedDek, row.wrappedDek)
        assertEquals(42L, row.urlSessionTaskId)
        assertContentEquals(dek, assertNotNull(sealer.open(row.localDek)))
    }

    @Test
    fun enqueue_with_locked_vault_throws_and_persists_nothing() = runTest {
        vault.clear()
        val dao = FakeExportJobDao()
        val transfer = RecordingTransfer()
        val engine = engine(
            exportJobDao = dao,
            apiService = StubApi(urlResult = Result.Success(urlInfo(wrappedDek))),
            transfer = transfer,
        )

        assertFailsWith<IllegalStateException> { engine.enqueueExport("file-1", "v1", "doc.txt", "text/plain") }

        assertTrue(dao.rows.isEmpty())
        assertTrue(transfer.startedUrls.isEmpty())
    }

    @Test
    fun cache_hit_seals_localDek_and_decrypts_with_it() = runTest {
        val fileId = "export-cachehit-${Clock.System.now().toEpochMilliseconds()}"
        val cacheStore = IosFileDownloadCacheStore(ImmediateDispatchers)
        cacheStore.write(fileId, "v1", ByteArray(16) { 9 })
        val downloadDao = InMemoryDownloadDao().apply {
            upsert(cacheRow(fileId = fileId, versionId = "v1", wrappedDek = wrappedDek))
        }
        val dao = FakeExportJobDao()
        val decryptor = RecordingDekDecryptor()
        val notifier = RecordingNotifier()
        val engine = engine(
            exportJobDao = dao,
            downloadDao = downloadDao,
            downloadCacheStore = cacheStore,
            fileDecryptor = decryptor,
            notifier = notifier,
        )

        try {
            engine.enqueueExport(fileId, "v1", "doc.txt", "text/plain")
        } finally {
            cacheStore.delete(fileId, "v1")
        }

        val row = dao.rows.values.single()
        assertEquals(ExportJobState.DONE.name, row.state)
        assertEquals("", row.localDek, "localDek is dropped once the job ends")
        assertContentEquals(dek, decryptor.seenDek)
        assertTrue(decryptor.passedDek!!.all { it == 0.toByte() }, "engine must zero the opened DEK")
        assertEquals(1, notifier.completions.size)
    }

    @Test
    fun network_enqueue_with_url_failure_does_not_persist_or_transfer() = runTest {
        val dao = FakeExportJobDao()
        val transfer = RecordingTransfer()
        val engine = engine(
            exportJobDao = dao,
            apiService = StubApi(urlResult = Result.Failure(DataError.Remote.NOT_FOUND)),
            transfer = transfer,
        )

        engine.enqueueExport("file-1", "v1", "doc.txt", "text/plain")

        assertTrue(dao.rows.isEmpty())
        assertTrue(transfer.startedUrls.isEmpty())
    }

    @Test
    fun decrypt_with_unopenable_localDek_and_protected_data_available_marks_FAILED() = runTest {
        val dao = FakeExportJobDao()
        dao.upsert(awaitingDecryptRow(jobId = "j1", cipherPath = "/tmp/none.bin").copy(localDek = deadLocalDek()))
        val sink = RecordingSink()
        val notifier = RecordingNotifier()
        val engine = engine(exportJobDao = dao, sink = sink, notifier = notifier, protectedDataAvailable = true)

        engine.decryptAndFinish("j1")

        val row = dao.byJobId("j1")!!
        assertEquals(ExportJobState.FAILED.name, row.state)
        assertEquals("LOCAL_DEK_UNAVAILABLE", row.errorReason)
        assertTrue(sink.writes.isEmpty())
        assertEquals(1, notifier.failures.size)
    }

    @Test
    fun decrypt_with_unopenable_localDek_before_first_unlock_keeps_row_AWAITING_DECRYPT() = runTest {
        val dao = FakeExportJobDao()
        dao.upsert(awaitingDecryptRow(jobId = "j1", cipherPath = "/tmp/none.bin").copy(localDek = deadLocalDek()))
        val sink = RecordingSink()
        val notifier = RecordingNotifier()
        val engine = engine(exportJobDao = dao, sink = sink, notifier = notifier, protectedDataAvailable = false)

        // The key guard returns before any file read, so the bogus cipherPath is never touched.
        engine.decryptAndFinish("j1")

        assertEquals(ExportJobState.AWAITING_DECRYPT.name, dao.byJobId("j1")!!.state)
        assertTrue(sink.writes.isEmpty())
        assertTrue(notifier.failures.isEmpty())
    }

    @Test
    fun decrypt_of_pre_upgrade_row_without_localDek_marks_FAILED() = runTest {
        val dao = FakeExportJobDao()
        dao.upsert(awaitingDecryptRow(jobId = "j1", cipherPath = "/tmp/none.bin").copy(localDek = ""))
        val notifier = RecordingNotifier()
        val engine = engine(exportJobDao = dao, notifier = notifier, protectedDataAvailable = false)

        engine.decryptAndFinish("j1")

        val row = dao.byJobId("j1")!!
        assertEquals(ExportJobState.FAILED.name, row.state)
        assertEquals("LOCAL_DEK_UNAVAILABLE", row.errorReason)
        assertEquals(1, notifier.failures.size)
    }

    @Test
    fun decrypt_marks_FAILED_when_cipher_temp_missing() = runTest {
        val dao = FakeExportJobDao()
        dao.upsert(
            awaitingDecryptRow(jobId = "j2", cipherPath = "/tmp/does-not-exist-${Clock.System.now().toEpochMilliseconds()}.bin")
                .copy(localDek = sealer.seal(dek.copyOf())),
        )
        val notifier = RecordingNotifier()
        val engine = engine(exportJobDao = dao, notifier = notifier)

        engine.decryptAndFinish("j2")

        assertEquals(ExportJobState.FAILED.name, dao.byJobId("j2")!!.state)
        assertEquals("MISSING_CIPHER", dao.byJobId("j2")!!.errorReason)
        assertEquals(1, notifier.failures.size)
    }

    @Test
    fun decrypt_noop_when_row_not_awaiting_decrypt() = runTest {
        val dao = FakeExportJobDao()
        dao.upsert(awaitingDecryptRow(jobId = "j3", cipherPath = "/tmp/x.bin").copy(state = ExportJobState.DONE.name))
        val engine = engine(exportJobDao = dao)

        engine.decryptAndFinish("j3")

        assertEquals(ExportJobState.DONE.name, dao.byJobId("j3")!!.state)
    }

    @Test
    fun resume_reEnqueues_AWAITING_BYTES_rows_and_prunes_terminal() = runTest {
        val dao = FakeExportJobDao()
        dao.upsert(awaitingDecryptRow("done", "/tmp/x").copy(state = ExportJobState.DONE.name))
        dao.upsert(awaitingDecryptRow("failed", "/tmp/y").copy(state = ExportJobState.FAILED.name))
        dao.upsert(
            ExportJobEntity(
                jobId = "bytes", fileId = "f", versionId = "v", displayName = "d.txt",
                mimeType = "text/plain", wrappedDek = "old-dek", localDek = "sealed", urlSessionTaskId = -1L,
                cipherPath = null, state = ExportJobState.AWAITING_BYTES.name,
                createdAt = 1L, errorReason = null,
            ),
        )
        val transfer = RecordingTransfer(nextTaskId = 99L)
        val engine = engine(
            exportJobDao = dao,
            apiService = StubApi(urlResult = Result.Success(urlInfo("fresh-dek"))),
            transfer = transfer,
        )

        engine.resumeInterrupted()

        // Terminal rows pruned, AWAITING_BYTES re-enqueued with a fresh task id + dek.
        assertNull(dao.byJobId("done"))
        assertNull(dao.byJobId("failed"))
        val bytes = dao.byJobId("bytes")!!
        assertEquals(99L, bytes.urlSessionTaskId)
        assertEquals("fresh-dek", bytes.wrappedDek)
        assertEquals(1, transfer.startedUrls.size)
    }

    @Test
    fun resume_skips_AWAITING_BYTES_row_whose_task_is_still_live() = runTest {
        // A normally-backgrounded export: AWAITING_BYTES with a task nsurlsessiond is still
        // running. Foreground return must NOT restart it (the #298 regression).
        val dao = FakeExportJobDao()
        dao.upsert(
            ExportJobEntity(
                jobId = "live", fileId = "f", versionId = "v", displayName = "d.txt",
                mimeType = "text/plain", wrappedDek = "dek", localDek = "sealed", urlSessionTaskId = 77L,
                cipherPath = null, state = ExportJobState.AWAITING_BYTES.name,
                createdAt = 1L, errorReason = null,
            ),
        )
        val transfer = RecordingTransfer(nextTaskId = 88L, active = setOf(77L))
        val engine = engine(
            exportJobDao = dao,
            apiService = StubApi(urlResult = Result.Success(urlInfo("fresh-dek"))),
            transfer = transfer,
        )

        engine.resumeInterrupted()

        // No new download started; the row is left untouched to finish on its own.
        assertTrue(transfer.startedUrls.isEmpty())
        val row = dao.byJobId("live")!!
        assertEquals(77L, row.urlSessionTaskId)
        assertEquals("dek", row.wrappedDek)
    }

    @Test
    fun resume_reEnqueues_AWAITING_BYTES_row_whose_task_is_gone() = runTest {
        // Force-quit killed nsurlsessiond → the task is NOT in the active set → restart it.
        val dao = FakeExportJobDao()
        dao.upsert(
            ExportJobEntity(
                jobId = "dead", fileId = "f", versionId = "v", displayName = "d.txt",
                mimeType = "text/plain", wrappedDek = "old-dek", localDek = "sealed", urlSessionTaskId = 77L,
                cipherPath = null, state = ExportJobState.AWAITING_BYTES.name,
                createdAt = 1L, errorReason = null,
            ),
        )
        val transfer = RecordingTransfer(nextTaskId = 88L, active = emptySet())
        val engine = engine(
            exportJobDao = dao,
            apiService = StubApi(urlResult = Result.Success(urlInfo("fresh-dek"))),
            transfer = transfer,
        )

        engine.resumeInterrupted()

        assertEquals(1, transfer.startedUrls.size)
        assertEquals(88L, dao.byJobId("dead")!!.urlSessionTaskId)
    }

    @Test
    fun onProgress_emits_fraction_to_running_progress_bus_and_posts_percent() = runTest {
        // The BGContinuedProcessingTask pill reads IosExportRunningProgressBus.active; onProgress must
        // publish the transfer's live fraction there (observer signal) AND post the notification %.
        val dao = FakeExportJobDao()
        dao.upsert(
            ExportJobEntity(
                jobId = "prog", fileId = "f", versionId = "v", displayName = "big.pdf",
                mimeType = "application/pdf", wrappedDek = "dek", localDek = "sealed", urlSessionTaskId = 55L,
                cipherPath = null, state = ExportJobState.AWAITING_BYTES.name,
                createdAt = 1L, errorReason = null,
            ),
        )
        val notifier = RecordingNotifier()
        val engine = engine(exportJobDao = dao, notifier = notifier)

        engine.onProgress(taskId = 55L, written = 50L, total = 100L)

        val snapshot = IosExportRunningProgressBus.active.value
        assertEquals("big.pdf", snapshot?.title)
        assertEquals(0.5f, snapshot?.fraction)
        assertEquals(listOf(50), notifier.progressPercents)

        // A terminal (bytes landed / failure) settles the pill's active signal for THIS job.
        IosExportRunningProgressBus.clear("prog")
        assertNull(IosExportRunningProgressBus.active.value)
    }

    @Test
    fun cancelAllTransfers_forwards_to_the_url_session() = runTest {
        // The pill's Cancel affordance routes here → cancel the underlying export URLSession transfer(s).
        val transfer = RecordingTransfer()
        val engine = engine(exportJobDao = FakeExportJobDao(), transfer = transfer)

        engine.cancelAllTransfers()

        assertEquals(1, transfer.cancelAllCount)
    }

    // ─── fakes + helpers ─────────────────────────────────────────────────────

    private fun engine(
        exportJobDao: ExportJobDao,
        downloadDao: DownloadDao = EmptyDownloadDao,
        downloadCacheStore: DownloadCacheStore = NullCacheStore,
        apiService: DownloadApiService = StubApi(),
        fileDecryptor: FileDecryptor = NeverCalledDecryptor,
        sink: ExportPlaintextSink = RecordingSink(),
        notifier: ExportNotifications = RecordingNotifier(),
        transfer: ExportTransfer = RecordingTransfer(),
        protectedDataAvailable: Boolean = true,
    ): IosExportEngine = IosExportEngine(
        exportJobDao = exportJobDao,
        downloadDao = downloadDao,
        downloadCacheStore = downloadCacheStore,
        apiService = apiService,
        fileDecryptor = fileDecryptor,
        dekPreparer = BackgroundDekPreparer(vault, sealer, cipher),
        sealer = sealer,
        protectedData = FixedProtectedData(protectedDataAvailable),
        downloadsFolderWriter = sink,
        notifier = notifier,
        urlSession = transfer,
        applicationScope = CoroutineScope(Dispatchers.Unconfined),
        dispatchers = ImmediateDispatchers,
        logger = NoopLogger,
    )

    private fun urlInfo(dek: String) = DownloadUrlInfo(
        url = "https://s3.example/$dek",
        expiresAt = Clock.System.now(),
        wrappedDek = dek,
        chunkSize = 1024,
        chunkCount = 1,
    )

    private fun awaitingDecryptRow(jobId: String, cipherPath: String) = ExportJobEntity(
        jobId = jobId, fileId = "f", versionId = "v", displayName = "doc.txt",
        mimeType = "text/plain", wrappedDek = "dek", localDek = "sealed", urlSessionTaskId = 1L,
        cipherPath = cipherPath, state = ExportJobState.AWAITING_DECRYPT.name,
        createdAt = 1L, errorReason = null,
    )

    /** A localDek sealed under a device key that has since been cleared (logout / key loss). */
    private suspend fun deadLocalDek(): String {
        val orphanSealer = FakeLocalDekSealer(cipher)
        return orphanSealer.seal(generateDek()).also { orphanSealer.clear() }
    }

    private fun cacheRow(fileId: String, versionId: String, wrappedDek: String) = CacheRow(
        downloadId = "d-$fileId",
        fileId = fileId,
        versionId = versionId,
        displayName = "doc.txt",
        state = DownloadState.COMPLETED.name,
        bytesDownloaded = 16L,
        totalBytes = 16L,
        localCiphertextPath = null,
        sizeBytes = 16L,
        createdAt = 1L,
        lastAccessedAt = null,
        errorReason = null,
        wrappedDek = wrappedDek,
    )

    private class FixedProtectedData(private val available: Boolean) : ProtectedDataAvailability {
        override suspend fun isAvailable(): Boolean = available
    }

    /** Captures the raw DEK the engine hands to the DEK overload and emits one plaintext chunk. */
    private class RecordingDekDecryptor : FileDecryptor {
        var seenDek: ByteArray? = null
        var passedDek: ByteArray? = null
        override suspend fun decrypt(fileId: String, versionId: String, wrappedDek: String, ciphertext: ByteArray): ByteArray =
            error("not expected")
        override suspend fun decrypt(fileId: String, versionId: String, wrappedDek: String, ciphertext: ByteArray, masterKey: MasterKey): ByteArray =
            error("not expected")
        override suspend fun decryptStream(
            fileId: String,
            versionId: String,
            wrappedDek: String,
            masterKey: MasterKey,
            cipherSize: Long,
            readFully: suspend (buf: ByteArray, len: Int) -> Unit,
            write: suspend (buf: ByteArray, len: Int) -> Unit,
        ): Unit = error("master-key overload must not be used (ADR-038)")
        override suspend fun decryptStream(
            fileId: String,
            versionId: String,
            dek: ByteArray,
            cipherSize: Long,
            readFully: suspend (buf: ByteArray, len: Int) -> Unit,
            write: suspend (buf: ByteArray, len: Int) -> Unit,
        ) {
            seenDek = dek.copyOf()
            passedDek = dek
            val plaintext = "hello".encodeToByteArray()
            write(plaintext, plaintext.size)
        }
    }

    private class FakeExportJobDao : ExportJobDao {
        val rows = mutableMapOf<String, ExportJobEntity>()
        override suspend fun upsert(entity: ExportJobEntity) { rows[entity.jobId] = entity }
        override suspend fun byJobId(jobId: String) = rows[jobId]
        override suspend fun byTaskId(taskId: Long) =
            rows.values.firstOrNull { it.urlSessionTaskId == taskId && it.urlSessionTaskId != -1L }
        override suspend fun pending() = rows.values
            .filter { it.state == ExportJobState.AWAITING_DECRYPT.name || it.state == ExportJobState.AWAITING_BYTES.name }
            .sortedBy { it.createdAt }
        override suspend fun delete(jobId: String) { rows.remove(jobId) }
        override suspend fun deleteTerminal() {
            rows.values.filter { it.state == ExportJobState.DONE.name || it.state == ExportJobState.FAILED.name }
                .forEach { rows.remove(it.jobId) }
        }
    }

    private class StubApi(
        private val urlResult: Result<DownloadUrlInfo, DataError> =
            Result.Failure(DataError.Remote.UNKNOWN),
    ) : DownloadApiService(httpClient = NoopHttpClient) {
        override suspend fun getDownloadUrl(fileId: String, versionId: String) = urlResult
        override suspend fun fetchCiphertext(url: String): Result<ByteArray, DataError> =
            Result.Failure(DataError.Remote.UNKNOWN)
    }

    private class RecordingTransfer(
        private val nextTaskId: Long = 1L,
        private val active: Set<Long> = emptySet(),
    ) : ExportTransfer {
        val startedUrls = mutableListOf<String>()
        var cancelAllCount = 0
            private set
        override suspend fun createDownload(url: String): Long {
            startedUrls += url
            return nextTaskId
        }
        override suspend fun resume(taskId: Long) {}
        override suspend fun activeTaskIds(): Set<Long> = active
        override suspend fun cancelAll() { cancelAllCount++ }
    }

    private class RecordingSink(private val nextResult: String? = "/Documents/Downloads/doc.txt") : ExportPlaintextSink {
        val writes = mutableListOf<String>()
        override suspend fun writeStreaming(
            displayName: String,
            produce: suspend (appender: suspend (buf: ByteArray, len: Int) -> Unit) -> Unit,
        ): String? {
            writes += displayName
            // Drive the producer so a decrypt failure still propagates as it
            // would against the real sink (the engine's catch maps it).
            produce { _, _ -> }
            return nextResult
        }
    }

    private class RecordingNotifier : ExportNotifications {
        val completions = mutableListOf<String>()
        val failures = mutableListOf<String>()
        val progressPercents = mutableListOf<Int>()
        override fun postProgress(jobId: String, displayName: String, percent: Int) { progressPercents += percent }
        override fun postCompletion(jobId: String, displayName: String) { completions += jobId }
        override fun postFailure(jobId: String, displayName: String) { failures += jobId }
    }

    private object EmptyDownloadDao : DownloadDao {
        override suspend fun upsert(entity: DownloadEntity) = Unit
        override fun observeAll(): Flow<List<DownloadEntity>> = flowOf(emptyList())
        override suspend fun byFileId(fileId: String): DownloadEntity? = null
        override suspend fun touchLastAccessed(fileId: String, timestamp: Long) = Unit
        override suspend fun completedSizeBytes(): Long = 0L
        override suspend fun updateDisplayNameIfPresent(fileId: String, displayName: String) = Unit
        override suspend fun delete(fileId: String) = Unit
    }

    private object NullCacheStore : DownloadCacheStore {
        override suspend fun write(fileId: String, versionId: String, envelope: ByteArray) = ""
        override suspend fun read(fileId: String, versionId: String): ByteArray? = null
        override suspend fun size(fileId: String, versionId: String): Long? = null
        override suspend fun delete(fileId: String, versionId: String) = Unit
        override suspend fun appendPartial(fileId: String, versionId: String, bytes: ByteArray) = Unit
        override suspend fun partialSize(fileId: String, versionId: String): Long = 0L
        override suspend fun promotePartial(fileId: String, versionId: String) = ""
        override suspend fun deletePartial(fileId: String, versionId: String) = Unit
    }

    private object NeverCalledDecryptor : FileDecryptor {
        override suspend fun decrypt(fileId: String, versionId: String, wrappedDek: String, ciphertext: ByteArray): ByteArray =
            error("not expected")
        override suspend fun decrypt(fileId: String, versionId: String, wrappedDek: String, ciphertext: ByteArray, masterKey: MasterKey): ByteArray =
            error("not expected")
        override suspend fun decryptStream(
            fileId: String,
            versionId: String,
            wrappedDek: String,
            masterKey: MasterKey,
            cipherSize: Long,
            readFully: suspend (buf: ByteArray, len: Int) -> Unit,
            write: suspend (buf: ByteArray, len: Int) -> Unit,
        ): Unit = error("not expected")
        override suspend fun decryptStream(
            fileId: String,
            versionId: String,
            dek: ByteArray,
            cipherSize: Long,
            readFully: suspend (buf: ByteArray, len: Int) -> Unit,
            write: suspend (buf: ByteArray, len: Int) -> Unit,
        ): Unit = error("not expected")
    }

    private object ImmediateDispatchers : DispatcherProvider {
        override val main get() = Dispatchers.Unconfined
        override val io get() = Dispatchers.Unconfined
        override val default get() = Dispatchers.Unconfined
    }

    private object NoopLogger : FoldioLogger {
        override fun debug(tag: String, message: String, throwable: Throwable?) = Unit
        override fun info(tag: String, message: String, throwable: Throwable?) = Unit
        override fun warn(tag: String, message: String, throwable: Throwable?) = Unit
        override fun error(tag: String, message: String, throwable: Throwable?) = Unit
    }

    private companion object {
        // DownloadApiService requires an HttpClient ctor arg; the StubApi
        // overrides every call so the engine never touches the wire.
        val NoopHttpClient = HttpClient(MockEngine { respond("") })
    }
}
