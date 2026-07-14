package com.plcoding.foldio.downloads.data

import com.plcoding.foldio.core.data.transfer.NoOpTransferNotifier
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.core.logging.NoOpFoldioLogger
import com.plcoding.foldio.downloads.domain.DownloadState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import com.plcoding.foldio.core.test.TestDispatcherProvider
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Unit coverage for the PR2 [IosDownloadEngine] URLSession state machine, driving the transitions
 * through fakes for every side-effecting seam (URLSession transfer, cache store) + an in-memory
 * DownloadDao, so no NSURLSession / filesystem runtime is required.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class IosDownloadEngineTest {

    private val dispatcher = UnconfinedTestDispatcher()

    private fun engine(
        dao: InMemoryDownloadDao,
        transfer: RecordingDownloadTransfer = RecordingDownloadTransfer(),
        cache: UrlDownloadCacheStore = UrlDownloadCacheStore(),
        api: StubDownloadApi = StubDownloadApi(),
        disk: UrlDiskSpaceProbe = UrlDiskSpaceProbe(),
    ) = IosDownloadEngine(
        downloadDao = dao,
        cacheStore = cache,
        apiService = api,
        diskSpaceProbe = disk,
        urlSession = transfer,
        notifier = NoOpTransferNotifier,
        applicationScope = CoroutineScope(dispatcher),
        dispatchers = TestDispatcherProvider(dispatcher),
        logger = NoOpFoldioLogger,
    )

    @Test
    fun `enqueue resolves URL then persists DOWNLOADING with dek and creates plus resumes a task`() =
        runTest(dispatcher) {
            val dao = InMemoryDownloadDao().apply { upsert(urlQueuedRow(FILE, VERSION)) }
            val transfer = RecordingDownloadTransfer(nextTaskId = 42L)
            val engine = engine(dao, transfer = transfer)

            engine.enqueueDownload(FILE, VERSION)

            // One task created on the presigned URL carrying (fileId, versionId), then resumed.
            assertEquals(1, transfer.created.size)
            assertEquals(FILE to VERSION, transfer.created[0].fileId to transfer.created[0].versionId)
            assertEquals(listOf(42L), transfer.resumed)
            val row = dao.byFileId(FILE)!!
            assertEquals(DownloadState.DOWNLOADING.name, row.state)
            assertEquals("dek", row.wrappedDek) // persisted BEFORE resume so a relaunch has it
        }

    @Test
    fun `enqueue with URL failure leaves the row QUEUED and starts no task`() =
        runTest(dispatcher) {
            val dao = InMemoryDownloadDao().apply { upsert(urlQueuedRow(FILE, VERSION)) }
            val transfer = RecordingDownloadTransfer()
            val engine = engine(
                dao,
                transfer = transfer,
                api = StubDownloadApi(urlResult = Result.Failure(DataError.Remote.NOT_FOUND)),
            )

            engine.enqueueDownload(FILE, VERSION)

            assertTrue(transfer.created.isEmpty())
            assertEquals(DownloadState.QUEUED.name, dao.byFileId(FILE)!!.state)
        }

    @Test
    fun `enqueue on an already-DOWNLOADING row does not create a second task`() = runTest(dispatcher) {
        val dao = InMemoryDownloadDao().apply {
            upsert(urlQueuedRow(FILE, VERSION).copy(state = DownloadState.DOWNLOADING.name))
        }
        val transfer = RecordingDownloadTransfer()
        val engine = engine(dao, transfer = transfer)

        engine.enqueueDownload(FILE, VERSION) // e.g. a re-tap self-heal from commonMain queueDownload

        assertTrue(transfer.created.isEmpty()) // CRIT-001 in-flight guard
    }

    @Test
    fun `enqueue marks FAILED when disk is full`() = runTest(dispatcher) {
        val dao = InMemoryDownloadDao().apply { upsert(urlQueuedRow(FILE, VERSION)) }
        val transfer = RecordingDownloadTransfer()
        val engine = engine(dao, transfer = transfer, disk = UrlDiskSpaceProbe(bytes = 0L))

        engine.enqueueDownload(FILE, VERSION)

        assertTrue(transfer.created.isEmpty())
        assertEquals(DownloadState.FAILED.name, dao.byFileId(FILE)!!.state)
        assertEquals("DISK_FULL", dao.byFileId(FILE)!!.errorReason)
    }

    @Test
    fun `onBytesLanded promotes the partial and writes COMPLETED`() = runTest(dispatcher) {
        val dao = InMemoryDownloadDao().apply {
            upsert(urlQueuedRow(FILE, VERSION).copy(state = DownloadState.DOWNLOADING.name, wrappedDek = "dek"))
        }
        val cache = UrlDownloadCacheStore(partial = 2048L)
        val engine = engine(dao, cache = cache)

        engine.onBytesLanded(FILE, VERSION)
        advanceUntilIdle()

        assertEquals(listOf(FILE to VERSION), cache.promoted)
        val row = dao.byFileId(FILE)!!
        assertEquals(DownloadState.COMPLETED.name, row.state)
        assertTrue(row.localCiphertextPath!!.startsWith("file:///download_cipher_cache/"))
        assertEquals("dek", row.wrappedDek) // carried from the DOWNLOADING row
    }

    @Test
    fun `recoverable transfer error leaves the row DOWNLOADING for the resume scan`() =
        runTest(dispatcher) {
            val dao = InMemoryDownloadDao().apply {
                upsert(urlQueuedRow(FILE, VERSION).copy(state = DownloadState.DOWNLOADING.name))
            }
            val engine = engine(dao)

            engine.onTransferError(FILE, recoverable = true, reason = "URLSESSION_-999")
            advanceUntilIdle()

            assertEquals(DownloadState.DOWNLOADING.name, dao.byFileId(FILE)!!.state)
        }

    @Test
    fun `non-recoverable transfer error marks the row FAILED`() = runTest(dispatcher) {
        val dao = InMemoryDownloadDao().apply {
            upsert(urlQueuedRow(FILE, VERSION).copy(state = DownloadState.DOWNLOADING.name))
        }
        val engine = engine(dao)

        engine.onTransferError(FILE, recoverable = false, reason = "MOVE_FAILED")
        advanceUntilIdle()

        assertEquals(DownloadState.FAILED.name, dao.byFileId(FILE)!!.state)
        assertEquals("MOVE_FAILED", dao.byFileId(FILE)!!.errorReason)
    }

    @Test
    fun `resumeInterrupted restarts a DOWNLOADING row with no resume-data and no live task`() =
        runTest(dispatcher) {
            val dao = InMemoryDownloadDao().apply {
                upsert(urlQueuedRow(FILE, VERSION).copy(state = DownloadState.DOWNLOADING.name))
            }
            val transfer = RecordingDownloadTransfer(nextTaskId = 5L) // no resumeDataFor
            val engine = engine(dao, transfer = transfer)

            engine.resumeInterrupted()

            assertTrue(transfer.resumedWithData.isEmpty())
            assertEquals(1, transfer.created.size) // fresh restart
        }

    @Test
    fun `resumeInterrupted resumes at offset when a resume-data blob exists`() = runTest(dispatcher) {
        val dao = InMemoryDownloadDao().apply {
            upsert(urlQueuedRow(FILE, VERSION).copy(state = DownloadState.DOWNLOADING.name))
        }
        val transfer = RecordingDownloadTransfer(nextTaskId = 9L, resumeDataFor = setOf(FILE))
        val engine = engine(dao, transfer = transfer)

        engine.resumeInterrupted()

        assertEquals(listOf(FILE), transfer.resumedWithData) // resumed at offset
        assertEquals(listOf(9L), transfer.resumed)
        assertTrue(transfer.created.isEmpty()) // NOT a fresh restart
    }

    @Test
    fun `resumeInterrupted skips a row a live task still carries`() = runTest(dispatcher) {
        val dao = InMemoryDownloadDao().apply {
            upsert(urlQueuedRow(FILE, VERSION).copy(state = DownloadState.DOWNLOADING.name))
        }
        val transfer = RecordingDownloadTransfer(active = setOf("$FILE|$VERSION"))
        val engine = engine(dao, transfer = transfer)

        engine.resumeInterrupted()

        assertTrue(transfer.created.isEmpty())
        assertTrue(transfer.resumedWithData.isEmpty()) // live task carries it — no double-start
    }

    @Test
    fun `onBytesLanded clears the resume-data blob on COMPLETED`() = runTest(dispatcher) {
        val dao = InMemoryDownloadDao().apply {
            upsert(urlQueuedRow(FILE, VERSION).copy(state = DownloadState.DOWNLOADING.name, wrappedDek = "dek"))
        }
        val transfer = RecordingDownloadTransfer()
        val engine = engine(dao, transfer = transfer, cache = UrlDownloadCacheStore(partial = 100L))

        engine.onBytesLanded(FILE, VERSION)
        advanceUntilIdle()

        assertEquals(listOf(FILE), transfer.clearedResumeData) // CRIT-001 — no stale blob left behind
    }

    @Test
    fun `non-recoverable error clears the resume-data blob`() = runTest(dispatcher) {
        val dao = InMemoryDownloadDao().apply {
            upsert(urlQueuedRow(FILE, VERSION).copy(state = DownloadState.DOWNLOADING.name))
        }
        val transfer = RecordingDownloadTransfer()
        val engine = engine(dao, transfer = transfer)

        engine.onTransferError(FILE, recoverable = false, reason = "HTTP_403")
        advanceUntilIdle()

        assertEquals(listOf(FILE), transfer.clearedResumeData)
    }

    @Test
    fun `concurrent resumeInterrupted calls do not double-start the same row`() = runTest(dispatcher) {
        val dao = InMemoryDownloadDao().apply {
            upsert(urlQueuedRow(FILE, VERSION).copy(state = DownloadState.DOWNLOADING.name))
        }
        // First scan resets DOWNLOADING->QUEUED then fresh-starts; the serialising resumeScanMutex
        // (CRIT-002) means the second scan runs AFTER and sees the row already re-driven (now started).
        val transfer = RecordingDownloadTransfer()
        val engine = engine(dao, transfer = transfer)

        engine.resumeInterrupted()
        engine.resumeInterrupted()

        assertEquals(1, transfer.created.size) // exactly one restart, not two
    }

    @Test
    fun `onProgress persists a first update then throttles a tiny delta`() = runTest(dispatcher) {
        val dao = InMemoryDownloadDao().apply {
            upsert(urlQueuedRow(FILE, VERSION).copy(state = DownloadState.DOWNLOADING.name, totalBytes = 100_000_000L))
        }
        val engine = engine(dao)
        val key = "$FILE|$VERSION"

        engine.onProgress(key, written = 8_000_000L, total = 100_000_000L) // > 4 MiB delta from 0 → persists
        advanceUntilIdle()
        assertEquals(8_000_000L, dao.byFileId(FILE)!!.bytesDownloaded)

        engine.onProgress(key, written = 8_100_000L, total = 100_000_000L) // < 4 MiB delta → throttled
        advanceUntilIdle()
        assertEquals(8_000_000L, dao.byFileId(FILE)!!.bytesDownloaded) // unchanged

        engine.onProgress(key, written = 5_000_000L, total = 100_000_000L) // backward → ignored
        advanceUntilIdle()
        assertEquals(8_000_000L, dao.byFileId(FILE)!!.bytesDownloaded) // never backward
    }

    private companion object {
        const val FILE = "11111111-1111-1111-1111-111111111111"
        const val VERSION = "22222222-2222-2222-2222-222222222222"
    }
}
