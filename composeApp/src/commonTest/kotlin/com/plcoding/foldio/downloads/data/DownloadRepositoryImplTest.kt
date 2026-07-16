package com.plcoding.foldio.downloads.data

import com.plcoding.foldio.core.domain.DiskSpaceProbe
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.core.test.TestDispatcherProvider
import com.plcoding.foldio.core.database.DownloadDao
import com.plcoding.foldio.core.database.DownloadEntity
import com.plcoding.foldio.core.database.RefreshBudgetDao
import com.plcoding.foldio.core.database.RefreshBudgetEntity
import com.plcoding.foldio.core.database.RefreshBudgetStatus
import com.plcoding.foldio.core.database.VersionDao
import com.plcoding.foldio.core.database.VersionEntity
import com.plcoding.foldio.downloads.domain.BackgroundDownloadScheduler
import com.plcoding.foldio.downloads.domain.DownloadCacheStore
import com.plcoding.foldio.downloads.domain.DownloadState
import com.plcoding.foldio.core.domain.download.DownloadUrlInfo
import com.plcoding.foldio.externaledit.data.NoopEditEnvelopeCacheStore
import com.plcoding.foldio.externaledit.data.NoopEditEnvelopeDao
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

/**
 * Repository-level tests for [DownloadRepositoryImpl] (W5b — Worker-based
 * resumable download). queueDownload now ENQUEUES (fire-and-forget) and the
 * ranged streaming fetch + promote runs in resumeDownload (the Worker entry).
 * Covers: queue → QUEUED row + scheduler enqueued; resume → COMPLETED with
 * cached ciphertext + wrappedDek; resume from a partial; disk-full guards;
 * transient-failure retains the row; idempotency; refreshDownload (unchanged).
 */
class DownloadRepositoryImplTest {

    private val dispatchers = TestDispatcherProvider()
    private val dao = FakeDownloadDao()
    private val versionDao = FakeVersionDao()
    private val refreshBudgetDao = FakeRefreshBudgetDao()
    private val cache = FakeDownloadCacheStore()
    private val warmCache = NoopEditEnvelopeCacheStore()
    private val warmDao = NoopEditEnvelopeDao()
    private val scheduler = FakeBackgroundDownloadScheduler()
    private val diskProbe = FakeDiskSpaceProbe()

    private val fileId = "11111111-1111-1111-1111-111111111111"
    private val versionId = "22222222-2222-2222-2222-222222222222"
    private val displayName = "Report.pdf"

    private fun repo(api: DownloadApiService) = DownloadRepositoryImpl(
        apiService = api,
        downloadDao = dao,
        versionDao = versionDao,
        refreshBudgetDao = refreshBudgetDao,
        cacheStore = cache,
        editEnvelopeCacheStore = warmCache,
        editEnvelopeDao = warmDao,
        scheduler = scheduler,
        diskSpaceProbe = diskProbe,
        dispatchers = dispatchers,
    )

    // region observeRefreshingFileIds (#281)

    @Test
    fun `observeRefreshingFileIds projects only PENDING refresh rows to the fileId set`() = runTest {
        val repo = repo(FakeDownloadApiService(envelope = ByteArray(50)))
        // A PENDING refresh for fileId and a DONE refresh for another file.
        refreshBudgetDao.upsert(
            RefreshBudgetEntity(
                fileId = fileId,
                targetVersionId = "v-new",
                status = RefreshBudgetStatus.PENDING.name,
                lastRefreshAt = null,
                createdAt = 0L,
            ),
        )
        refreshBudgetDao.upsert(
            RefreshBudgetEntity(
                fileId = "33333333-3333-3333-3333-333333333333",
                targetVersionId = "v-old",
                status = RefreshBudgetStatus.DONE.name,
                lastRefreshAt = 1L,
                createdAt = 0L,
            ),
        )

        val refreshing = repo.observeRefreshingFileIds().first()

        // Only the PENDING row's fileId is in the set; DONE rows are excluded.
        assertEquals(setOf(fileId), refreshing)
    }

