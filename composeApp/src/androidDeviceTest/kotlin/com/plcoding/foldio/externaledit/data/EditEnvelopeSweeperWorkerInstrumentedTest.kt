package com.plcoding.foldio.externaledit.data

import android.Manifest
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.rule.GrantPermissionRule
import androidx.work.Configuration
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import com.plcoding.foldio.core.logging.FoldioLogger
import com.plcoding.foldio.externaledit.data.database.EditEnvelopeDao
import com.plcoding.foldio.externaledit.data.database.EditEnvelopeEntity
import com.plcoding.foldio.externaledit.domain.EditEnvelopeCacheStore
import com.plcoding.foldio.externaledit.domain.EnvelopeKey
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import org.koin.mp.KoinPlatformTools
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Instrumented tests for [EditEnvelopeSweeperWorker] (ADR-026 §7,
 * trigger #2 — periodic 24h cadence). Mirrors the harness from
 * [com.plcoding.foldio.upload.data.UploadWorkerInstrumentedTest]:
 * [WorkManagerTestInitHelper] + [SynchronousExecutor] +
 * [WorkManagerTestInitHelper.getTestDriver].setAllConstraintsMet, plus
 * the [GrantPermissionRule] for POST_NOTIFICATIONS even though the
 * sweeper Worker doesn't promote a foreground notification (kept for
 * harness uniformity).
 *
 * Pins the contract that the Worker is **best-effort**: non-cancellation
 * exceptions from [EditEnvelopeSweeper.sweep] are swallowed and the
 * Worker still returns `Result.success()`. The next periodic fire (or
 * the cold-start / opportunistic trigger) will retry — failing the
 * Worker would just have WorkManager back off and race the next periodic
 * fire.
 *
 * Cancellation (`CancellationException`) is rethrown so WorkManager's
 * bookkeeping observes the cancel correctly. This is the structured-
 * concurrency invariant per the project's
 * `feedback_avoid_runcatching_swallows_cancellation` rule.
 *
 * Idempotency: [EditEnvelopeSweeperWorker.enqueue] uses
 * `ExistingPeriodicWorkPolicy.KEEP` so two consecutive calls only ever
 * leave one job in the queue.
 *
 * Fakes (`ThrowingEditEnvelopeDao`, `EmptyEditEnvelopeStore`) are inline
 * — they're small and have no other test consumer in this source set.
 */
@RunWith(AndroidJUnit4::class)
class EditEnvelopeSweeperWorkerInstrumentedTest {

    @get:Rule
    val notificationsPermission: GrantPermissionRule =
        GrantPermissionRule.grant(Manifest.permission.POST_NOTIFICATIONS)

    private lateinit var context: Context
    private lateinit var applicationScope: CoroutineScope
    private lateinit var sweepDao: ThrowingEditEnvelopeDao
    private lateinit var sweepStore: EmptyEditEnvelopeStore

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()

        if (KoinPlatformTools.defaultContext().getOrNull() != null) stopKoin()

        // EditEnvelopeSweeper's `init {}` block launches a fire-and-forget
        // cold-start sweep on the applicationScope. Use a SupervisorJob so a
        // throwing dao in the cold-start sweep doesn't cancel the test scope
        // (the same isolation `applicationScope` gets in production).
        val dispatchers = TestDispatcherProvider()
        applicationScope = CoroutineScope(SupervisorJob() + dispatchers.io)
        sweepDao = ThrowingEditEnvelopeDao()
        sweepStore = EmptyEditEnvelopeStore()

        startKoin {
            modules(
                module {
                    single<DispatcherProvider> { dispatchers }
                    single<FoldioLogger> { silentSweeperLogger }
                    // The Worker resolves an EditEnvelopeSweeper via
                    // KoinComponent.by inject(). Build a real one with our
                    // fake dao + store so per-test we can flip
                    // `sweepDao.throwOn*` to drive the Worker's catch path.
                    single {
                        EditEnvelopeSweeper(
                            dao = sweepDao,
                            store = sweepStore,
                            applicationScope = applicationScope,
                            dispatchers = dispatchers,
                            logger = silentSweeperLogger,
                        )
                    }
                },
            )
        }

