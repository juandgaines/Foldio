package com.plcoding.foldio.upload.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.Configuration
import androidx.work.CoroutineWorker
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertEquals

/**
 * Smoke test proving WorkManager's test framework is wired correctly in
 * composeApp's instrumented (`androidDeviceTest`) source set.
 *
 * R5.2c's `UploadWorkerInstrumentedTest` copies this pattern but swaps
 * [SmokeTestWorker] for the real `UploadWorker` and exercises constraint-met
 * driving via `TestDriver.setAllConstraintsMet(id)`.
 *
 * If this test fails to even compile, the `androidDeviceTest` source set is
 * not picking up `androidx.work:work-testing` — re-check the
 * `getByName("androidDeviceTest").dependencies` block in
 * `composeApp/build.gradle.kts`.
 */
@RunWith(AndroidJUnit4::class)
class WorkManagerInfrastructureInstrumentedTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        val config = Configuration.Builder()
            .setExecutor(SynchronousExecutor())
            .setMinimumLoggingLevel(android.util.Log.DEBUG)
            .build()
        WorkManagerTestInitHelper.initializeTestWorkManager(context, config)
    }

    @Test
    fun smoke_worker_runs_and_succeeds() = runTest {
        val request = OneTimeWorkRequestBuilder<SmokeTestWorker>().build()
        val workManager = WorkManager.getInstance(context)

        workManager.enqueue(request).result.get()
        val info = workManager.getWorkInfoById(request.id).get()
            ?: error("WorkManager.getWorkInfoById returned null for ${request.id}")

        assertEquals(WorkInfo.State.SUCCEEDED, info.state)
    }
}

internal class SmokeTestWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result = Result.success()
}