    @Test
    fun `observeRefreshingFileIds is empty when no refresh is pending`() = runTest {
        val repo = repo(FakeDownloadApiService(envelope = ByteArray(50)))

        val refreshing = repo.observeRefreshingFileIds().first()

        assertTrue(refreshing.isEmpty())
    }

    // endregion

    // region queueDownload — enqueue-and-return

    @Test
    fun `queueDownload persists a QUEUED row and schedules the worker`() = runTest {
        val repo = repo(FakeDownloadApiService(envelope = ByteArray(50)))

        val result = repo.queueDownload(fileId, versionId, displayName)

        assertIs<Result.Success<Unit>>(result)
        val row = dao.byFileId(fileId)!!
        assertEquals(DownloadState.QUEUED.name, row.state, "row starts QUEUED; the Worker flips to DOWNLOADING")
        assertEquals(displayName, row.displayName)
        assertContains(scheduler.enqueued, fileId to versionId)
    }

    @Test
    fun `queueDownload fails fast when disk is full and does not enqueue`() = runTest {
        diskProbe.available = 1L
        val repo = repo(FakeDownloadApiService(envelope = ByteArray(50)))

        val result = repo.queueDownload(fileId, versionId, displayName)

        assertIs<Result.Failure<DataError>>(result)
        assertEquals(DataError.Local.DISK_FULL, result.error)
        assertNull(dao.byFileId(fileId), "no row on a fail-fast disk check")
        assertTrue(scheduler.enqueued.isEmpty())
    }

    @Test
    fun `queueDownload is idempotent when already completed`() = runTest {
        seedCompleted()
        val repo = repo(FakeDownloadApiService(envelope = ByteArray(50)))

        val result = repo.queueDownload(fileId, versionId, displayName)

        assertIs<Result.Success<Unit>>(result)
        assertTrue(scheduler.enqueued.isEmpty(), "a completed file must not re-enqueue")
    }

    @Test
    fun `queueDownload re-enqueues an already-queued row to self-heal a dead Worker`() = runTest {
        // A QUEUED row may have no live Worker behind it (the Worker died, or a
        // no-op scheduler ran during a partial rollout). queueDownload must NOT
        // dead-end on it — it re-calls enqueueDownload (WorkManager KEEP dedups a
        // live Worker, recreates a missing one) so a re-tap heals the zombie
        // instead of being a silent no-op. It must NOT create a duplicate row or
        // fetch directly (the Worker owns the fetch).
        // Seed a row at an OLD version, then re-tap with a NEWER version param
        // (as if SSE advanced the server version mid-flight). The self-heal must
        // key the Worker on the ROW's version — that's what resumeDownload streams
        // into — not the param, or KEEP can't dedup and two Workers corrupt the
        // same .part (AEAD failure). Migrating to a new version is refreshDownload.
        val oldVersionId = "00000000-0000-0000-0000-0000000000aa"
        val newVersionId = "00000000-0000-0000-0000-0000000000bb"
        dao.upsert(queuedRow("seed").copy(versionId = oldVersionId))
        val api = FakeDownloadApiService(envelope = ByteArray(10))
        val repo = repo(api)

        val result = repo.queueDownload(fileId, newVersionId, displayName)

        assertIs<Result.Success<Unit>>(result)
        assertEquals(1, dao.observeAll().first().size, "must not create a duplicate row")
        assertEquals(0, api.getUrlCalls, "the Worker owns the fetch; queue must not fetch directly")
        assertTrue(
            scheduler.enqueued.contains(fileId to oldVersionId),
            "self-heal must re-enqueue keyed on the ROW's version, not the call param",
        )
        assertTrue(
            scheduler.enqueued.none { it == fileId to newVersionId },
            "keying on the param version would spawn a second un-deduped Worker",
        )
    }

