package com.plcoding.foldio.upload.data

import com.plcoding.foldio.upload.domain.BackgroundUploadScheduler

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
import com.plcoding.foldio.core.domain.crypto.MasterKey
import com.plcoding.foldio.core.domain.crypto.MasterKeyStore
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.Result as DomainResult
import com.plcoding.foldio.upload.domain.UploadError
import com.plcoding.foldio.upload.domain.UploadRepository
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
 * Instrumented tests for [UploadWorker]. Copies the WorkManager test harness
 * from [WorkManagerInfrastructureInstrumentedTest] and stands up a minimal
 * Koin graph with fakes for [UploadRepository] and [MasterKeyStore] so the
 * Worker resolves them via `KoinComponent`.
 *
 * Constraints (`NetworkType.CONNECTED`, `setRequiresStorageNotLow(true)`)
 * are bypassed via `TestDriver.setAllConstraintsMet(id)` so the Worker
 * runs even when the emulator is offline.
 *
 * Fakes (`FakeUploadRepository`, `FakeMasterKeyStore`, `stubItem()`) live
 * in [UploadWorkerTestFakes] per PR #105 review feedback.
 */
@RunWith(AndroidJUnit4::class)
class UploadWorkerInstrumentedTest {

    /**
     * PR #105 review: pre-grant POST_NOTIFICATIONS so the foreground-
     * promoted notification posts (otherwise `setForeground` on API 33+
     * is silently degraded by the production `trySetForeground` and a
     * regression in the FGS path would slip past these tests).
     *
     * No-op on API ≤ 32 — `GrantPermissionRule` checks the API level
     * internally and skips runtime grants that aren't applicable.
     */
    @get:Rule
    val notificationsPermission: GrantPermissionRule =
        GrantPermissionRule.grant(Manifest.permission.POST_NOTIFICATIONS)

    private lateinit var context: Context
    private lateinit var fakeRepository: FakeUploadRepository
    private lateinit var fakeStore: FakeMasterKeyStore

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()

        if (KoinPlatformTools.defaultContext().getOrNull() != null) stopKoin()

