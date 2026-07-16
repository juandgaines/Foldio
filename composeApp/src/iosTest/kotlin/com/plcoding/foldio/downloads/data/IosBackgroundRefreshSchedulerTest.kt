package com.plcoding.foldio.downloads.data

import com.plcoding.foldio.core.database.DownloadDao
import com.plcoding.foldio.core.database.RefreshBudgetDao
import com.plcoding.foldio.core.database.RefreshBudgetEntity
import com.plcoding.foldio.core.database.RefreshBudgetStatus
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.core.logging.NoOpFoldioLogger
import com.plcoding.foldio.core.test.TestDispatcherProvider
import com.plcoding.foldio.downloads.domain.DownloadRepository
import com.plcoding.foldio.downloads.domain.DownloadStatus
import com.plcoding.foldio.settings.data.FakePreferencesDataStore
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Clock

/**
 * Regression coverage for the issue-#199 follow-up: an SSE `ITEM_UPDATED` for a
 * pinned file must refresh IMMEDIATELY over URLSession while the app is
 * foregrounded (parity with the foreground Download), instead of only submitting
 * a `BGProcessingTask` and deferring to a background window.
 *
 * The real `BGTaskScheduler` is unavailable in the test host, so the scheduler's
 * BGTask submission is an injected `submitTaskRequest` seam and the foreground
 * check is an injected `isForeground` seam. The scheduler resolves its drain
 * collaborators (`DownloadRepository`, `RefreshBudgetDao`, `DownloadDao`,
 * `RefreshBandwidthStore`) via Koin `by inject()` — deliberately kept lazy to
 * break a `Scheduler ⇄ Repository/aligner` construction cycle — so each test
 * boots a tiny Koin graph of fakes.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class IosBackgroundRefreshSchedulerTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private val dispatchers = TestDispatcherProvider(dispatcher)

    private lateinit var budgetDao: RecordingRefreshBudgetDao
    private lateinit var downloadDao: InMemoryDownloadDao
    private lateinit var repo: GatedDownloadRepository
    private lateinit var bandwidthStore: RefreshBandwidthStore

    @BeforeTest
    fun setUp() {
        budgetDao = RecordingRefreshBudgetDao()
        downloadDao = InMemoryDownloadDao()
        repo = GatedDownloadRepository()
        bandwidthStore = RefreshBandwidthStore(FakePreferencesDataStore(), Clock.System)
        startKoin {
            modules(
                module {
                    single<DownloadRepository> { repo }
                    single<RefreshBudgetDao> { budgetDao }
                    single<DownloadDao> { downloadDao }
                    single { bandwidthStore }
                },
            )
        }
    }

    @AfterTest
    fun tearDown() = stopKoin()

    /** A recording BGTask-submission seam standing in for the real `BGTaskScheduler`. */
    private val submitArgs = mutableListOf<Double?>()
    private var submitReturns = true

    private fun scheduler(
        foreground: Boolean,
        onPassBoundary: suspend () -> Unit = {},
    ) = IosBackgroundRefreshScheduler(
        dispatchers = dispatchers,
        logger = NoOpFoldioLogger,
        isForeground = { foreground },
        submitTaskRequest = { earliest ->
            submitArgs += earliest
            submitReturns
        },
        onPassBoundary = onPassBoundary,
    )

    @Test
    fun `foreground enqueue drains immediately and does NOT submit a BGTask`() = runTest(dispatcher) {
        budgetDao.seedPending(FILE_ID, TARGET_VERSION)
        submitReturns = true // proves we still don't submit even when a submission WOULD succeed

        scheduler(foreground = true).enqueueRefresh(FILE_ID)
        advanceUntilIdle()

        // Refreshed now, over URLSession — no BGTask.
        assertEquals(listOf(FILE_ID to TARGET_VERSION), repo.refreshCalls)
        assertTrue(submitArgs.isEmpty(), "foreground path must not submit a BGTask")
        assertEquals(RefreshBudgetStatus.DONE.name, budgetDao.rows[FILE_ID]?.status)
    }

    @Test
    fun `background enqueue submits a BGTask and does NOT drain when accepted`() = runTest(dispatcher) {
        budgetDao.seedPending(FILE_ID, TARGET_VERSION)
        submitReturns = true // OS accepts the submission

        scheduler(foreground = false).enqueueRefresh(FILE_ID)
        advanceUntilIdle()

        assertEquals(listOf<Double?>(null), submitArgs, "background path submits exactly one immediate BGTask")
        assertTrue(repo.refreshCalls.isEmpty(), "accepted BGTask must not also drain in-process")
        assertEquals(0, budgetDao.pendingCallCount, "no foreground drain ⇒ no pending() snapshot")
    }

    @Test
    fun `background enqueue falls back to a drain when the BGTask submission is rejected`() =
        runTest(dispatcher) {
            budgetDao.seedPending(FILE_ID, TARGET_VERSION)
            submitReturns = false // OS rejects (e.g. Background App Refresh off)

            scheduler(foreground = false).enqueueRefresh(FILE_ID)
            advanceUntilIdle()

            assertEquals(listOf<Double?>(null), submitArgs)
            assertEquals(listOf(FILE_ID to TARGET_VERSION), repo.refreshCalls, "reject-fallback must drain")
        }

    @Test
    fun `single-flight — a concurrent foreground drain does not double-process a row`() =
        runTest(dispatcher) {
            // A cached row so the SUCCESS path tallies bandwidth (the double-count guard).
            downloadDao.rows[FILE_ID] = urlQueuedRow(FILE_ID, TARGET_VERSION).copy(sizeBytes = ROW_BYTES)
            budgetDao.seedPending(FILE_ID, TARGET_VERSION)

            val gate = CompletableDeferred<Unit>()
            repo.gate = gate
            val scheduler = scheduler(foreground = true)

            // Drain 1 starts and suspends mid-refresh (inside refreshDownload, on the gate).
            scheduler.enqueueRefresh(FILE_ID)
            assertEquals(1, repo.refreshCalls.size, "first drain reached refreshDownload")

            // Drain 2 arrives while drain 1 is still in-flight: it must NOT start a second
            // parallel loop over the same PENDING row — it folds into the running loop.
            scheduler.enqueueRefresh(FILE_ID)
            assertEquals(1, repo.refreshCalls.size, "concurrent drain must not re-process the row")

            // Let drain 1 finish; the coalesced re-scan then finds the row already DONE.
            gate.complete(Unit)
            advanceUntilIdle()

            assertEquals(1, repo.refreshCalls.size, "row refreshed exactly once across both triggers")
            assertEquals(RefreshBudgetStatus.DONE.name, budgetDao.rows[FILE_ID]?.status)
            assertEquals(ROW_BYTES, bandwidthStore.usedToday(), "bandwidth counted once, not doubled")
        }

    @Test
    fun `lost-wakeup — a trigger landing between the last pass and the release re-drains`() =
        runTest(dispatcher) {
            budgetDao.seedPending(FILE_ID, TARGET_VERSION)

            // One-shot: on the FIRST pass boundary (after fileA drained, before the exit
            // decision releases `draining`), a second SSE lands a NEW PENDING row + trigger.
            // draining is still true, so it folds in via rescan — the fixed exit decision must
            // observe that flag atomically and loop again to drain fileB, not strand it.
            var landed = false
            var sched: IosBackgroundRefreshScheduler? = null
            sched = scheduler(
                foreground = true,
                onPassBoundary = {
                    if (!landed) {
                        landed = true
                        budgetDao.seedPending(FILE_B, TARGET_VERSION_B)
                        sched!!.enqueueRefresh(FILE_B)
                    }
                },
            )

            sched.enqueueRefresh(FILE_ID)
            advanceUntilIdle()

            assertEquals(
                listOf(FILE_ID to TARGET_VERSION, FILE_B to TARGET_VERSION_B),
                repo.refreshCalls,
                "the row inserted in the pass→release window must still be drained",
            )
            assertEquals(RefreshBudgetStatus.DONE.name, budgetDao.rows[FILE_B]?.status)
        }

    @Test
    fun `double-start — a trigger racing the pass to release boundary folds in without a 2nd loop`() =
        runTest(dispatcher) {
            downloadDao.rows[FILE_ID] = urlQueuedRow(FILE_ID, TARGET_VERSION).copy(sizeBytes = ROW_BYTES)
            budgetDao.seedPending(FILE_ID, TARGET_VERSION)

            // Hold the drain at the pass→release boundary (fileA already drained + marked DONE,
            // `draining` still true) so a second trigger provably races the teardown.
            val boundaryGate = CompletableDeferred<Unit>()
            var gated = false
            val sched = scheduler(
                foreground = true,
                onPassBoundary = { if (!gated) { gated = true; boundaryGate.await() } },
            )

            sched.enqueueRefresh(FILE_ID)
            assertEquals(1, repo.refreshCalls.size, "first drain refreshed the row once")

            // Trigger 2 races the boundary while `draining` is still true → must fold in, NOT
            // start a second concurrent loop over the same row.
            sched.enqueueRefresh(FILE_ID)
            assertEquals(1, repo.refreshCalls.size, "boundary-racing trigger must not start a 2nd loop")

            boundaryGate.complete(Unit)
            advanceUntilIdle()

            // The coalesced re-scan finds the row already DONE → no re-refresh, bandwidth once.
            assertEquals(1, repo.refreshCalls.size, "row drained exactly once across both triggers")
            assertEquals(ROW_BYTES, bandwidthStore.usedToday(), "bandwidth counted once, not doubled")
            assertEquals(RefreshBudgetStatus.DONE.name, budgetDao.rows[FILE_ID]?.status)
        }

    private companion object {
        const val FILE_ID = "file-abc"
        const val TARGET_VERSION = "v-2"
        const val FILE_B = "file-def"
        const val TARGET_VERSION_B = "v-9"
        const val ROW_BYTES = 4_096L
    }
}