    // endregion

    // region resumeDownload — streaming fetch + promote

    @Test
    fun `resumeDownload streams ciphertext to cache and completes with wrappedDek`() = runTest {
        val envelope = ByteArray(100) { it.toByte() }
        val api = FakeDownloadApiService(envelope = envelope, wrappedDek = "QkVFRkRFQUQ=")
        val repo = repo(api)
        repo.queueDownload(fileId, versionId, displayName)

        val result = repo.resumeDownload(fileId)

        assertIs<Result.Success<Unit>>(result)
        val row = dao.byFileId(fileId)!!
        assertEquals(DownloadState.COMPLETED.name, row.state)
        assertEquals("QkVFRkRFQUQ=", row.wrappedDek, "wrappedDek from /download-url persisted for offline decrypt")
        assertContentEquals(envelope, cache.read(fileId, versionId)!!, "full envelope promoted to the .bin")
    }

    @Test
    fun `resumeDownload resumes from an existing partial`() = runTest {
        val envelope = ByteArray(100) { it.toByte() }
        val api = FakeDownloadApiService(envelope = envelope)
        val repo = repo(api)
        repo.queueDownload(fileId, versionId, displayName)
        // Pre-seed half the envelope on the .part (a prior interrupted run).
        cache.appendPartial(fileId, versionId, envelope.copyOf(50))

        val result = repo.resumeDownload(fileId)

        assertIs<Result.Success<Unit>>(result)
        assertEquals(50L, api.lastStreamStart, "must resume from partialSize, not byte 0")
        assertContentEquals(envelope, cache.read(fileId, versionId)!!, "partial + remainder = full envelope")
    }

    @Test
    fun `resumeDownload marks FAILED when disk is insufficient`() = runTest {
        val repo = repo(FakeDownloadApiService(envelope = ByteArray(100)))
        repo.queueDownload(fileId, versionId, displayName)
        diskProbe.available = 1L

        val result = repo.resumeDownload(fileId)

        assertIs<Result.Failure<DataError>>(result)
        assertEquals(DataError.Local.DISK_FULL, result.error)
        assertEquals(DownloadState.FAILED.name, dao.byFileId(fileId)!!.state)
    }

    @Test
    fun `resumeDownload leaves the row DOWNLOADING on a transient url failure for worker retry`() = runTest {
        val api = FakeDownloadApiService(urlResult = Result.Failure(DataError.Remote.SERVER_ERROR))
        val repo = repo(api)
        repo.queueDownload(fileId, versionId, displayName)

        val result = repo.resumeDownload(fileId)

        assertIs<Result.Failure<DataError>>(result)
        assertEquals(
            DownloadState.DOWNLOADING.name,
            dao.byFileId(fileId)!!.state,
            "transient failure stays DOWNLOADING so the Worker retries (NOT terminal FAILED)",
        )
    }

    @Test
    fun `resumeDownload persists versionNumber from the versions cache`() = runTest {
        // The cached version's display number is resolved from the versions table
        // at the COMPLETED transition and surfaced on the row + DownloadStatus so
        // the Offline Files list can render "· v{N} ·".
        versionDao.seed(versionEntity(versionId, fileId, versionNumber = 7))
        val api = FakeDownloadApiService(envelope = ByteArray(100) { it.toByte() })
        val repo = repo(api)
        repo.queueDownload(fileId, versionId, displayName)

        assertIs<Result.Success<Unit>>(repo.resumeDownload(fileId))

        assertEquals(7, dao.byFileId(fileId)!!.versionNumber, "version number persisted on the row")
        assertEquals(
            7,
            repo.observeDownloads().first().single().versionNumber,
            "version number threaded into DownloadStatus",
        )
    }

