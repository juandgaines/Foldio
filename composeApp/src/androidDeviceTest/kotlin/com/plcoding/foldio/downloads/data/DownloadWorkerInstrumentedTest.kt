package com.plcoding.foldio.downloads.data

import android.Manifest
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.rule.GrantPermissionRule
import androidx.work.Configuration
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import androidx.work.workDataOf
import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.Result as DomainResult
import com.plcoding.foldio.downloads.domain.DownloadRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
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

/**
 * Instrumented tests for [DownloadWorker] + [AndroidBackgroundDownloadScheduler]
 * (W5b / Gap B). Copies the WorkManager test harness from
 * [com.plcoding.foldio.upload.data.UploadWorkerInstrumentedTest] and stands up a
 * minimal Koin graph with a [FakeDownloadRepository] so the Worker resolves it
 * via `KoinComponent`.
 *
 * Unlike the upload Worker there is NO master-key fake — downloads store
 * ciphertext at rest and decrypt on access (ADR-019), so the Worker never
 * unwraps a key.
 *
 * Constraints (`NetworkType.CONNECTED`, `setRequiresStorageNotLow(true)`) are
 * bypassed via `TestDriver.setAllConstraintsMet(id)` so the Worker runs even
 * when the emulator is offline.
 */
@RunWith(AndroidJUnit4::class)
class DownloadWorkerInstrumentedTest {

    @get:Rule
    val notificationsPermission: GrantPermissionRule =
        GrantPermissionRule.grant(Manifest.permission.POST_NOTIFICATIONS)

    private lateinit var context: Context
    private lateinit var fakeRepository: FakeDownloadRepository

    private val testDispatchers = object : DispatcherProvider {
        override val main get() = Dispatchers.Main
        override val io get() = Dispatchers.IO
        override val default get() = Dispatchers.Default
    }

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()

        if (KoinPlatformTools.defaultContext().getOrNull() != null) stopKoin()

        fakeRepository = FakeDownloadRepository()
        startKoin {
            modules(
                module {
                    single<DownloadRepository> { fakeRepository }
                }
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
        stopKoin()
    }

    @Test
    fun worker_succeeds_when_resume_succeeds() = runTest {
        fakeRepository.resumeResult = DomainResult.Success(Unit)

        val request = OneTimeWorkRequestBuilder<DownloadWorker>()
            .setInputData(
                workDataOf(
                    DownloadWorker.KEY_FILE_ID to "file-123",
                    DownloadWorker.KEY_VERSION_ID to "v1",
                )
            )
            .addTag(DownloadWorker.TAG)
            .build()
        val workManager = WorkManager.getInstance(context)
        workManager.enqueue(request).result.get()
        WorkManagerTestInitHelper.getTestDriver(context)!!.setAllConstraintsMet(request.id)

        val info = workManager.getWorkInfoById(request.id).get()
            ?: error("WorkInfo missing for ${request.id}")
        assertEquals(WorkInfo.State.SUCCEEDED, info.state)
        assertEquals("file-123", fakeRepository.lastResumedFileId)
    }

    @Test
    fun worker_returns_failure_when_fileId_missing() = runTest {
        val request = OneTimeWorkRequestBuilder<DownloadWorker>()
            // No KEY_FILE_ID in inputData on purpose.
            .addTag(DownloadWorker.TAG)
            .build()
        val workManager = WorkManager.getInstance(context)
        workManager.enqueue(request).result.get()
        WorkManagerTestInitHelper.getTestDriver(context)!!.setAllConstraintsMet(request.id)

        val info = workManager.getWorkInfoById(request.id).get() ?: error("WorkInfo missing")
        assertEquals(WorkInfo.State.FAILED, info.state)
    }

    @Test
    fun worker_returns_retry_on_transient_network_error() = runTest {
        fakeRepository.resumeResult = DomainResult.Failure(DataError.Remote.NO_INTERNET)

        val request = OneTimeWorkRequestBuilder<DownloadWorker>()
            .setInputData(
                workDataOf(
                    DownloadWorker.KEY_FILE_ID to "file-net-err",
                    DownloadWorker.KEY_VERSION_ID to "v1",
                )
            )
            .addTag(DownloadWorker.TAG)
            .build()
        val workManager = WorkManager.getInstance(context)
        workManager.enqueue(request).result.get()
        WorkManagerTestInitHelper.getTestDriver(context)!!.setAllConstraintsMet(request.id)

        // WorkManager surfaces a Result.retry() as State.ENQUEUED.
        val info = workManager.getWorkInfoById(request.id).get() ?: error("WorkInfo missing")
        assertEquals(WorkInfo.State.ENQUEUED, info.state)
    }

    @Test
    fun worker_returns_failure_on_terminal_error() = runTest {
        // NOT_FOUND is non-transient — terminal failure path.
        fakeRepository.resumeResult = DomainResult.Failure(DataError.Remote.NOT_FOUND)

        val request = OneTimeWorkRequestBuilder<DownloadWorker>()
            .setInputData(
                workDataOf(
                    DownloadWorker.KEY_FILE_ID to "file-gone",
                    DownloadWorker.KEY_VERSION_ID to "v1",
                )
            )
            .addTag(DownloadWorker.TAG)
            .build()
        val workManager = WorkManager.getInstance(context)
        workManager.enqueue(request).result.get()
        WorkManagerTestInitHelper.getTestDriver(context)!!.setAllConstraintsMet(request.id)

        val info = workManager.getWorkInfoById(request.id).get() ?: error("WorkInfo missing")
        assertEquals(WorkInfo.State.FAILED, info.state)
    }

    @Test
    fun five_parallel_enqueues_dedup_to_one_unique_work_via_keep() = runTest {
        fakeRepository.resumeResult = DomainResult.Success(Unit)

        val scheduler = AndroidBackgroundDownloadScheduler(context, testDispatchers)

        // Five concurrent enqueues of the SAME (fileId, versionId) pair must
        // collapse to exactly one unique work entry via ExistingWorkPolicy.KEEP.
        coroutineScope {
            repeat(5) {
                launch { scheduler.enqueueDownload("file-race", "v1") }
            }
        }

        val infos = WorkManager.getInstance(context)
            .getWorkInfosByTag(DownloadWorker.TAG).get()
        assertEquals(1, infos.size)
    }

    @Test
    fun cancelAllDownloads_via_scheduler_cancels_in_flight_worker() = runTest {
        fakeRepository.resumeResult = DomainResult.Success(Unit)

        val scheduler = AndroidBackgroundDownloadScheduler(context, testDispatchers)
        scheduler.enqueueDownload("file-to-cancel", "v1")
        scheduler.cancelAllDownloads()

        val infos = WorkManager.getInstance(context)
            .getWorkInfosByTag(DownloadWorker.TAG).get()
        assertEquals(1, infos.size)
        assertEquals(WorkInfo.State.CANCELLED, infos.first().state)
    }
}
