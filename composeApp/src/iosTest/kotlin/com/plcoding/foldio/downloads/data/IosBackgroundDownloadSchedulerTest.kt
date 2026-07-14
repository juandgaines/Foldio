package com.plcoding.foldio.downloads.data

import com.plcoding.foldio.core.data.transfer.NoOpTransferNotifier
import com.plcoding.foldio.core.logging.NoOpFoldioLogger
import com.plcoding.foldio.core.test.TestDispatcherProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Coverage for [IosBackgroundDownloadScheduler]'s foreground/background gating after the PR2
 * migration: the "start" action now creates a background URLSession task via [IosDownloadEngine]
 * (which calls [DownloadTransfer.createDownload]) instead of the old in-process Ktor drain.
 *
 * Preserves the Bug-A regression intent — a FOREGROUND tap must start the transfer immediately
 * even when the BGTask submission SUCCEEDS (on a real device iOS defers the granted window).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class IosBackgroundDownloadSchedulerTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private val dispatchers = TestDispatcherProvider(dispatcher)

    private fun harness(
        foreground: Boolean,
        submitted: Boolean,
    ): Pair<IosBackgroundDownloadScheduler, RecordingDownloadTransfer> {
        val dao = InMemoryDownloadDao().apply { rows[FILE_ID] = urlQueuedRow(FILE_ID, VERSION_ID) }
        val transfer = RecordingDownloadTransfer()
        val engine = IosDownloadEngine(
            downloadDao = dao,
            cacheStore = UrlDownloadCacheStore(),
            apiService = StubDownloadApi(),
            diskSpaceProbe = UrlDiskSpaceProbe(),
            urlSession = transfer,
            notifier = NoOpTransferNotifier,
            applicationScope = CoroutineScope(dispatcher),
            dispatchers = dispatchers,
            logger = NoOpFoldioLogger,
        )
        val scheduler = IosBackgroundDownloadScheduler(
            engine = engine,
            dispatchers = dispatchers,
            logger = NoOpFoldioLogger,
            appLifecycleObserver = FakeAppLifecycleObserver(foreground),
            // Real WifiOnlySyncGate over a fake SyncPreferences (Wi-Fi-only OFF ⇒ always allowed).
            wifiOnlySyncGate = fakeWifiOnlySyncGate(allowed = true),
            applicationScope = CoroutineScope(dispatcher),
            submitBgTask = { submitted },
        )
        return scheduler to transfer
    }

    @Test
    fun `foreground enqueue starts a URLSession task even when BGTask submission succeeds`() =
        runTest(dispatcher) {
            val (scheduler, transfer) = harness(foreground = true, submitted = true)

            scheduler.enqueueDownload(FILE_ID, VERSION_ID)
            advanceUntilIdle()

            // The transfer must start at tap time — NOT wait for a deferred iOS background window.
            assertEquals(1, transfer.created.size)
            assertEquals(FILE_ID, transfer.created[0].fileId)
        }

    @Test
    fun `background enqueue with a successful submission relies on the BGTask not an immediate start`() =
        runTest(dispatcher) {
            val (scheduler, transfer) = harness(foreground = false, submitted = true)

            scheduler.enqueueDownload(FILE_ID, VERSION_ID)
            advanceUntilIdle()

            // Backgrounded + submitted ⇒ the OS-scheduled BGTask owns the resume scan.
            assertTrue(transfer.created.isEmpty())
        }

    @Test
    fun `background enqueue with a rejected submission falls back to an immediate start`() =
        runTest(dispatcher) {
            val (scheduler, transfer) = harness(foreground = false, submitted = false)

            scheduler.enqueueDownload(FILE_ID, VERSION_ID)
            advanceUntilIdle()

            // BGTask rejected (simulator / Background App Refresh off): starting now is the only
            // way the QUEUED row ever transfers.
            assertEquals(1, transfer.created.size)
        }

    private companion object {
        const val FILE_ID = "11111111-1111-1111-1111-111111111111"
        const val VERSION_ID = "22222222-2222-2222-2222-222222222222"
    }
}
