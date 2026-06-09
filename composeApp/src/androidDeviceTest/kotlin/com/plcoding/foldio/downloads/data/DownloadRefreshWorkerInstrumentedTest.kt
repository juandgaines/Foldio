package com.plcoding.foldio.downloads.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.Configuration
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import androidx.work.workDataOf
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.Result as DomainResult
import com.plcoding.foldio.core.logging.FoldioLogger
import com.plcoding.foldio.downloads.data.database.DownloadDao
import com.plcoding.foldio.downloads.data.database.DownloadEntity
import com.plcoding.foldio.downloads.data.database.RefreshBudgetDao
import com.plcoding.foldio.downloads.data.database.RefreshBudgetEntity
import com.plcoding.foldio.downloads.data.database.RefreshBudgetStatus
import com.plcoding.foldio.downloads.domain.DownloadRepository
import kotlinx.coroutines.test.runTest
import okio.Path.Companion.toPath
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import org.koin.mp.KoinPlatformTools
import java.io.File
import kotlin.test.assertEquals

/**
 * Instrumented tests for [DownloadRefreshWorker] + [AndroidBackgroundRefreshScheduler]
 * (Phase J / issue #199). Models on [DownloadWorkerInstrumentedTest] — stands up a
 * minimal Koin graph with fakes so the Worker resolves its dependencies via
 * `KoinComponent`, runs the WorkManager pipeline synchronously, then asserts the
 * Worker outcome + side effects (refreshDownload call, row marked DONE).
 *
 * Unlike the W5b download Worker:
 *  - the unique-work key is `refresh-$fileId` (verified can't collide with the
 *    `download-...` key);
 *  - there is no foreground notification + no master key (silent, ciphertext at
 *    rest).
 */
@RunWith(AndroidJUnit4::class)
class DownloadRefreshWorkerInstrumentedTest {

    private lateinit var context: Context
    private lateinit var fakeRepository: FakeDownloadRepository
    private lateinit var fakeBudgetDao: FakeRefreshBudgetDao
    private lateinit var fakeDownloadDao: FakeDownloadDao
    private lateinit var dataStore: DataStore<Preferences>
    private lateinit var dataStoreFile: File

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()

        if (KoinPlatformTools.defaultContext().getOrNull() != null) stopKoin()

        fakeRepository = FakeDownloadRepository()
        fakeBudgetDao = FakeRefreshBudgetDao()
        fakeDownloadDao = FakeDownloadDao()
        dataStoreFile = File.createTempFile("refresh_bw_test", ".preferences_pb", context.cacheDir)
        dataStoreFile.delete()
        dataStore = PreferenceDataStoreFactory.createWithPath(
            produceFile = { dataStoreFile.absolutePath.toPath() },
        )

