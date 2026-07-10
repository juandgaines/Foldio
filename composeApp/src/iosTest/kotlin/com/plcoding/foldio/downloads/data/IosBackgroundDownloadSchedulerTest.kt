package com.plcoding.foldio.downloads.data

import com.plcoding.foldio.core.data.lifecycle.AppLifecycleObserver
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.core.logging.NoOpFoldioLogger
import com.plcoding.foldio.core.test.TestDispatcherProvider
import com.plcoding.foldio.downloads.domain.DownloadRepository
import com.plcoding.foldio.downloads.domain.DownloadStatus
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Regression coverage for the "Available offline stays QUEUED forever on a real
 * device" bug (Bug A).
 *
 * Root cause: [IosBackgroundDownloadScheduler.enqueueDownload] only started the
 * in-process foreground drain in the `!submitted` (BGTask-rejected) branch. On a
 * real device `submitTaskRequest` SUCCEEDS, so nothing started the transfer at
 * tap time and the row sat QUEUED until iOS granted an (arbitrarily deferred)
 * background window.
 *
 * Fix: when FOREGROUND at enqueue time, start the drain immediately AND submit
 * the BGTask as the background-continuation net. The first test below FAILS on
 * the pre-fix logic (submitted == true ⇒ no drain ⇒ `resumeDownload` never
 * called) and PASSES with the fix.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class IosBackgroundDownloadSchedulerTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private val dispatchers = TestDispatcherProvider(dispatcher)

    private fun scheduler(
        foreground: Boolean,
        submitted: Boolean,
        repo: FakeDownloadRepository,
    ) = IosBackgroundDownloadScheduler(
        dispatchers = dispatchers,
        logger = NoOpFoldioLogger,
        appLifecycleObserver = FakeAppLifecycleObserver(foreground),
        downloadRepositoryProvider = { repo },
        isSyncAllowed = { true },
        submitBgTask = { submitted },
    )

    @Test
    fun `foreground enqueue drains immediately even when BGTask submission succeeds`() =
        runTest(dispatcher) {
            val repo = FakeDownloadRepository()
            val scheduler = scheduler(foreground = true, submitted = true, repo = repo)

            scheduler.enqueueDownload(FILE_ID, VERSION_ID)
            advanceUntilIdle()

            // The transfer must start at tap time — NOT wait for a deferred iOS
            // background window. Pre-fix (submitted == true ⇒ no drain) this list
            // is empty and the assertion fails.
            assertEquals(listOf(FILE_ID), repo.resumeDownloadCalls)
        }

    @Test
    fun `background enqueue with a successful submission relies on the BGTask not an in-process drain`() =
        runTest(dispatcher) {
            val repo = FakeDownloadRepository()
            val scheduler = scheduler(foreground = false, submitted = true, repo = repo)

            scheduler.enqueueDownload(FILE_ID, VERSION_ID)
            advanceUntilIdle()

            // Backgrounded + submitted ⇒ the OS-scheduled BGTask owns the drain; an
            // in-process drain would be pointless (the process is suspending).
            assertTrue(repo.resumeDownloadCalls.isEmpty())
        }

    @Test
    fun `background enqueue with a rejected submission falls back to a foreground drain`() =
        runTest(dispatcher) {
            val repo = FakeDownloadRepository()
            val scheduler = scheduler(foreground = false, submitted = false, repo = repo)

            scheduler.enqueueDownload(FILE_ID, VERSION_ID)
            advanceUntilIdle()

            // BGTask rejected (simulator / Background App Refresh off): the
            // foreground drain is the only way the QUEUED row ever drains.
            assertEquals(listOf(FILE_ID), repo.resumeDownloadCalls)
        }

    private companion object {
        const val FILE_ID = "11111111-1111-1111-1111-111111111111"
        const val VERSION_ID = "22222222-2222-2222-2222-222222222222"
    }
}

private class FakeAppLifecycleObserver(foreground: Boolean) : AppLifecycleObserver {
    override val isInForeground: Flow<Boolean> = MutableStateFlow(foreground)
}

private class FakeDownloadRepository : DownloadRepository {
    val resumeDownloadCalls = mutableListOf<String>()

    override fun observeDownloads(): Flow<List<DownloadStatus>> = flowOf(emptyList())
    override fun observeRefreshingFileIds(): Flow<Set<String>> = flowOf(emptySet())

    override suspend fun queueDownload(
        fileId: String,
        versionId: String,
        displayName: String,
        versionNumber: Int?,
    ): Result<Unit, DataError> = Result.Success(Unit)

    override suspend fun refreshDownload(
        fileId: String,
        newVersionId: String,
    ): Result<Unit, DataError> = Result.Success(Unit)

    override suspend fun resumeDownload(fileId: String): Result<Unit, DataError> {
        resumeDownloadCalls += fileId
        return Result.Success(Unit)
    }

    override suspend fun pauseDownload(fileId: String): Result<Unit, DataError> = Result.Success(Unit)
    override suspend fun cancelDownload(fileId: String) = Unit
    override suspend fun evictDownload(fileId: String) = Unit
}
