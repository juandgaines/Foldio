package com.plcoding.foldio.upload.data

import com.plcoding.foldio.core.data.transfer.NoOpTransferNotifier
import com.plcoding.foldio.core.database.PendingUploadEntity
import com.plcoding.foldio.core.domain.crypto.MasterKey
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.core.logging.NoOpFoldioLogger
import com.plcoding.foldio.core.test.TestDispatcherProvider
import com.plcoding.foldio.upload.domain.UploadError
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Unit coverage for the PR4a [IosUploadEngine] ordered-chunk URLSession state machine, driven through
 * fakes for every side-effecting seam so no NSURLSession / POSIX runtime is required. Asserts:
 * fromFile task per chunk, strict sequential ordering, resume-from-lastSuccessfulChunk, no-bearer
 * defer, and finalize hand-off / error-code persistence.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class IosUploadEngineTest {

    private val dispatcher = UnconfinedTestDispatcher()

    private fun engine(
        dao: InMemoryPendingUploadDao,
        temp: FakeTempCipherStore,
        transfer: RecordingUploadTransfer = RecordingUploadTransfer(),
        repo: FakeUploadRepository = FakeUploadRepository(),
        factory: StubChunkRequestFactory = StubChunkRequestFactory(),
        coordinator: RecordingHandoffCoordinator = RecordingHandoffCoordinator(),
        scope: CoroutineScope = CoroutineScope(dispatcher),
        dispatchers: TestDispatcherProvider = TestDispatcherProvider(dispatcher),
        wifiAllowed: Boolean = true,
    ) = IosUploadEngine(
        pendingUploadDao = dao,
        tempCipherStore = temp,
        uploadRepository = repo,
        unwrapWorkerKey = { MasterKey(ByteArray(32)) },
        uploadTransfer = transfer,
        chunkRequestFactory = factory,
        handoffCoordinator = coordinator,
        notifier = NoOpTransferNotifier,
        isSyncAllowed = { wifiAllowed },
        applicationScope = scope,
        dispatchers = dispatchers,
        logger = NoOpFoldioLogger,
    )

    private fun seed(dao: InMemoryPendingUploadDao, temp: FakeTempCipherStore, chunkCount: Int, lastOk: Int = -1): String {
        val id = "up1"
        val row = pendingRow(id, chunkCount = chunkCount, lastSuccessfulChunk = lastOk)
        dao.rows[id] = row
        temp.seedEnvelope(row.temporaryCipherFilePath, envelopeFor(chunkCount))
        return id
    }

    @Test
    fun `enqueue starts chunk 0 as a fromFile task carrying the chunk index`() = runTest(dispatcher) {
        val dao = InMemoryPendingUploadDao(); val temp = FakeTempCipherStore()
        val transfer = RecordingUploadTransfer(nextTaskId = 5L)
        val id = seed(dao, temp, chunkCount = 3)
        engine(dao, temp, transfer = transfer).enqueueUpload(id)

        assertEquals(1, transfer.created.size)
        assertEquals(0, transfer.created[0].chunkIndex)
        assertTrue(transfer.created[0].fromFilePath.contains(".chunk0")) // fromFile task, per-chunk file
        assertEquals(listOf(5L), transfer.resumed)
    }

    @Test
    fun `chunks upload strictly in order - one after each delegate success - then finalize`() = runTest(dispatcher) {
        val dao = InMemoryPendingUploadDao(); val temp = FakeTempCipherStore()
        val transfer = RecordingUploadTransfer(); val repo = FakeUploadRepository()
        val id = seed(dao, temp, chunkCount = 3)
        val engine = engine(dao, temp, transfer = transfer, repo = repo)

        engine.enqueueUpload(id)                         // → chunk 0
        engine.onChunkCompleted(id, 0, httpStatus = 200) // → chunk 1
        engine.onChunkCompleted(id, 1, httpStatus = 200) // → chunk 2
        assertTrue(repo.resumeUploadCalls.isEmpty())     // not finalized before the last chunk
        engine.onChunkCompleted(id, 2, httpStatus = 201) // last → finalize

        assertEquals(listOf(0, 1, 2), transfer.created.map { it.chunkIndex }) // strict order
        assertEquals(listOf(id), repo.resumeUploadCalls)                      // finalize hand-off
        assertEquals(2, dao.rows[id]!!.lastSuccessfulChunk)                   // durable cursor advanced
    }

    @Test
    fun `enqueue resumes from lastSuccessfulChunk plus one`() = runTest(dispatcher) {
        val dao = InMemoryPendingUploadDao(); val temp = FakeTempCipherStore()
        val transfer = RecordingUploadTransfer()
        val id = seed(dao, temp, chunkCount = 5, lastOk = 1) // server accepted 0,1 → resume at 2
        engine(dao, temp, transfer = transfer).enqueueUpload(id)

        assertEquals(listOf(2), transfer.created.map { it.chunkIndex })
    }

    @Test
    fun `401 leaves the row IN_FLIGHT and does not advance or enqueue the next chunk`() = runTest(dispatcher) {
        val dao = InMemoryPendingUploadDao(); val temp = FakeTempCipherStore()
        val transfer = RecordingUploadTransfer(); val repo = FakeUploadRepository()
        val id = seed(dao, temp, chunkCount = 3)
        val engine = engine(dao, temp, transfer = transfer, repo = repo)

        engine.enqueueUpload(id)
        engine.onChunkCompleted(id, 0, httpStatus = 401)

        assertEquals(1, transfer.created.size)                 // chunk 1 NOT enqueued
        assertEquals(-1, dao.rows[id]!!.lastSuccessfulChunk)   // cursor NOT advanced
        assertTrue(repo.resumeUploadCalls.isEmpty())           // not finalized
        assertEquals(PendingUploadEntity.STATUS_IN_FLIGHT, dao.rows[id]!!.status)
    }

    @Test
    fun `no access token defers the chunk and enqueues nothing`() = runTest(dispatcher) {
        val dao = InMemoryPendingUploadDao(); val temp = FakeTempCipherStore()
        val transfer = RecordingUploadTransfer()
        val id = seed(dao, temp, chunkCount = 2)
        engine(dao, temp, transfer = transfer, factory = StubChunkRequestFactory(token = null)).enqueueUpload(id)

        assertTrue(transfer.created.isEmpty())
        assertEquals(-1, dao.rows[id]!!.lastSuccessfulChunk)
    }

    @Test
    fun `resume re-enqueues from lastSuccessfulChunk plus one after refreshing the token`() = runTest(dispatcher) {
        val dao = InMemoryPendingUploadDao(); val temp = FakeTempCipherStore()
        val transfer = RecordingUploadTransfer(); val factory = StubChunkRequestFactory()
        val id = seed(dao, temp, chunkCount = 5, lastOk = 1) // server accepted 0,1 → resume at 2
        engine(dao, temp, transfer = transfer, factory = factory).resumeInterrupted()

        assertEquals(1, factory.refreshCount) // §2.5 foreground token refresh first
        assertEquals(listOf(2), transfer.created.map { it.chunkIndex })
    }

    @Test
    fun `foreground resume after a 401 refreshes the token and re-sends the same chunk`() = runTest(dispatcher) {
        val dao = InMemoryPendingUploadDao(); val temp = FakeTempCipherStore()
        val transfer = RecordingUploadTransfer(); val factory = StubChunkRequestFactory()
        val id = seed(dao, temp, chunkCount = 3)
        val engine = engine(dao, temp, transfer = transfer, factory = factory)

        engine.enqueueUpload(id)
        engine.onChunkCompleted(id, 0, httpStatus = 401)
        engine.resumeInterrupted() // next foreground pass

        assertEquals(1, factory.refreshCount)
        assertEquals(listOf(0, 0), transfer.created.map { it.chunkIndex }) // re-sent chunk 0
    }

    @Test
    fun `finalize failure persists the mapped error code on the surviving row`() = runTest(dispatcher) {
        val dao = InMemoryPendingUploadDao(); val temp = FakeTempCipherStore()
        val repo = FakeUploadRepository().apply { nextResumeResult = Result.Failure(UploadError.SessionExpired) }
        val id = seed(dao, temp, chunkCount = 1)
        val engine = engine(dao, temp, repo = repo)

        engine.enqueueUpload(id)                         // single chunk → chunk 0
        engine.onChunkCompleted(id, 0, httpStatus = 200) // last → finalize (fails)

        assertEquals(listOf(id), repo.resumeUploadCalls)
        assertNotNull(dao.rows[id]!!.lastErrorCode) // durable Failed reason for the feed
    }

    @Test
    fun `wifi-only metered defers the start and enqueues nothing`() = runTest(dispatcher) {
        val dao = InMemoryPendingUploadDao(); val temp = FakeTempCipherStore()
        val transfer = RecordingUploadTransfer()
        val id = seed(dao, temp, chunkCount = 2)
        engine(dao, temp, transfer = transfer, wifiAllowed = false).enqueueUpload(id)

        assertTrue(transfer.created.isEmpty())
        assertNull(dao.rows[id]!!.lastErrorCode) // nothing lost — row untouched
    }

    @Test
    fun `next chunk is handed off before background events finish - no re-suspend race`() = runTest {
        // StandardTestDispatcher shares the runTest scheduler so the onChunkCompleted enqueue coroutine is
        // QUEUED (not run) until we advance — modelling a suspended app that hasn't yet handed N+1 off.
        val standard = StandardTestDispatcher(testScheduler)
        val dao = InMemoryPendingUploadDao(); val temp = FakeTempCipherStore()
        val transfer = RecordingUploadTransfer(); val coordinator = RecordingHandoffCoordinator()
        val id = seed(dao, temp, chunkCount = 3)
        val engine = engine(
            dao, temp,
            transfer = transfer,
            coordinator = coordinator,
            scope = CoroutineScope(standard),
            dispatchers = TestDispatcherProvider(standard),
        )

        // Deliver chunk 0's completion. The background-execution assertion is taken SYNCHRONOUSLY on the
        // delegate thread; the actual next-chunk enqueue is still queued.
        engine.onChunkCompleted(id, 0, httpStatus = 200)
        assertEquals(1, coordinator.beginCount)
        assertTrue(transfer.created.isEmpty()) // N+1 not handed to nsurlsessiond yet

        // iOS: "all queued events delivered" (app about to re-suspend). This MUST be deferred — releasing
        // the completion handler now is exactly the bug that stalled the upload until the next foreground.
        var finished = false
        engine.onBackgroundEventsFinished { finished = true }
        assertFalse(finished)

        // Let the enqueue run: chunk 1 is created + resumed, the handoff ends, and ONLY THEN is the
        // completion handler released — so finishEvents can never precede the N+1 handoff.
        testScheduler.advanceUntilIdle()
        assertEquals(listOf(1), transfer.created.map { it.chunkIndex })
        assertTrue(finished)
        assertEquals(1, coordinator.endCount)
    }
}