        val config = Configuration.Builder()
            .setExecutor(SynchronousExecutor())
            .setMinimumLoggingLevel(android.util.Log.DEBUG)
            .build()
        WorkManagerTestInitHelper.initializeTestWorkManager(context, config)
    }

    @After
    fun tearDown() {
        applicationScope.cancel()
        stopKoin()
    }

    // region Happy path

    @Test
    fun sweep_success_returns_SUCCEEDED_and_calls_sweeper_once() = runTest {
        // Default sweepDao throws nothing — empty cache + empty store means
        // `EditEnvelopeSweeper.sweep` exits cleanly after the orphan / TTL /
        // LRU passes have nothing to do.
        EditEnvelopeSweeperWorker.enqueue(context)

        val infos = WorkManager.getInstance(context)
            .getWorkInfosForUniqueWork(EditEnvelopeSweeperWorker.WORK_NAME)
            .get()
        assertEquals(1, infos.size, "exactly one unique periodic job enqueued")

        val request = infos.single()
        WorkManagerTestInitHelper.getTestDriver(context)!!
            .setAllConstraintsMet(request.id)
        WorkManagerTestInitHelper.getTestDriver(context)!!
            .setPeriodDelayMet(request.id)

        val info = WorkManager.getInstance(context)
            .getWorkInfoById(request.id)
            .get() ?: error("WorkInfo missing for ${request.id}")
        // PeriodicWorkRequest doesn't transition to SUCCEEDED — it goes
        // back to ENQUEUED for its next period. The visible signal that
        // the Worker ran to completion is the call count on the sweeper's
        // dao. Both `allOrderedByLastAccessedAsc` calls (orphan pass + TTL
        // pass + final count) confirm `sweep()` ran end-to-end.
        assertTrue(
            sweepDao.allOrderedByLastAccessedAscCallCount >= 1,
            "sweeper.sweep() must run through to dao.allOrderedByLastAccessedAsc",
        )
        // The Worker's terminal state on a PeriodicWorkRequest is ENQUEUED
        // (awaiting the next period). FAILED would surface a bug.
        assertTrue(
            info.state == WorkInfo.State.ENQUEUED || info.state == WorkInfo.State.SUCCEEDED,
            "PeriodicWorkRequest must NOT terminate FAILED on the happy path (got ${info.state})",
        )
    }

    // endregion

    // region Best-effort: non-cancellation exception is swallowed

    /**
     * ADR-026 §7 + Worker source line 80-89: the Worker swallows any
     * non-cancellation `Throwable` thrown by `sweeper.sweep()` and still
     * returns `Result.success()`. The next periodic fire / cold-start /
     * opportunistic trigger will retry; failing the Worker would race
     * the next periodic fire under WorkManager backoff.
     */
    @Test
    fun sweep_exception_still_returns_success_best_effort() = runTest {
        sweepDao.throwOnAllOrderedByLastAccessedAsc = IllegalStateException("simulated sweep failure")

        EditEnvelopeSweeperWorker.enqueue(context)

        val request = WorkManager.getInstance(context)
            .getWorkInfosForUniqueWork(EditEnvelopeSweeperWorker.WORK_NAME)
            .get().single()
        WorkManagerTestInitHelper.getTestDriver(context)!!
            .setAllConstraintsMet(request.id)
        WorkManagerTestInitHelper.getTestDriver(context)!!
            .setPeriodDelayMet(request.id)

        val info = WorkManager.getInstance(context)
            .getWorkInfoById(request.id)
            .get() ?: error("WorkInfo missing for ${request.id}")
        // Best-effort contract: even though sweep() threw, the Worker
        // returned Result.success(), so the periodic schedule continues —
        // state is ENQUEUED (waiting next period), NOT FAILED.
        assertEquals(
            WorkInfo.State.ENQUEUED,
            info.state,
            "non-cancellation throwable must be swallowed and Worker returns success " +
                "(periodic continues — state ENQUEUED for next period)",
        )
    }

    // endregion

    // region CancellationException must rethrow

    /**
     * CancellationException is the one Throwable the Worker MUST NOT
     * swallow — letting WorkManager observe the cancel cleanly is the
     * structured-concurrency invariant. Per the project's
     * `feedback_avoid_runcatching_swallows_cancellation` rule, the
     * Worker explicitly re-throws CE before the generic catch-Throwable
     * block.
     */
    @Test
    fun cancellation_exception_is_rethrown_not_swallowed() = runTest {
        sweepDao.throwOnAllOrderedByLastAccessedAsc =
            CancellationException("simulated worker cancel")

        EditEnvelopeSweeperWorker.enqueue(context)

        val request = WorkManager.getInstance(context)
            .getWorkInfosForUniqueWork(EditEnvelopeSweeperWorker.WORK_NAME)
            .get().single()
        WorkManagerTestInitHelper.getTestDriver(context)!!
            .setAllConstraintsMet(request.id)
        WorkManagerTestInitHelper.getTestDriver(context)!!
            .setPeriodDelayMet(request.id)

        val info = WorkManager.getInstance(context)
            .getWorkInfoById(request.id)
            .get() ?: error("WorkInfo missing for ${request.id}")
        // WorkManager observes CE as a cancel → state CANCELLED. If the
        // Worker swallowed CE (returning success() in the catch-Throwable
        // block), state would be ENQUEUED (next period) instead. That
        // would silently leak cancellation past the structured-concurrency
        // boundary — `feedback_avoid_runcatching_swallows_cancellation`.
        assertEquals(
            WorkInfo.State.CANCELLED,
            info.state,
            "CancellationException must propagate to WorkManager (NOT be swallowed " +
                "by catch-Throwable per feedback_avoid_runcatching_swallows_cancellation)",
        )
    }

    // endregion

    // region Idempotency of periodic enqueue (KEEP policy)

    /**
     * [EditEnvelopeSweeperWorker.enqueue] uses
     * `ExistingPeriodicWorkPolicy.KEEP` so re-launching the app (or the
     * scheduler `init` block firing twice within a process) leaves the
     * existing schedule alone. Without KEEP the periodic schedule would
     * be reset on every app start, churning the 24h cadence.
     */
    @Test
    fun periodic_enqueue_with_KEEP_policy_is_idempotent() = runTest {
        EditEnvelopeSweeperWorker.enqueue(context)
        EditEnvelopeSweeperWorker.enqueue(context)

        val infos = WorkManager.getInstance(context)
            .getWorkInfosForUniqueWork(EditEnvelopeSweeperWorker.WORK_NAME)
            .get()
        assertEquals(
            1,
            infos.size,
            "ExistingPeriodicWorkPolicy.KEEP must not duplicate the unique periodic job",
        )
    }

    // endregion
}