    @Test
    fun `resumeDownload leaves versionNumber null when the version is not cached`() = runTest {
        // Best-effort: no versions row for this versionId → null, never blocks the
        // download (the row renders without the "· v{N} ·" segment).
        val api = FakeDownloadApiService(envelope = ByteArray(100) { it.toByte() })
        val repo = repo(api)
        repo.queueDownload(fileId, versionId, displayName)

        assertIs<Result.Success<Unit>>(repo.resumeDownload(fileId))

        assertEquals(DownloadState.COMPLETED.name, dao.byFileId(fileId)!!.state)
        assertNull(dao.byFileId(fileId)!!.versionNumber, "uncached version → null, download still completes")
    }

    // endregion

    @Test
    fun `evictDownload removes cache and row`() = runTest {
        val repo = repo(FakeDownloadApiService(envelope = ByteArray(40)))
        repo.queueDownload(fileId, versionId, displayName)
        repo.resumeDownload(fileId)

        repo.evictDownload(fileId)

        assertTrue(repo.observeDownloads().first().isEmpty())
        assertNull(cache.read(fileId, versionId))
    }

    @Test
    fun `cancelDownload drops the partial and the row`() = runTest {
        val repo = repo(FakeDownloadApiService(envelope = ByteArray(40)))
        repo.queueDownload(fileId, versionId, displayName)
        cache.appendPartial(fileId, versionId, ByteArray(10))

        repo.cancelDownload(fileId)

        assertNull(dao.byFileId(fileId))
        assertEquals(0L, cache.partialSize(fileId, versionId), "partial dropped on cancel")
        assertContains(scheduler.cancelled, fileId to versionId)
    }

    // region Phase I — refreshDownload (ADR-026 §5; unchanged by W5b)

    @Test
    fun `refreshDownload is a no-op success when no pin exists`() = runTest {
        val api = FakeDownloadApiService(envelope = ByteArray(10))
        val repo = repo(api)

        val result = repo.refreshDownload(fileId, "version-new")

        assertIs<Result.Success<Unit>>(result)
        assertEquals(0, api.getUrlCalls, "no pin → no network call")
        assertTrue(dao.observeAll().first().isEmpty())
    }

    @Test
    fun `refreshDownload is a no-op success when pin already at target version`() = runTest {
        seedCompleted()
        val api = FakeDownloadApiService(envelope = ByteArray(40))
        val repo = repo(api)

        val result = repo.refreshDownload(fileId, versionId)

        assertIs<Result.Success<Unit>>(result)
        assertEquals(0, api.getUrlCalls, "matching version → no fetch")
    }

    @Test
    fun `refreshDownload replaces the row with new version + drops the old cache file`() = runTest {
        seedCompleted(wrappedDek = "V1")
        cache.write(fileId, versionId, ByteArray(20) { 1 })

        val newVersion = "33333333-3333-3333-3333-333333333333"
        val fresh = ByteArray(30) { 2 }
        val api2 = FakeDownloadApiService(envelope = fresh, wrappedDek = "V2")
        val result = repo(api2).refreshDownload(fileId, newVersion)

        assertIs<Result.Success<Unit>>(result)
        val row = dao.byFileId(fileId)!!
        assertEquals(newVersion, row.versionId, "row's versionId moved forward")
        assertEquals("V2", row.wrappedDek, "wrappedDek refreshed")
        assertContentEquals(fresh, cache.read(fileId, newVersion)!!, "new ciphertext landed")
        assertNull(cache.read(fileId, versionId), "old version's bytes cleaned up")
    }

    @Test
    fun `refreshDownload persists the new version's versionNumber`() = runTest {
        seedCompleted(wrappedDek = "V1")
        cache.write(fileId, versionId, ByteArray(20) { 1 })
        val newVersion = "33333333-3333-3333-3333-333333333333"
        versionDao.seed(versionEntity(newVersion, fileId, versionNumber = 9))
        val api2 = FakeDownloadApiService(envelope = ByteArray(30) { 2 }, wrappedDek = "V2")

        assertIs<Result.Success<Unit>>(repo(api2).refreshDownload(fileId, newVersion))

        assertEquals(9, dao.byFileId(fileId)!!.versionNumber, "refreshed row carries the new version's number")
    }

