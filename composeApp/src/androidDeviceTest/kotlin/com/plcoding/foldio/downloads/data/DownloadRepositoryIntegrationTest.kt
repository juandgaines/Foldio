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
        dispatchers = TestDispatchers(),
    )

    @Test
    fun queueDownload_writes_completed_row_and_caches_ciphertext_on_disk() = runTest {
        val envelope = "the-encrypted-envelope".encodeToByteArray()
        val api = FakeDownloadApiService(envelope = envelope)
        val repo = repository(api)

        val result = repo.queueDownload("file-1", "v-1", "report.pdf")

        assertTrue(result is Result.Success, "queueDownload should succeed: $result")

        // The Room row really persisted and is COMPLETED.
        val row = db.downloadDao().byFileId("file-1")
        assertNotNull(row, "a downloads row must exist after queue")
        assertEquals(DownloadState.COMPLETED.name, row.state)
        assertEquals("report.pdf", row.displayName)
        assertEquals("v-1", row.versionId)
        assertNotNull(row.localCiphertextPath, "completed row must carry a cache handle")

        // The ciphertext bytes really hit disk, byte-for-byte.
        assertTrue(cacheStore.exists("file-1", "v-1"), "envelope must be on disk")
        assertEquals(
            envelope.toList(),
            cacheStore.read("file-1", "v-1")?.toList(),
            "cached bytes must match the fetched envelope",
        )
        // One URL request + one fetch — no spurious re-request on the happy path.
        assertEquals(1, api.getUrlCount)
        assertEquals(1, api.fetchCount)
    }

    @Test
    fun observeDownloads_emits_completed_status_after_queue() = runTest {
        val repo = repository(FakeDownloadApiService())

        repo.queueDownload("file-2", "v-9", "photo.jpg")

        val statuses = repo.observeDownloads().first()
        val status = statuses.single { it.fileId == "file-2" }
        assertEquals(DownloadState.COMPLETED, status.state)
        assertEquals("photo.jpg", status.displayName)
        assertEquals("v-9", status.versionId)
    }

    @Test
    fun evictDownload_removes_row_and_deletes_cache_file() = runTest {
        val repo = repository(FakeDownloadApiService())
        repo.queueDownload("file-3", "v-3", "doc.txt")
        // Precondition: present in both Room and on disk.
        assertNotNull(db.downloadDao().byFileId("file-3"))
        assertTrue(cacheStore.exists("file-3", "v-3"))

        repo.evictDownload("file-3")

        assertNull(db.downloadDao().byFileId("file-3"), "row must be gone after evict")
        assertTrue(!cacheStore.exists("file-3", "v-3"), "cache file must be deleted on evict")
    }

    @Test
    fun queueDownload_failure_persists_failed_row_and_no_cache_file() = runTest {
        val api = FakeDownloadApiService(fetchFailure = DataError.Remote.SERVER_ERROR)
        val repo = repository(api)

        val result = repo.queueDownload("file-4", "v-4", "broken.bin")

        assertTrue(result is Result.Failure, "fetch failure must surface as Failure")
        val row = db.downloadDao().byFileId("file-4")
        assertNotNull(row, "a FAILED row must be retained so the feed shows the failure")
        assertEquals(DownloadState.FAILED.name, row.state)
        assertNotNull(row.errorReason, "failed row must record a reason for post-restart display")
        assertTrue(!cacheStore.exists("file-4", "v-4"), "no cache file on a failed fetch")
    }

    @Test
    fun queueDownload_is_idempotent_for_an_already_completed_file() = runTest {
        val api = FakeDownloadApiService()
        val repo = repository(api)

        repo.queueDownload("file-5", "v-5", "once.pdf")
        val fetchesAfterFirst = api.fetchCount

        // Second queue for the same already-COMPLETED file is a no-op success:
        // no second network fetch, no row churn.
        val second = repo.queueDownload("file-5", "v-5", "once.pdf")

        assertTrue(second is Result.Success)
        assertEquals(fetchesAfterFirst, api.fetchCount, "completed file must not refetch")
        assertEquals(DownloadState.COMPLETED.name, db.downloadDao().byFileId("file-5")?.state)
    }
}