        fakeRepository = FakeUploadRepository()
        fakeStore = FakeMasterKeyStore()
        startKoin {
            modules(
                module {
                    single<UploadRepository> { fakeRepository }
                    single<MasterKeyStore> { fakeStore }
                    single { WorkerMasterKeyProvider(get()) }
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
    fun worker_with_valid_master_key_succeeds() = runTest {
        fakeStore.workerKey = MasterKey(ByteArray(MasterKey.BYTES))
        fakeRepository.resumeResult = DomainResult.Success(stubItem())

        val request = OneTimeWorkRequestBuilder<UploadWorker>()
            .setInputData(workDataOf(UploadWorker.KEY_UPLOAD_ID to "upload-123"))
            .addTag(UploadWorker.TAG)
            .build()
        val workManager = WorkManager.getInstance(context)
        workManager.enqueue(request).result.get()
        WorkManagerTestInitHelper.getTestDriver(context)!!.setAllConstraintsMet(request.id)

        val info = workManager.getWorkInfoById(request.id).get()
            ?: error("WorkInfo missing for ${request.id}")
        assertEquals(WorkInfo.State.SUCCEEDED, info.state)
        assertEquals("upload-123", fakeRepository.lastUploadId)
    }

    @Test
    fun worker_returns_failure_when_master_key_missing() = runTest {
        fakeStore.workerKey = null

        val request = OneTimeWorkRequestBuilder<UploadWorker>()
            .setInputData(workDataOf(UploadWorker.KEY_UPLOAD_ID to "upload-no-key"))
            .addTag(UploadWorker.TAG)
            .build()
        val workManager = WorkManager.getInstance(context)
        workManager.enqueue(request).result.get()
        WorkManagerTestInitHelper.getTestDriver(context)!!.setAllConstraintsMet(request.id)

        val info = workManager.getWorkInfoById(request.id).get() ?: error("WorkInfo missing")
        assertEquals(WorkInfo.State.FAILED, info.state)
    }

    @Test
    fun worker_returns_failure_when_uploadId_missing() = runTest {
        fakeStore.workerKey = MasterKey(ByteArray(MasterKey.BYTES))

        val request = OneTimeWorkRequestBuilder<UploadWorker>()
            // No KEY_UPLOAD_ID in inputData on purpose.
            .addTag(UploadWorker.TAG)
            .build()
        val workManager = WorkManager.getInstance(context)
        workManager.enqueue(request).result.get()
        WorkManagerTestInitHelper.getTestDriver(context)!!.setAllConstraintsMet(request.id)

        val info = workManager.getWorkInfoById(request.id).get() ?: error("WorkInfo missing")
        assertEquals(WorkInfo.State.FAILED, info.state)
    }

    @Test
    fun worker_returns_retry_on_network_error() = runTest {
        fakeStore.workerKey = MasterKey(ByteArray(MasterKey.BYTES))
        fakeRepository.resumeResult =
            DomainResult.Failure(UploadError.Network(DataError.Remote.NO_INTERNET))

        val request = OneTimeWorkRequestBuilder<UploadWorker>()
            .setInputData(workDataOf(UploadWorker.KEY_UPLOAD_ID to "upload-net-err"))
            .addTag(UploadWorker.TAG)
            .build()
        val workManager = WorkManager.getInstance(context)
        workManager.enqueue(request).result.get()
        WorkManagerTestInitHelper.getTestDriver(context)!!.setAllConstraintsMet(request.id)

        // WorkManager surfaces a Result.retry() as State.ENQUEUED (re-scheduled
        // for a future run) — not RUNNING and not FAILED.
        val info = workManager.getWorkInfoById(request.id).get() ?: error("WorkInfo missing")
        assertEquals(WorkInfo.State.ENQUEUED, info.state)
    }

    @Test
    fun worker_returns_failure_on_permanent_error() = runTest {
        fakeStore.workerKey = MasterKey(ByteArray(MasterKey.BYTES))
        // CiphertextDigestMismatch is non-network — permanent failure path.
        fakeRepository.resumeResult =
            DomainResult.Failure(UploadError.FatalUploadProtocol)

        val request = OneTimeWorkRequestBuilder<UploadWorker>()
            .setInputData(workDataOf(UploadWorker.KEY_UPLOAD_ID to "upload-bad-digest"))
            .addTag(UploadWorker.TAG)
            .build()
        val workManager = WorkManager.getInstance(context)
        workManager.enqueue(request).result.get()
        WorkManagerTestInitHelper.getTestDriver(context)!!.setAllConstraintsMet(request.id)

        val info = workManager.getWorkInfoById(request.id).get() ?: error("WorkInfo missing")
        assertEquals(WorkInfo.State.FAILED, info.state)
    }

    @Test
    fun cancelAllUploads_via_scheduler_cancels_in_flight_worker() = runTest {
        fakeStore.workerKey = MasterKey(ByteArray(MasterKey.BYTES))
        fakeRepository.resumeResult = DomainResult.Success(stubItem())

        val scheduler = AndroidBackgroundUploadScheduler(
            context,
            object : com.plcoding.foldio.core.domain.coroutines.DispatcherProvider {
                override val main get() = kotlinx.coroutines.Dispatchers.Main
                override val io get() = kotlinx.coroutines.Dispatchers.IO
                override val default get() = kotlinx.coroutines.Dispatchers.Default
            },
        )
        scheduler.enqueueUpload("upload-to-cancel")
        scheduler.cancelAllUploads()

        val infos = WorkManager.getInstance(context)
            .getWorkInfosByTag(UploadWorker.TAG).get()
        assertEquals(1, infos.size)
        assertEquals(WorkInfo.State.CANCELLED, infos.first().state)
    }
}
