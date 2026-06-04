package com.plcoding.foldio.downloads.data

import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.core.test.TestDispatcherProvider
import com.plcoding.foldio.downloads.data.database.DownloadDao
import com.plcoding.foldio.downloads.data.database.DownloadEntity
import com.plcoding.foldio.downloads.domain.DownloadCacheStore
import com.plcoding.foldio.downloads.domain.DownloadState
import com.plcoding.foldio.downloads.domain.DownloadUrlInfo
import com.plcoding.foldio.externaledit.data.database.EditEnvelopeDao
import com.plcoding.foldio.externaledit.data.database.EditEnvelopeEntity
import com.plcoding.foldio.externaledit.domain.EditEnvelopeCacheStore
import com.plcoding.foldio.externaledit.domain.EnvelopeKey
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

/**
 * Repository-level tests for [DownloadRepositoryImpl] using a fake
 * [DownloadApiService] (open class), an in-memory [DownloadDao], and an
 * in-memory [DownloadCacheStore].
 *
 * Covers: queue → observe COMPLETED with cached ciphertext; idempotent re-queue;
 * evict → row + cache gone; fetch failure → FAILED row.
 */
class DownloadRepositoryImplTest {

    private val dispatchers = TestDispatcherProvider()
    private val dao = FakeDownloadDao()
    private val cache = FakeDownloadCacheStore()
    private val warmCache = NoopEditEnvelopeCacheStore()
    private val warmDao = NoopEditEnvelopeDao()

    private val fileId = "11111111-1111-1111-1111-111111111111"
    private val versionId = "22222222-2222-2222-2222-222222222222"
    private val displayName = "Report.pdf"

    private fun repo(api: DownloadApiService) = DownloadRepositoryImpl(
        apiService = api,
        downloadDao = dao,
        cacheStore = cache,
        editEnvelopeCacheStore = warmCache,
        editEnvelopeDao = warmDao,
        dispatchers = dispatchers,
    )

    @Test
    fun `queueDownload caches ciphertext and observes COMPLETED`() = runTest {
        val envelope = ByteArray(100) { it.toByte() }
        val repo = repo(FakeDownloadApiService(envelope = envelope))

        val result = repo.queueDownload(fileId, versionId, displayName)

        assertIs<Result.Success<Unit>>(result)
        val statuses = repo.observeDownloads().first()
        assertEquals(1, statuses.size)
        assertEquals(DownloadState.COMPLETED, statuses[0].state)
        assertEquals(fileId, statuses[0].fileId)
        // The caller-supplied display name is persisted on the row.
        assertEquals(displayName, statuses[0].displayName)
        // Ciphertext is cached at rest.
        assertContentEquals(envelope, cache.read(fileId, versionId)!!)
    }

    @Test
    fun `queueDownload persists wrappedDek on the row so cache-hit decrypt works offline`() = runTest {
        // Issue #188 / ADR-023: the per-version DEK envelope from the
        // /download-url response MUST be persisted on the `downloads` row so
        // External-Edit's cache-hit decrypt path can unwrap the DEK offline
        // without a fresh /download-url round-trip on every open.
        val envelope = ByteArray(40)
        val api = FakeDownloadApiService(envelope = envelope, wrappedDek = "QkVFRkRFQUQ=")
        val repo = repo(api)

        val result = repo.queueDownload(fileId, versionId, displayName)

        assertIs<Result.Success<Unit>>(result)
        val row = dao.byFileId(fileId)
        assertEquals(
            "QkVFRkRFQUQ=",
            row?.wrappedDek,
            "wrappedDek from /download-url MUST be persisted on the COMPLETED row",
        )
    }

    @Test
    fun `queueDownload marks FAILED with empty wrappedDek so no half-state row leaks`() = runTest {
        // The DOWNLOADING row and the FAILED terminal row both carry
        // wrappedDek = "" — the COMPLETED transition is the ONLY writer of a
        // real wrap. Pin this invariant so a future refactor doesn't
        // accidentally bleed a partial wrap onto a FAILED row.
        val api = FakeDownloadApiService(
            urlResult = Result.Failure(DataError.Remote.SERVER_ERROR),
        )
        val repo = repo(api)

        repo.queueDownload(fileId, versionId, displayName)

        val row = dao.byFileId(fileId)
        assertEquals(DownloadState.FAILED.name, row?.state)
        assertEquals("", row?.wrappedDek, "FAILED rows must carry an empty wrap")
    }