        startKoin {
            modules(
                module {
                    single<DownloadRepository> { fakeRepository }
                    single<RefreshBudgetDao> { fakeBudgetDao }
                    single<DownloadDao> { fakeDownloadDao }
                    single { RefreshBandwidthStore(dataStore = dataStore) }
                    single<FoldioLogger> { NoOpLogger }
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
        dataStoreFile.delete()
    }

    @Test
    fun pending_row_drives_refreshDownload_then_marks_done() = runTest {
        fakeRepository.refreshResult = DomainResult.Success(Unit)
        fakeBudgetDao.upsert(
            RefreshBudgetEntity(
                fileId = "file-1",
                targetVersionId = "v9",
                status = RefreshBudgetStatus.PENDING.name,
                lastRefreshAt = null,
                createdAt = 0L,
            )
        )
        fakeDownloadDao.seed(downloadRow(fileId = "file-1", sizeBytes = 4_096L))

        enqueueAndRun("file-1")

        assertEquals(1, fakeRepository.refreshCallCount)
        assertEquals("file-1", fakeRepository.lastRefreshedFileId)
        assertEquals("v9", fakeRepository.lastRefreshedVersionId)
        assertEquals(1, fakeBudgetDao.markDoneCallCount)
        assertEquals(
            RefreshBudgetStatus.DONE.name,
            fakeBudgetDao.byFileId("file-1")?.status,
        )
    }

    @Test
    fun succeeds_when_no_pending_row() = runTest {
        // No row upserted at all — Worker is an idempotent no-op success.
        val state = enqueueAndRun("missing")

        assertEquals(WorkInfo.State.SUCCEEDED, state)
        assertEquals(0, fakeRepository.refreshCallCount)
    }

    @Test
    fun succeeds_when_row_already_done() = runTest {
        fakeBudgetDao.upsert(
            RefreshBudgetEntity(
                fileId = "file-done",
                targetVersionId = "v2",
                status = RefreshBudgetStatus.DONE.name,
                lastRefreshAt = 123L,
                createdAt = 0L,
            )
        )

        val state = enqueueAndRun("file-done")

        assertEquals(WorkInfo.State.SUCCEEDED, state)
        assertEquals(0, fakeRepository.refreshCallCount)
    }

    @Test
    fun retries_on_transient_error_and_leaves_row_pending() = runTest {
        fakeRepository.refreshResult = DomainResult.Failure(DataError.Remote.NO_INTERNET)
        fakeBudgetDao.upsert(
            RefreshBudgetEntity(
                fileId = "file-net",
                targetVersionId = "v3",
                status = RefreshBudgetStatus.PENDING.name,
                lastRefreshAt = null,
                createdAt = 0L,
            )
        )

        // WorkManager surfaces Result.retry() as State.ENQUEUED.
        val state = enqueueAndRun("file-net")

        assertEquals(WorkInfo.State.ENQUEUED, state)
        assertEquals(0, fakeBudgetDao.markDoneCallCount)
        assertEquals(
            RefreshBudgetStatus.PENDING.name,
            fakeBudgetDao.byFileId("file-net")?.status,
        )
    }

    @Test
    fun terminal_error_fails_and_marks_done_to_unwedge_queue() = runTest {
        fakeRepository.refreshResult = DomainResult.Failure(DataError.Remote.NOT_FOUND)
        fakeBudgetDao.upsert(
            RefreshBudgetEntity(
                fileId = "file-gone",
                targetVersionId = "v4",
                status = RefreshBudgetStatus.PENDING.name,
                lastRefreshAt = null,
                createdAt = 0L,
            )
        )

        val state = enqueueAndRun("file-gone")

        assertEquals(WorkInfo.State.FAILED, state)
        assertEquals(1, fakeBudgetDao.markDoneCallCount)
        assertEquals(
            RefreshBudgetStatus.DONE.name,
            fakeBudgetDao.byFileId("file-gone")?.status,
        )
    }

    @Test
    fun fails_when_fileId_missing() = runTest {
        val request = OneTimeWorkRequestBuilder<DownloadRefreshWorker>()
            .addTag(DownloadRefreshWorker.TAG)
            .build()
        val workManager = WorkManager.getInstance(context)
        workManager.enqueue(request).result.get()
        WorkManagerTestInitHelper.getTestDriver(context)!!.setAllConstraintsMet(request.id)

        val info = workManager.getWorkInfoById(request.id).get() ?: error("WorkInfo missing")
        assertEquals(WorkInfo.State.FAILED, info.state)
    }

    @Test
    fun scheduler_uses_refresh_prefixed_unique_key_distinct_from_download() = runTest {
        val refreshScheduler = AndroidBackgroundRefreshScheduler(context, NoOpLogger)
        val downloadScheduler = AndroidBackgroundDownloadScheduler(context, TestDispatchers)

        refreshScheduler.enqueueRefresh("file-x")
        downloadScheduler.enqueueDownload("file-x", "v1")

        // Distinct tags AND distinct unique keys → both survive; neither cancels
        // the other. One refresh Worker + one download Worker.
        val refreshInfos = WorkManager.getInstance(context)
            .getWorkInfosByTag(DownloadRefreshWorker.TAG).get()
        val downloadInfos = WorkManager.getInstance(context)
            .getWorkInfosByTag(DownloadWorker.TAG).get()
        assertEquals(1, refreshInfos.size)
        assertEquals(1, downloadInfos.size)
    }

    @Test
    fun cancelAll_via_scheduler_cancels_refresh_worker() = runTest {
        val scheduler = AndroidBackgroundRefreshScheduler(context, NoOpLogger)
        scheduler.enqueueRefresh("file-cancel")
        scheduler.cancelAll()

        val infos = WorkManager.getInstance(context)
            .getWorkInfosByTag(DownloadRefreshWorker.TAG).get()
        assertEquals(1, infos.size)
        assertEquals(WorkInfo.State.CANCELLED, infos.first().state)
    }

    private fun enqueueAndRun(fileId: String): WorkInfo.State {
        val request = OneTimeWorkRequestBuilder<DownloadRefreshWorker>()
            .setInputData(workDataOf(DownloadRefreshWorker.KEY_FILE_ID to fileId))
            .addTag(DownloadRefreshWorker.TAG)
            .build()
        val workManager = WorkManager.getInstance(context)
        workManager.enqueue(request).result.get()
        WorkManagerTestInitHelper.getTestDriver(context)!!.setAllConstraintsMet(request.id)
        return workManager.getWorkInfoById(request.id).get()?.state
            ?: error("WorkInfo missing for ${request.id}")
    }

    private fun downloadRow(fileId: String, sizeBytes: Long) = DownloadEntity(
        downloadId = "dl-$fileId",
        fileId = fileId,
        versionId = "v-current",
        displayName = "doc.bin",
        state = "COMPLETED",
        bytesDownloaded = sizeBytes,
        totalBytes = sizeBytes,
        localCiphertextPath = "file:///cache/$fileId.bin",
        sizeBytes = sizeBytes,
        createdAt = 0L,
        lastAccessedAt = null,
        errorReason = null,
        wrappedDek = "dek",
    )

    private object TestDispatchers : com.plcoding.foldio.core.domain.coroutines.DispatcherProvider {
        override val main get() = kotlinx.coroutines.Dispatchers.Main
        override val io get() = kotlinx.coroutines.Dispatchers.IO
        override val default get() = kotlinx.coroutines.Dispatchers.Default
    }

    private object NoOpLogger : FoldioLogger {
        override fun debug(tag: String, message: String, throwable: Throwable?) = Unit
        override fun info(tag: String, message: String, throwable: Throwable?) = Unit
        override fun warn(tag: String, message: String, throwable: Throwable?) = Unit
        override fun error(tag: String, message: String, throwable: Throwable?) = Unit
    }
}
