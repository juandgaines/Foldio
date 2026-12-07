package com.plcoding.foldio.upload.data

import com.plcoding.foldio.core.data.transfer.NoOpTransferNotifier
import com.plcoding.foldio.core.database.PendingUploadEntity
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
        uploadTransfer = transfer,
        chunkRequestFactory = factory,
        handoffCoordinator = coordinator,
        notifier = NoOpTransferNotifier,
        // Real WifiOnlySyncGate over a fake SyncPreferences, driven by [wifiAllowed] (#145).
        wifiOnlySyncGate = fakeWifiOnlySyncGate(wifiAllowed),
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
    fun `finalize runs with no worker key anywhere - engine needs no key`() = runTest(dispatcher) {
        // ADR-038: the engine has no key collaborator; the last chunk finalizes unconditionally
        // (replaces the old "worker key absent -> defer finalize" behaviour).
        val dao = InMemoryPendingUploadDao(); val temp = FakeTempCipherStore()
        val repo = FakeUploadRepository()
        val id = seed(dao, temp, chunkCount = 1)
        val engine = engine(dao, temp, repo = repo)

        engine.enqueueUpload(id)
        engine.onChunkCompleted(id, 0, httpStatus = 201)

        assertEquals(listOf(id), repo.resumeUploadCalls)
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
    @Test
    fun `a foreground resume during a live chain is a no-op - single-flight - no duplicate chunk enqueue`() = runTest(dispatcher) {
        val dao = InMemoryPendingUploadDao(); val temp = FakeTempCipherStore()
        val transfer = RecordingUploadTransfer()
        val id = seed(dao, temp, chunkCount = 4)
        val engine = engine(dao, temp, transfer = transfer)

        // First foreground: reserves the chain + enqueues chunk 0 (task in flight, slot held).
        engine.resumeInterrupted()
        // A second foreground (rapid background/foreground toggle) while chunk 0's task is still in
        // flight — this is the bug reproduction: pre-fix it started a 2nd chain at chunk 0. It must be
        // a NO-OP now (single-flight slot still reserved, no onChunkCompleted delivered yet).
        engine.resumeInterrupted()
        engine.resumeInterrupted()

        assertEquals(listOf(0), transfer.created.map { it.chunkIndex }) // exactly ONE chunk-0 task
    }

    @Test
    fun `interleaved foreground resumes never duplicate a chunk - each index enqueued exactly once`() = runTest(dispatcher) {
        val dao = InMemoryPendingUploadDao(); val temp = FakeTempCipherStore()
        val transfer = RecordingUploadTransfer(); val repo = FakeUploadRepository()
        val id = seed(dao, temp, chunkCount = 4)
        val engine = engine(dao, temp, transfer = transfer, repo = repo)

        // Mirrors the device log: user taps upload, then repeatedly backgrounds/foregrounds (each
        // scenePhase=.active fires resumeInterrupted) while the delegate-driven chain marches.
        engine.enqueueUpload(id)                          // chain: chunk 0
        engine.resumeInterrupted()                        // SKIPPED (chain active)
        engine.onChunkCompleted(id, 0, httpStatus = 200)  // -> chunk 1
        engine.resumeInterrupted()                        // SKIPPED
        engine.onChunkCompleted(id, 1, httpStatus = 200)  // -> chunk 2
        engine.resumeInterrupted()                        // SKIPPED
        engine.onChunkCompleted(id, 2, httpStatus = 200)  // -> chunk 3
        engine.onChunkCompleted(id, 3, httpStatus = 201)  // last -> finalize (releases the slot)

        // No index enqueued twice despite the interleaved resumes.
        assertEquals(listOf(0, 1, 2, 3), transfer.created.map { it.chunkIndex })
        assertEquals(listOf(id), repo.resumeUploadCalls)  // finalized exactly once
    }

    @Test
    fun `a fresh resume restarts one chain after the previous chain stalled on a transport failure`() = runTest(dispatcher) {
        val dao = InMemoryPendingUploadDao(); val temp = FakeTempCipherStore()
        val transfer = RecordingUploadTransfer()
        val id = seed(dao, temp, chunkCount = 3)
        val engine = engine(dao, temp, transfer = transfer)

        engine.enqueueUpload(id)                                              // chunk 0
        engine.onChunkFailed(id, 0, httpStatus = null, recoverable = true)    // transport error -> slot released
        // Cold-relaunch / next foreground: no in-memory chain remains, so exactly one chain restarts.
        engine.resumeInterrupted()

        assertEquals(listOf(0, 0), transfer.created.map { it.chunkIndex })    // re-sent chunk 0, single chain
    }

    @Test
    fun `cold-relaunch delegate continuation reserves the chain so a concurrent resume is a no-op`() = runTest(dispatcher) {
        val dao = InMemoryPendingUploadDao(); val temp = FakeTempCipherStore()
        val transfer = RecordingUploadTransfer()
        val id = seed(dao, temp, chunkCount = 3) // lastSuccessfulChunk = -1, IN_FLIGHT
        // FRESH engine, as if Koin just rebuilt it after a jetsam kill: activeChains starts EMPTY and NO
        // enqueueUpload/resumeInterrupted has reserved a chain. The URLSession delegate delivers chunk 0's
        // completion straight to this fresh instance (the ADR-035 cold-background-relaunch path).
        val engine = engine(dao, temp, transfer = transfer)

        engine.onChunkCompleted(id, 0, httpStatus = 200) // delegate-driven: advance cursor, enqueue chunk 1
        // A foreground return (scenePhase=.active) fires resumeInterrupted while chunk 1's task is in flight.
        // Pre-fix: onChunkCompleted never reserved, so activeChains was empty -> this started a SECOND chain
        // and re-enqueued chunk 1 (the exact double-chain / duplicate-PUT the single-flight guard prevents).
        // Post-fix: onChunkCompleted reserved the chain, so this is a NO-OP.
        engine.resumeInterrupted()

        assertEquals(listOf(1), transfer.created.map { it.chunkIndex }) // chunk 1 enqueued EXACTLY once
        assertEquals(0, dao.rows[id]!!.lastSuccessfulChunk)             // cursor advanced once, no second chain
    }

    @Test
    fun `a duplicate 409 reconciles the cursor forward instead of stalling IN_FLIGHT`() = runTest(dispatcher) {
        val dao = InMemoryPendingUploadDao(); val temp = FakeTempCipherStore()
        val transfer = RecordingUploadTransfer()
        val id = seed(dao, temp, chunkCount = 3)
        val engine = engine(dao, temp, transfer = transfer)

        engine.enqueueUpload(id)                          // chunk 0
        engine.onChunkCompleted(id, 0, httpStatus = 409)  // server already has chunk 0 -> advance, enqueue 1

        assertEquals(listOf(0, 1), transfer.created.map { it.chunkIndex }) // did NOT stall at chunk 0
        assertEquals(0, dao.rows[id]!!.lastSuccessfulChunk)                // cursor reconciled forward
    }

}