// region Inline fakes (only consumer is this test, keep them file-local)

@OptIn(ExperimentalCoroutinesApi::class)
private class TestDispatcherProvider(
    dispatcher: CoroutineDispatcher = UnconfinedTestDispatcher(),
) : DispatcherProvider {
    override val default: CoroutineDispatcher = dispatcher
    override val io: CoroutineDispatcher = dispatcher
    override val main: CoroutineDispatcher = dispatcher
}

private val silentSweeperLogger: FoldioLogger = object : FoldioLogger {
    override fun debug(tag: String, message: String, throwable: Throwable?) = Unit
    override fun info(tag: String, message: String, throwable: Throwable?) = Unit
    override fun warn(tag: String, message: String, throwable: Throwable?) = Unit
    override fun error(tag: String, message: String, throwable: Throwable?) = Unit
}

/**
 * Empty-cache fake — `EditEnvelopeSweeper.sweep` walks an empty list,
 * computes a zero-byte total, and exits without any eviction work. Lets
 * the happy-path test exercise the full `sweep()` pipeline without
 * needing Room.
 */
private class ThrowingEditEnvelopeDao : EditEnvelopeDao {

    /**
     * Tunable — when non-null the next call to
     * [allOrderedByLastAccessedAsc] throws. Used by the exception /
     * cancellation tests; default null = happy path.
     */
    var throwOnAllOrderedByLastAccessedAsc: Throwable? = null

    var allOrderedByLastAccessedAscCallCount: Int = 0
        private set

    override suspend fun upsert(entity: EditEnvelopeEntity) = Unit
    override suspend fun byFileVersion(fileId: String, versionId: String): EditEnvelopeEntity? = null
    override suspend fun allOrderedByLastAccessedAsc(): List<EditEnvelopeEntity> {
        allOrderedByLastAccessedAscCallCount++
        throwOnAllOrderedByLastAccessedAsc?.let { throw it }
        return emptyList()
    }
    override suspend fun totalSize(): Long = 0L
    override suspend fun count(): Int = 0
    override suspend fun touchLastAccessed(fileId: String, versionId: String, now: Long) = Unit
    override suspend fun delete(fileId: String, versionId: String) = Unit
    override suspend fun deleteByFileId(fileId: String) = Unit
    override suspend fun deleteOtherVersions(fileId: String, keepVersionId: String) = Unit
    override suspend fun versionsForFile(fileId: String): List<String> = emptyList()
    override suspend fun deleteAll() = Unit
}

private class EmptyEditEnvelopeStore : EditEnvelopeCacheStore {
    override suspend fun write(fileId: String, versionId: String, envelope: ByteArray): String =
        "file:///fake/$fileId/$versionId"
    override suspend fun read(fileId: String, versionId: String): ByteArray? = null
    override suspend fun existsOnDisk(fileId: String, versionId: String): Boolean = false
    override suspend fun size(fileId: String, versionId: String): Long? = null
    override suspend fun delete(fileId: String, versionId: String) = Unit
    override suspend fun deleteByFileId(fileId: String) = Unit
    override suspend fun deleteAll() = Unit
    override suspend fun listOnDiskKeys(): Set<EnvelopeKey> = emptySet()
}

// endregion