    @Test
    fun `refreshDownload returns Failure on fetch error and leaves the existing pin intact`() = runTest {
        seedCompleted()
        val api2 = FakeDownloadApiService(urlResult = Result.Failure(DataError.Remote.SERVER_ERROR))

        val result = repo(api2).refreshDownload(fileId, "version-new")

        assertIs<Result.Failure<DataError>>(result)
        val row = dao.byFileId(fileId)!!
        assertEquals(versionId, row.versionId, "existing pin untouched on refresh failure")
        assertEquals(DownloadState.COMPLETED.name, row.state)
    }

    // endregion

    private suspend fun seedCompleted(wrappedDek: String = "QUJDRA==") {
        dao.upsert(
            queuedRow("seed").copy(
                state = DownloadState.COMPLETED.name,
                localCiphertextPath = "file://test/seed",
                wrappedDek = wrappedDek,
                bytesDownloaded = 1L,
                totalBytes = 1L,
                sizeBytes = 1L,
            ),
        )
    }

    private fun queuedRow(downloadId: String) = DownloadEntity(
        downloadId = downloadId,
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
}

private class FakeDownloadApiService(
    private val envelope: ByteArray = ByteArray(0),
    private val urlResult: Result<DownloadUrlInfo, DataError>? = null,
    private val wrappedDek: String = "QUJDRA==",
) : DownloadApiService(httpClient = NoopHttpClient) {

    var getUrlCalls = 0
        private set
    var lastStreamStart: Long = -1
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

    override fun fetchCiphertextRangeStreaming(
        url: String,
        startByte: Long,
    ): Flow<RangeEvent> {
        lastStreamStart = startByte
        val start = startByte.toInt().coerceIn(0, envelope.size)
        val slice = envelope.copyOfRange(start, envelope.size)
        return flow {
            emit(
                RangeEvent.Header(
                    isFullRestart = false,
                    totalLength = envelope.size.toLong(),
                    alreadyComplete = slice.isEmpty(),
                ),
            )
            if (slice.isNotEmpty()) emit(RangeEvent.Chunk(slice))
        }
    }
}

/** A throwaway HttpClient; the fake overrides every method that would use it. */
private val NoopHttpClient = HttpClient(MockEngine { respond("") })

private class FakeBackgroundDownloadScheduler : BackgroundDownloadScheduler {
    val enqueued = mutableListOf<Pair<String, String>>()
    val cancelled = mutableListOf<Pair<String, String>>()
    override suspend fun enqueueDownload(fileId: String, versionId: String) { enqueued += fileId to versionId }
    override suspend fun cancelDownload(fileId: String, versionId: String) { cancelled += fileId to versionId }
    override suspend fun cancelAllDownloads() = Unit
    override suspend fun rescheduleActiveWork() = Unit
}

private class FakeDiskSpaceProbe : DiskSpaceProbe {
    var available: Long = Long.MAX_VALUE
    override suspend fun availableBytes(): Long = available
}

private class FakeDownloadCacheStore : DownloadCacheStore {
    private val store = mutableMapOf<String, ByteArray>()
    private val partials = mutableMapOf<String, ByteArray>()
    private fun key(fileId: String, versionId: String) = "$fileId|$versionId"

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

    override suspend fun appendPartial(fileId: String, versionId: String, bytes: ByteArray) {
        val k = key(fileId, versionId)
        partials[k] = (partials[k] ?: ByteArray(0)) + bytes
    }

    override suspend fun partialSize(fileId: String, versionId: String): Long =
        partials[key(fileId, versionId)]?.size?.toLong() ?: 0L

    override suspend fun promotePartial(fileId: String, versionId: String): String {
        val k = key(fileId, versionId)
        partials.remove(k)?.let { store[k] = it }
        return "file://test/$fileId-$versionId"
    }

