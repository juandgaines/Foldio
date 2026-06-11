package com.plcoding.foldio.downloads.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.Configuration
import androidx.work.WorkManager
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import com.plcoding.foldio.core.logging.FoldioLogger
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertEquals

/**
 * Instrumented test for the Phase J+ periodic catch-up registration
 * ([AndroidBackgroundRefreshScheduler.schedulePeriodic] + the unique periodic
 * [DownloadRefreshReconcileWorker]). Mirrors the harness from
 * [com.plcoding.foldio.externaledit.data.EditEnvelopeSweeperWorkerInstrumentedTest]:
 * [WorkManagerTestInitHelper] + [SynchronousExecutor].
 *
 * Scope: this pins the Android-specific surface — that `schedulePeriodic()`
 * enqueues exactly ONE unique periodic job under
 * [DownloadRefreshReconcileWorker.WORK_NAME] and that the `KEEP` policy makes a
 * second call idempotent (so re-launches never churn the 15-min cadence). The
 * Worker's body simply delegates to [DownloadsAligner.reconcileAll], whose gate
 * behaviour is covered by `DownloadsAlignerRefreshTest` (commonTest) — so this
 * test deliberately does NOT stand up the full aligner graph just to re-assert it.
 */
@RunWith(AndroidJUnit4::class)
class DownloadRefreshReconcileWorkerInstrumentedTest {

    private lateinit var context: Context
    private lateinit var scheduler: AndroidBackgroundRefreshScheduler

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        val config = Configuration.Builder()
            .setExecutor(SynchronousExecutor())
            .setMinimumLoggingLevel(android.util.Log.DEBUG)
            .build()
        WorkManagerTestInitHelper.initializeTestWorkManager(context, config)
        scheduler = AndroidBackgroundRefreshScheduler(context = context, logger = NoOpReconcileLogger)
    }

    @After
    fun tearDown() {
        WorkManager.getInstance(context).cancelUniqueWork(DownloadRefreshReconcileWorker.WORK_NAME)
    }

    @Test
    fun schedulePeriodic_enqueues_exactly_one_unique_periodic_job() = runTest {
        scheduler.schedulePeriodic()

        val infos = WorkManager.getInstance(context)
            .getWorkInfosForUniqueWork(DownloadRefreshReconcileWorker.WORK_NAME)
            .get()
        assertEquals(1, infos.size, "exactly one unique periodic reconcile job")
    }

    @Test
    fun schedulePeriodic_is_idempotent_under_KEEP() = runTest {
        scheduler.schedulePeriodic()
        scheduler.schedulePeriodic()

        val infos = WorkManager.getInstance(context)
            .getWorkInfosForUniqueWork(DownloadRefreshReconcileWorker.WORK_NAME)
            .get()
        assertEquals(
            1,
            infos.size,
            "ExistingPeriodicWorkPolicy.KEEP must not duplicate the unique periodic job",
        )
    }
}

private object NoOpReconcileLogger : FoldioLogger {
    override fun debug(tag: String, message: String, throwable: Throwable?) = Unit
    override fun info(tag: String, message: String, throwable: Throwable?) = Unit
    override fun warn(tag: String, message: String, throwable: Throwable?) = Unit
    override fun error(tag: String, message: String, throwable: Throwable?) = Unit
}