/** In-memory [RefreshBudgetDao]; records `pending()` invocations for the no-drain assertions. */
internal class RecordingRefreshBudgetDao : RefreshBudgetDao {
    val rows = mutableMapOf<String, RefreshBudgetEntity>()
    var pendingCallCount = 0
        private set

    fun seedPending(fileId: String, targetVersionId: String) {
        rows[fileId] = RefreshBudgetEntity(
            fileId = fileId,
            targetVersionId = targetVersionId,
            status = RefreshBudgetStatus.PENDING.name,
            lastRefreshAt = null,
            createdAt = 0L,
        )
    }

    override suspend fun upsert(entity: RefreshBudgetEntity) {
        rows[entity.fileId] = entity
    }

    override suspend fun pending(): List<RefreshBudgetEntity> {
        pendingCallCount++
        return rows.values.filter { it.status == RefreshBudgetStatus.PENDING.name }
    }

    override fun observePending(): Flow<List<RefreshBudgetEntity>> = flowOf(emptyList())

    override suspend fun byFileId(fileId: String): RefreshBudgetEntity? = rows[fileId]

    override suspend fun markDone(fileId: String, lastRefreshAt: Long) {
        rows[fileId]?.let {
            rows[fileId] = it.copy(status = RefreshBudgetStatus.DONE.name, lastRefreshAt = lastRefreshAt)
        }
    }