    override suspend fun deletePartial(fileId: String, versionId: String) {
        partials.remove(key(fileId, versionId))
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

    override suspend fun completedSizeBytes(): Long =
        rows.value.filter { it.state == DownloadState.COMPLETED.name }.sumOf { it.sizeBytes ?: 0L }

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
 * In-memory [RefreshBudgetDao] for the #281 `observeRefreshingFileIds` test.
 * `observePending` is a reactive view of every row at `PENDING` — exactly what
 * the repository projects to the refreshing-fileId set.
 */
private class FakeRefreshBudgetDao : RefreshBudgetDao {
    private val rows = MutableStateFlow<List<RefreshBudgetEntity>>(emptyList())

    override suspend fun upsert(entity: RefreshBudgetEntity) {
        rows.update { current -> current.filterNot { it.fileId == entity.fileId } + entity }
    }

    override suspend fun pending(): List<RefreshBudgetEntity> =
        rows.value.filter { it.status == RefreshBudgetStatus.PENDING.name }

    override fun observePending(): Flow<List<RefreshBudgetEntity>> =
        rows.map { list -> list.filter { it.status == RefreshBudgetStatus.PENDING.name } }

    override suspend fun byFileId(fileId: String): RefreshBudgetEntity? =
        rows.value.firstOrNull { it.fileId == fileId }

    override suspend fun markDone(fileId: String, lastRefreshAt: Long) {
        rows.update { current ->
            current.map {
                if (it.fileId == fileId) {
                    it.copy(status = RefreshBudgetStatus.DONE.name, lastRefreshAt = lastRefreshAt)
                } else {
                    it
                }
            }
        }
    }

    override suspend fun delete(fileId: String) {
        rows.update { current -> current.filterNot { it.fileId == fileId } }
    }
}

/**
 * In-memory [VersionDao] for the #162 Unit 4 version-label test. The repository
 * reads only [getById] to resolve a cached version's display number at the
 * COMPLETED transition; the rest of the interface is exercised only as needed
 * (a row is seeded via [seed] so `getById` returns it).
 */
private class FakeVersionDao : VersionDao {
    private val rows = mutableMapOf<String, VersionEntity>()

    fun seed(entity: VersionEntity) { rows[entity.versionId] = entity }

    override fun observeForFile(fileId: String): Flow<List<VersionEntity>> =
        MutableStateFlow(rows.values.filter { it.fileId == fileId })

    override suspend fun getForFile(fileId: String): List<VersionEntity> =
        rows.values.filter { it.fileId == fileId }

    override suspend fun getById(versionId: String): VersionEntity? = rows[versionId]

    override suspend fun upsert(entity: VersionEntity) { rows[entity.versionId] = entity }

    override suspend fun upsertAll(entities: List<VersionEntity>) {
        entities.forEach { rows[it.versionId] = it }
    }

    override suspend fun deleteByFileId(fileId: String) {
        rows.values.filter { it.fileId == fileId }.forEach { rows.remove(it.versionId) }
    }

    override suspend fun deleteByVersionId(versionId: String) { rows.remove(versionId) }

    override suspend fun replaceFor(fileId: String, entities: List<VersionEntity>) {
        deleteByFileId(fileId)
        upsertAll(entities)
    }
}

/** Builds a minimal [VersionEntity] for [versionId] carrying [versionNumber]. */
private fun versionEntity(
    versionId: String,
    fileId: String,
    versionNumber: Int,
) = VersionEntity(
    versionId = versionId,
    fileId = fileId,
    versionNumber = versionNumber,
    sizeBytes = 0L,
    plaintextSize = 0L,
    chunkSize = 64 * 1024,
    chunkCount = 1,
    createdAt = 0L,
    deviceName = null,
    isPinned = false,
    isCurrent = true,
    wrappedDek = "QUJDRA==",
)
