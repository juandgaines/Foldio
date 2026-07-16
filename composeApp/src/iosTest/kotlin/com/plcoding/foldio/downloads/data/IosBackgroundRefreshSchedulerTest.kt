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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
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
 * The scheduler collaborates through named injected interfaces (no constructor
 * lambdas — maintainer review): the foreground check reads the shared
 * [AppLifecycleObserver] (here a [MutableStateFlow]-backed fake), and BGTask
 * submission goes through [BgRefreshTaskSubmitter] (a recording fake, since the
 * real `BGTaskScheduler` is unavailable in the test host). Its drain collaborators
 * (`DownloadRepository`, `RefreshBudgetDao`, `DownloadDao`, `RefreshBandwidthStore`)
 * resolve via Koin `by inject()` — deliberately kept lazy to break a
 * `Scheduler ⇄ Repository/aligner` construction cycle — so each test boots a tiny
 * Koin graph of fakes. The single reactive drain collector runs on an injected
 * application scope backed by the test dispatcher.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class IosBackgroundRefreshSchedulerTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private val dispatchers = TestDispatcherProvider(dispatcher)

    private lateinit var budgetDao: RecordingRefreshBudgetDao
    private lateinit var downloadDao: InMemoryDownloadDao
    private lateinit var repo: GatedDownloadRepository
    private lateinit var bandwidthStore: RefreshBandwidthStore

    // Long-lived scopes hosting each scheduler's drain collector; cancelled at teardown
    // so the `for (trigger in refreshTrigger)` loop doesn't outlive the test.
    private val appScopes = mutableListOf<CoroutineScope>()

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
    fun tearDown() {
        appScopes.forEach { it.cancel() }
        stopKoin()
    }

    private val submitter = RecordingSubmitter()

    private fun scheduler(foreground: Boolean): IosBackgroundRefreshScheduler {
        val appScope = CoroutineScope(dispatcher).also { appScopes += it }
        return IosBackgroundRefreshScheduler(
            dispatchers = dispatchers,
            logger = NoOpFoldioLogger,
            appLifecycleObserver = FakeAppLifecycleObserver(foreground),
            submitter = submitter,
            applicationScope = appScope,
        )
    }

    @Test
    fun `foreground enqueue drains immediately and does NOT submit a BGTask`() = runTest(dispatcher) {
        budgetDao.seedPending(FILE_ID, TARGET_VERSION)
        submitter.returns = true // proves we still don't submit even when a submission WOULD succeed

        scheduler(foreground = true).enqueueRefresh(FILE_ID)
        advanceUntilIdle()

        // Refreshed now, over URLSession — no BGTask.
        assertEquals(listOf(FILE_ID to TARGET_VERSION), repo.refreshCalls)
        assertTrue(submitter.submitArgs.isEmpty(), "foreground path must not submit a BGTask")
        assertEquals(RefreshBudgetStatus.DONE.name, budgetDao.rows[FILE_ID]?.status)
    }

    @Test
    fun `background enqueue submits a BGTask and does NOT drain when accepted`() = runTest(dispatcher) {
        budgetDao.seedPending(FILE_ID, TARGET_VERSION)
        submitter.returns = true // OS accepts the submission

        scheduler(foreground = false).enqueueRefresh(FILE_ID)
        advanceUntilIdle()

        assertEquals(listOf<Double?>(null), submitter.submitArgs, "background path submits exactly one immediate BGTask")
        assertTrue(repo.refreshCalls.isEmpty(), "accepted BGTask must not also drain in-process")
        assertEquals(0, budgetDao.pendingCallCount, "no foreground drain ⇒ no pending() snapshot")
    }

    @Test
    fun `background enqueue falls back to a drain when the BGTask submission is rejected`() =
        runTest(dispatcher) {
            budgetDao.seedPending(FILE_ID, TARGET_VERSION)
            submitter.returns = false // OS rejects (e.g. Background App Refresh off)

            scheduler(foreground = false).enqueueRefresh(FILE_ID)
            advanceUntilIdle()

            assertEquals(listOf<Double?>(null), submitter.submitArgs)
            assertEquals(listOf(FILE_ID to TARGET_VERSION), repo.refreshCalls, "reject-fallback must drain")
        }

    @Test
    fun `reactive coalescing — a trigger during a gated drain re-scans without double-processing`() =
        runTest(dispatcher) {
            // Row A cached so the SUCCESS path tallies bandwidth (the double-count guard).
            downloadDao.rows[FILE_ID] = urlQueuedRow(FILE_ID, TARGET_VERSION).copy(sizeBytes = ROW_BYTES)
            downloadDao.rows[FILE_B] = urlQueuedRow(FILE_B, TARGET_VERSION_B).copy(sizeBytes = ROW_BYTES)
            budgetDao.seedPending(FILE_ID, TARGET_VERSION)

            val gate = CompletableDeferred<Unit>()
            repo.gate = gate
            val scheduler = scheduler(foreground = true)

            // Drain pass 1 starts and suspends mid-refresh (inside refreshDownload, on the gate).
            scheduler.enqueueRefresh(FILE_ID)
            assertEquals(1, repo.refreshCalls.size, "first drain reached refreshDownload")

            // WHILE pass 1 is in-flight: a NEW pinned row lands and a second trigger fires. The
            // conflated channel latches it; the single collector must loop once more AFTER pass 1
            // and drain the row inserted mid-pass — and must NOT re-process the already-draining row.
            budgetDao.seedPending(FILE_B, TARGET_VERSION_B)
            scheduler.enqueueRefresh(FILE_B)
            assertEquals(1, repo.refreshCalls.size, "trigger during a drain must not start a 2nd concurrent pass")

            // Release pass 1; A finishes and is marked DONE, then the coalesced re-scan drains B.
            gate.complete(Unit)
            advanceUntilIdle()

            assertEquals(
                listOf(FILE_ID to TARGET_VERSION, FILE_B to TARGET_VERSION_B),
                repo.refreshCalls,
                "row A drained once; the row inserted mid-pass (B) drained afterwards — each exactly once",
            )
            assertEquals(RefreshBudgetStatus.DONE.name, budgetDao.rows[FILE_ID]?.status)
            assertEquals(RefreshBudgetStatus.DONE.name, budgetDao.rows[FILE_B]?.status)
            assertEquals(2 * ROW_BYTES, bandwidthStore.usedToday(), "each row counted once, neither doubled")
        }

    private companion object {
        const val FILE_ID = "file-abc"
        const val TARGET_VERSION = "v-2"
        const val FILE_B = "file-def"
        const val TARGET_VERSION_B = "v-9"
        const val ROW_BYTES = 4_096L
    }
}

/** Recording [BgRefreshTaskSubmitter] standing in for the real `BGTaskScheduler`. */
internal class RecordingSubmitter : BgRefreshTaskSubmitter {
    val submitArgs = mutableListOf<Double?>()
    var returns = true

    override fun submit(earliestBeginSeconds: Double?): Boolean {
        submitArgs += earliestBeginSeconds
        return returns
    }

    override fun cancel() = Unit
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
 * a second trigger (the reactive-coalescing case).
 */
internal class GatedDownloadRepository : DownloadRepository {
    val refreshCalls = mutableListOf<Pair<String, String>>()
    var gate: CompletableDeferred<Unit>? = null
    var result: Result<Unit, DataError> = Result.Success(Unit)

    override fun observeDownloads(): Flow<List<DownloadStatus>> = flowOf(emptyList())
    override fun observeRefreshingFileIds(): Flow<Set<String>> = flowOf(emptySet())

    override suspend fun refreshDownload(fileId: String, newVersionId: String): Result<Unit, DataError> {
        refreshCalls += fileId to newVersionId
        // Only the FIRST call gates — later re-scan passes must run to completion.
        val g = gate
        gate = null
        g?.await()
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