    override suspend fun delete(fileId: String) {
        rows.remove(fileId)
    }
}

/**
 * [DownloadRepository] that records `refreshDownload` calls and can suspend the
 * FIRST refresh on a [gate] so a test can hold one drain in-flight while it fires
 * a second trigger (the single-flight case).
 */
internal class GatedDownloadRepository : DownloadRepository {
    val refreshCalls = mutableListOf<Pair<String, String>>()
    var gate: CompletableDeferred<Unit>? = null
    var result: Result<Unit, DataError> = Result.Success(Unit)

    override fun observeDownloads(): Flow<List<DownloadStatus>> = flowOf(emptyList())
    override fun observeRefreshingFileIds(): Flow<Set<String>> = flowOf(emptySet())

    override suspend fun refreshDownload(fileId: String, newVersionId: String): Result<Unit, DataError> {
        refreshCalls += fileId to newVersionId
        gate?.await()
        return result
    }

    override suspend fun queueDownload(
        fileId: String,
        versionId: String,
        displayName: String,
        versionNumber: Int?,
    ): Result<Unit, DataError> = Result.Success(Unit)

    override suspend fun resumeDownload(fileId: String): Result<Unit, DataError> = Result.Success(Unit)
    override suspend fun pauseDownload(fileId: String): Result<Unit, DataError> = Result.Success(Unit)
    override suspend fun cancelDownload(fileId: String) = Unit
    override suspend fun evictDownload(fileId: String) = Unit
}