    @Test
    fun `queueDownload is idempotent when already completed`() = runTest {
        val api = FakeDownloadApiService(envelope = ByteArray(50))
        val repo = repo(api)

        repo.queueDownload(fileId, versionId, displayName)
        val callsAfterFirst = api.getUrlCalls
        repo.queueDownload(fileId, versionId, displayName)

        assertEquals(callsAfterFirst, api.getUrlCalls, "second queue must not re-fetch")
        assertEquals(1, dao.observeAll().first().size)
    }

    @Test
    fun `queueDownload is idempotent when already queued`() = runTest {
        // Seed a QUEUED row directly (a state v1's foreground path never sets,
        // but the interface contract treats as in-flight per WARN-002).
        dao.upsert(
            DownloadEntity(
                downloadId = "seed",
                fileId = fileId,
                versionId = versionId,
                displayName = displayName,
                state = DownloadState.QUEUED.name,
                bytesDownloaded = 0L,
                totalBytes = null,
                localCiphertextPath = null,
                sizeBytes = null,
                createdAt = 0L,
                lastAccessedAt = null,
                errorReason = null,
                wrappedDek = "",
            )
        )
        val api = FakeDownloadApiService(envelope = ByteArray(10))
        val repo = repo(api)

        val result = repo.queueDownload(fileId, versionId, displayName)

        assertIs<Result.Success<Unit>>(result)
        assertEquals(0, api.getUrlCalls, "a queued row must not trigger a fetch")
    }

    @Test
    fun `evictDownload removes cache and row`() = runTest {
        val repo = repo(FakeDownloadApiService(envelope = ByteArray(40)))
        repo.queueDownload(fileId, versionId, displayName)

        repo.evictDownload(fileId)

        assertTrue(repo.observeDownloads().first().isEmpty())
        assertNull(cache.read(fileId, versionId))
    }

    @Test
    fun `queueDownload marks FAILED when fetch fails`() = runTest {
        val api = FakeDownloadApiService(
            urlResult = Result.Failure(DataError.Remote.SERVER_ERROR),
        )
        val repo = repo(api)

        val result = repo.queueDownload(fileId, versionId, displayName)

        assertIs<Result.Failure<DataError>>(result)
        val statuses = repo.observeDownloads().first()
        assertEquals(DownloadState.FAILED, statuses.single().state)
        assertNull(cache.read(fileId, versionId))
    }

    @Test
    fun `queueDownload marks FAILED when cache write throws so no stuck DOWNLOADING`() = runTest {
        // Phase 6c review finding on PR #126 (DownloadRepositoryImpl.kt:103):
        // before the fix, cacheStore.write throwing left the row in DOWNLOADING
        // forever; the idempotency guard at the top of queueDownload then
        // returned Success on every retry. After the fix, any throwable from
        // write routes through markFailed.
        cache.writeError = IllegalStateException("rename failed (disk full)")
        val api = FakeDownloadApiService(envelope = ByteArray(40))
        val repo = repo(api)

        val first = repo.queueDownload(fileId, versionId, displayName)

        assertIs<Result.Failure<DataError>>(first, "first attempt must surface the failure")
        val after = repo.observeDownloads().first()
        assertEquals(
            DownloadState.FAILED,
            after.single().state,
            "row must NOT be stuck in DOWNLOADING — it must transition to FAILED so retry can proceed",
        )

        // Now clear the injected error and prove the row is unstuck: a fresh
        // queueDownload (e.g. user tapping Retry) is no longer short-circuited
        // by the idempotency guard.
        cache.writeError = null
        val second = repo.queueDownload(fileId, versionId, displayName)
        assertIs<Result.Success<Unit>>(second, "retry must proceed after the row transitioned to FAILED")
        assertEquals(DownloadState.COMPLETED, repo.observeDownloads().first().single().state)
    }

    // region Phase I — refreshDownload (ADR-026 §5)

