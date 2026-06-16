package com.plcoding.foldio.downloads.data

import android.content.Context
import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.plcoding.foldio.core.database.FoldioDatabase
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.downloads.domain.DownloadState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Cross-layer integration test for the offline-download path (R5.4 / ADR-019).
 *
 * Unlike `DownloadRepositoryImplTest` (commonTest; fakes the DAO + cache), this
 * stands up the REAL stack on a real device/emulator:
 *
 *  - a real [FoldioDatabase] (in-memory, bundled SQLite driver — no SQLCipher
 *    native lib, so the test never needs a Keystore passphrase) → real
 *    `DownloadDao` with the real `downloads` schema + index,
 *  - the real [DownloadRepositoryImpl] wiring,
 *  - the real on-disk [TempDirDownloadCacheStore] (a faithful
 *    `AndroidFileDownloadCacheStore` stand-in over a temp dir),
 *
 * and only fakes the network seam ([FakeDownloadApiService]). It asserts the
 * full queue → observe → evict lifecycle end to end: a Room row really lands,
 * ciphertext bytes really hit disk, and eviction really removes BOTH.
 */
@RunWith(AndroidJUnit4::class)
class DownloadRepositoryIntegrationTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private lateinit var db: FoldioDatabase
    private lateinit var cacheRoot: File
    private lateinit var cacheStore: TempDirDownloadCacheStore

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder<FoldioDatabase>(context)
            .setDriver(BundledSQLiteDriver())
            .setQueryCoroutineContext(Dispatchers.Unconfined)
            .build()
        cacheRoot = File(context.cacheDir, "download_integration_${System.nanoTime()}")
        cacheStore = TempDirDownloadCacheStore(cacheRoot)
    }

    @After
    fun tearDown() {
        db.close()
        cacheRoot.deleteRecursively()
    }

    private fun repository(api: DownloadApiService) = DownloadRepositoryImpl(
        apiService = api,
        downloadDao = db.downloadDao(),
        // #162 Unit 4 — resolves v{N} from the real versions table at COMPLETED.
        // These cases seed no versions rows, so versionNumber resolves to null
        // (best-effort), which the assertions below don't depend on.
        versionDao = db.versionDao(),
        // #281 — backs observeRefreshingFileIds; unused by these download/resume
        // integration cases (no refresh rows are seeded), but required by the ctor.
        refreshBudgetDao = db.refreshBudgetDao(),
        cacheStore = cacheStore,
        // ADR-026 Phase E — `queueDownload` now also reads/writes the
        // warm-cache row to pin-elevate an already-warm envelope onto
        // the persistent store. This integration test exercises only
        // the "no warm row exists" path (the FakeDownloadApiService
        // hits the network leg every time), so the noop fakes are
        // sufficient: a `read()` returning null forces the API path,
        // and the dao's `byFileVersion` returning null skips the
        // pin-elevation branch entirely.
        editEnvelopeCacheStore = com.plcoding.foldio.externaledit.data.NoopEditEnvelopeCacheStore(),
        editEnvelopeDao = com.plcoding.foldio.externaledit.data.NoopEditEnvelopeDao(),
        scheduler = FakeBackgroundDownloadScheduler(),
        diskSpaceProbe = UnlimitedDiskSpaceProbe(),
        dispatchers = TestDispatchers(),
    )

    @Test
    fun queue_then_resume_streams_ciphertext_to_disk_and_completes() = runTest {
        val envelope = "the-encrypted-envelope".encodeToByteArray()
        val repo = repository(FakeDownloadApiService(envelope = envelope))

        // queueDownload now enqueues a QUEUED row (fire-and-forget).
        assertTrue(repo.queueDownload("file-1", "v-1", "report.pdf") is Result.Success)
        assertEquals(DownloadState.QUEUED.name, db.downloadDao().byFileId("file-1")?.state)

        // resumeDownload (the Worker entry) streams the envelope onto the real
        // .part, promotes it, and settles COMPLETED.
        assertTrue(repo.resumeDownload("file-1") is Result.Success)

        val row = db.downloadDao().byFileId("file-1")
        assertNotNull(row, "a downloads row must exist")
        assertEquals(DownloadState.COMPLETED.name, row.state)
        assertEquals("report.pdf", row.displayName)
        assertNotNull(row.localCiphertextPath, "completed row must carry a cache handle")

        // The ciphertext really hit disk via appendPartial → promotePartial.
        assertTrue(cacheStore.exists("file-1", "v-1"), "envelope must be on disk")
        assertEquals(
            envelope.toList(),
            cacheStore.read("file-1", "v-1")?.toList(),
            "promoted .bin must match the streamed envelope",
        )
    }

    @Test
    fun resume_resumes_from_a_real_partial_on_disk() = runTest {
        val envelope = ByteArray(200) { it.toByte() }
        val repo = repository(FakeDownloadApiService(envelope = envelope))
        repo.queueDownload("file-2", "v-2", "big.bin")
        // A prior interrupted run left half on the .part (real file IO).
        cacheStore.appendPartial("file-2", "v-2", envelope.copyOf(100))

        assertTrue(repo.resumeDownload("file-2") is Result.Success)

        assertEquals(
            envelope.toList(),
            cacheStore.read("file-2", "v-2")?.toList(),
            "partial + streamed remainder = full envelope on disk",
        )
    }

    @Test
    fun evictDownload_removes_row_and_deletes_cache_file() = runTest {
        val repo = repository(FakeDownloadApiService())
        repo.queueDownload("file-3", "v-3", "doc.txt")
        repo.resumeDownload("file-3")
        assertNotNull(db.downloadDao().byFileId("file-3"))
        assertTrue(cacheStore.exists("file-3", "v-3"))

        repo.evictDownload("file-3")

        assertNull(db.downloadDao().byFileId("file-3"), "row must be gone after evict")
        assertTrue(!cacheStore.exists("file-3", "v-3"), "cache file must be deleted on evict")
    }

    @Test
    fun resume_transient_failure_keeps_row_DOWNLOADING_for_retry() = runTest {
        val api = FakeDownloadApiService(fetchFailure = DataError.Remote.SERVER_ERROR)
        val repo = repository(api)
        repo.queueDownload("file-4", "v-4", "broken.bin")

        val result = repo.resumeDownload("file-4")

        assertTrue(result is Result.Failure, "transient failure surfaces as Failure")
        val row = db.downloadDao().byFileId("file-4")
        assertNotNull(row)
        assertEquals(
            DownloadState.DOWNLOADING.name,
            row.state,
            "transient failure stays DOWNLOADING so the Worker retries (not terminal FAILED)",
        )
        assertTrue(!cacheStore.exists("file-4", "v-4"), "no promoted .bin on a failed fetch")
    }

    @Test
    fun queueDownload_is_idempotent_for_an_already_completed_file() = runTest {
        val api = FakeDownloadApiService()
        val repo = repository(api)
        repo.queueDownload("file-5", "v-5", "once.pdf")
        repo.resumeDownload("file-5")
        val fetchesAfterFirst = api.fetchCount

        // Second queue for the already-COMPLETED file is a no-op success.
        assertTrue(repo.queueDownload("file-5", "v-5", "once.pdf") is Result.Success)

        assertEquals(fetchesAfterFirst, api.fetchCount, "completed file must not refetch")
        assertEquals(DownloadState.COMPLETED.name, db.downloadDao().byFileId("file-5")?.state)
    }
}
