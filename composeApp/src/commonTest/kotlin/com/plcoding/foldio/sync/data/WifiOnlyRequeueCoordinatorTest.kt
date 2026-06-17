package com.plcoding.foldio.sync.data

import com.plcoding.foldio.core.test.TestDispatcherProvider
import com.plcoding.foldio.downloads.domain.BackgroundDownloadScheduler
import com.plcoding.foldio.sync.data.fakes.FakeSyncPreferences
import com.plcoding.foldio.sync.data.fakes.NoOpLogger
import com.plcoding.foldio.upload.domain.BackgroundUploadScheduler
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Coverage for the #145 requeue coordinator: a flip of `syncWifiOnly` must
 * re-drive active upload + download work so the new NetworkType constraint
 * takes effect; the initial value must NOT (drop(1)); a no-op write of the same
 * value must NOT (distinctUntilChanged).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class WifiOnlyRequeueCoordinatorTest {

    @Test
    fun `does not reschedule on the initial preference value`() = runTest(UnconfinedTestDispatcher()) {
        val prefs = FakeSyncPreferences(initialWifiOnly = false)
        val upload = RecordingUploadScheduler()
        val download = RecordingDownloadScheduler()

        coordinator(prefs, upload, download)
        advanceUntilIdle()

        assertEquals(0, upload.rescheduleCount)
        assertEquals(0, download.rescheduleCount)
    }

    @Test
    fun `reschedules both schedulers when the preference flips`() = runTest(UnconfinedTestDispatcher()) {
        val prefs = FakeSyncPreferences(initialWifiOnly = false)
        val upload = RecordingUploadScheduler()
        val download = RecordingDownloadScheduler()

        coordinator(prefs, upload, download)
        advanceUntilIdle()

        prefs.setSyncWifiOnly(true)
        advanceUntilIdle()

        assertEquals(1, upload.rescheduleCount)
        assertEquals(1, download.rescheduleCount)
    }

    @Test
    fun `reschedules once per distinct change ignoring duplicate writes`() = runTest(UnconfinedTestDispatcher()) {
        val prefs = FakeSyncPreferences(initialWifiOnly = false)
        val upload = RecordingUploadScheduler()
        val download = RecordingDownloadScheduler()

        coordinator(prefs, upload, download)
        advanceUntilIdle()

        prefs.setSyncWifiOnly(true)
        prefs.setSyncWifiOnly(true) // duplicate — distinctUntilChanged swallows it
        prefs.setSyncWifiOnly(false)
        advanceUntilIdle()

        assertEquals(2, upload.rescheduleCount)
        assertEquals(2, download.rescheduleCount)
    }

    @Test
    fun `a scheduler failure does not tear down the collector`() = runTest(UnconfinedTestDispatcher()) {
        val prefs = FakeSyncPreferences(initialWifiOnly = false)
        val upload = RecordingUploadScheduler(throwOnReschedule = true)
        val download = RecordingDownloadScheduler()

        coordinator(prefs, upload, download)
        advanceUntilIdle()

        prefs.setSyncWifiOnly(true)
        advanceUntilIdle()
        // The upload reschedule threw and was swallowed; the next flip still fires.
        prefs.setSyncWifiOnly(false)
        advanceUntilIdle()

        assertEquals(2, upload.rescheduleCount)
    }

    private fun kotlinx.coroutines.test.TestScope.coordinator(
        prefs: FakeSyncPreferences,
        upload: BackgroundUploadScheduler,
        download: BackgroundDownloadScheduler,
    ) = WifiOnlyRequeueCoordinator(
        syncPreferences = prefs,
        uploadScheduler = upload,
        downloadScheduler = download,
        applicationScope = backgroundScope,
        logger = NoOpLogger,
    )
}

private class RecordingUploadScheduler(
    private val throwOnReschedule: Boolean = false,
) : BackgroundUploadScheduler {
    var rescheduleCount = 0
        private set

    override suspend fun enqueueUpload(uploadId: String) = Unit
    override suspend fun cancelUpload(uploadId: String) = Unit
    override suspend fun cancelAllUploads() = Unit
    override suspend fun enqueueExternalEditUpload(
        existingFileId: String,
        tempFilePath: String,
        baseVersionId: String,
    ) = Unit

    override suspend fun rescheduleActiveWork() {
        rescheduleCount++
        if (throwOnReschedule) error("simulated reschedule failure")
    }
}

private class RecordingDownloadScheduler : BackgroundDownloadScheduler {
    var rescheduleCount = 0
        private set

    override suspend fun enqueueDownload(fileId: String, versionId: String) = Unit
    override suspend fun cancelDownload(fileId: String, versionId: String) = Unit
    override suspend fun cancelAllDownloads() = Unit

    override suspend fun rescheduleActiveWork() {
        rescheduleCount++
    }
}