    @Test
    fun `refreshDownload is a no-op success when no pin exists`() = runTest {
        // No row in DAO — caller would normally use queueDownload instead.
        // The refresh API is forgiving so Edit-open call sites don't need
        // to pre-check existence (the warm cache leg takes over anyway).
        val api = FakeDownloadApiService(envelope = ByteArray(10))
        val repo = repo(api)

        val result = repo.refreshDownload(fileId, "version-new")

        assertIs<Result.Success<Unit>>(result)
        assertEquals(0, api.getUrlCalls, "no pin → no network call")
        assertTrue(dao.observeAll().first().isEmpty())
    }

    @Test
    fun `refreshDownload is a no-op success when pin already at target version`() = runTest {
        val api = FakeDownloadApiService(envelope = ByteArray(40))
        val repo = repo(api)
        // Seed a COMPLETED row at the requested version.
        repo.queueDownload(fileId, versionId, displayName)
        val callsAfterQueue = api.getUrlCalls

        val result = repo.refreshDownload(fileId, versionId)

        assertIs<Result.Success<Unit>>(result)
        assertEquals(callsAfterQueue, api.getUrlCalls, "matching version → no fetch")
    }

    @Test
    fun `refreshDownload replaces the row with new version + drops the old cache file`() = runTest {
        val initial = ByteArray(20) { 1 }
        val api = FakeDownloadApiService(envelope = initial, wrappedDek = "V1")
        val repo = repo(api)
        repo.queueDownload(fileId, versionId, displayName)

        // Switch to a new "version" — emit different envelope bytes + wrap.
        val newVersion = "33333333-3333-3333-3333-333333333333"
        val fresh = ByteArray(30) { 2 }
        val api2 = FakeDownloadApiService(envelope = fresh, wrappedDek = "V2")
        val repo2 = DownloadRepositoryImpl(
            apiService = api2,
            downloadDao = dao,
            cacheStore = cache,
            editEnvelopeCacheStore = warmCache,
            editEnvelopeDao = warmDao,
            dispatchers = dispatchers,
        )
        val result = repo2.refreshDownload(fileId, newVersion)

        assertIs<Result.Success<Unit>>(result)
        val row = dao.byFileId(fileId)!!
        assertEquals(newVersion, row.versionId, "row's versionId moved forward")
        assertEquals("V2", row.wrappedDek, "wrappedDek refreshed")
        assertContentEquals(fresh, cache.read(fileId, newVersion)!!, "new ciphertext landed")
        assertNull(cache.read(fileId, versionId), "old version's bytes cleaned up")
    }

    @Test
    fun `refreshDownload returns Failure on fetch error and leaves the existing pin intact`() = runTest {
        val api = FakeDownloadApiService(envelope = ByteArray(15))
        val repo = repo(api)
        repo.queueDownload(fileId, versionId, displayName)

        // New fetch fails — must not corrupt the existing pin.
        val api2 = FakeDownloadApiService(
            urlResult = Result.Failure(DataError.Remote.SERVER_ERROR),
        )
        val repo2 = DownloadRepositoryImpl(
            apiService = api2,
            downloadDao = dao,
            cacheStore = cache,
            editEnvelopeCacheStore = warmCache,
            editEnvelopeDao = warmDao,
            dispatchers = dispatchers,
        )
        val result = repo2.refreshDownload(fileId, "version-new")

        assertIs<Result.Failure<DataError>>(result)
        val row = dao.byFileId(fileId)!!
        assertEquals(versionId, row.versionId, "existing pin untouched on refresh failure")
        assertEquals(DownloadState.COMPLETED.name, row.state)
    }

    // endregion
}

private class FakeDownloadApiService(
    private val envelope: ByteArray = ByteArray(0),
    private val urlResult: Result<DownloadUrlInfo, DataError>? = null,
    private val wrappedDek: String = "QUJDRA==",
) : DownloadApiService(httpClient = NoopHttpClient) {

    var getUrlCalls = 0
        private set

    override suspend fun getDownloadUrl(
        fileId: String,
        versionId: String,
    ): Result<DownloadUrlInfo, DataError> {
        getUrlCalls++
        return urlResult ?: Result.Success(
            DownloadUrlInfo(
                url = "https://s3.test/blob",
                expiresAt = Instant.fromEpochSeconds(0),
                wrappedDek = wrappedDek,
                chunkSize = 64 * 1024,
                chunkCount = 1,
            ),
        )
    }

    override suspend fun fetchCiphertext(url: String): Result<ByteArray, DataError> =
        Result.Success(envelope)
}

/** A throwaway HttpClient; the fake overrides every method that would use it. */
private val NoopHttpClient = HttpClient(MockEngine { respond("") })

private class FakeDownloadCacheStore : DownloadCacheStore {
    private val store = mutableMapOf<String, ByteArray>()
    private fun key(fileId: String, versionId: String) = "$fileId|$versionId"

    /** When set, the next [write] throws this — used to drive the Phase 6c
     *  "row must transition to FAILED on cache-write failure" test. */
    var writeError: Throwable? = null

    override suspend fun write(fileId: String, versionId: String, envelope: ByteArray): String {
        writeError?.let { throw it }
        store[key(fileId, versionId)] = envelope
        return "file://test/$fileId-$versionId"
    }

    override suspend fun read(fileId: String, versionId: String): ByteArray? =
        store[key(fileId, versionId)]

    override suspend fun size(fileId: String, versionId: String): Long? =
        store[key(fileId, versionId)]?.size?.toLong()

    override suspend fun delete(fileId: String, versionId: String) {
        store.remove(key(fileId, versionId))
    }
}

private class FakeDownloadDao : DownloadDao {
    private val rows = MutableStateFlow<List<DownloadEntity>>(emptyList())

    override suspend fun upsert(entity: DownloadEntity) {
        rows.update { current ->
            current.filterNot { it.downloadId == entity.downloadId } + entity
        }
    }

    override fun observeAll(): Flow<List<DownloadEntity>> = rows

    override suspend fun byFileId(fileId: String): DownloadEntity? =
        rows.value.firstOrNull { it.fileId == fileId }

    override suspend fun touchLastAccessed(fileId: String, timestamp: Long) {
        rows.update { current ->
            current.map { if (it.fileId == fileId) it.copy(lastAccessedAt = timestamp) else it }
        }
    }

    override suspend fun updateDisplayNameIfPresent(fileId: String, displayName: String) {
        rows.update { current ->
            current.map { if (it.fileId == fileId) it.copy(displayName = displayName) else it }
        }
    }

    override suspend fun delete(fileId: String) {
        rows.update { current -> current.filterNot { it.fileId == fileId } }
    }
}

/**
 * Empty stub — Phase E pin-elevation path is exercised by dedicated tests;
 * the [DownloadRepositoryImpl] queue/refresh tests don't pre-seed the warm
 * cache, so byFileVersion always returns null and the elevation branch is
 * skipped.
 */
private class NoopEditEnvelopeCacheStore : EditEnvelopeCacheStore {
    override suspend fun write(fileId: String, versionId: String, envelope: ByteArray): String = ""
    override suspend fun read(fileId: String, versionId: String): ByteArray? = null
    override suspend fun existsOnDisk(fileId: String, versionId: String): Boolean = false
    override suspend fun size(fileId: String, versionId: String): Long? = null
    override suspend fun delete(fileId: String, versionId: String) = Unit
    override suspend fun deleteAll() = Unit
    override suspend fun listOnDiskKeys(): Set<EnvelopeKey> = emptySet()
}

/** Empty stub — see [NoopEditEnvelopeCacheStore]. */
private class NoopEditEnvelopeDao : EditEnvelopeDao {
    override suspend fun upsert(entity: EditEnvelopeEntity) = Unit
    override suspend fun byFileVersion(fileId: String, versionId: String): EditEnvelopeEntity? = null
    override suspend fun allOrderedByLastAccessedAsc(): List<EditEnvelopeEntity> = emptyList()
    override suspend fun totalSize(): Long = 0L
    override suspend fun count(): Int = 0
    override suspend fun touchLastAccessed(fileId: String, versionId: String, now: Long) = Unit
    override suspend fun delete(fileId: String, versionId: String) = Unit
    override suspend fun deleteAll() = Unit
}
