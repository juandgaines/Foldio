package com.plcoding.foldio.downloads.data

import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.core.test.TestDispatcherProvider
import com.plcoding.foldio.downloads.data.database.DownloadDao
import com.plcoding.foldio.downloads.data.database.DownloadEntity
import com.plcoding.foldio.downloads.domain.DownloadState
import com.plcoding.foldio.downloads.domain.DownloadUrlInfo
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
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

    private val fileId = "11111111-1111-1111-1111-111111111111"
    private val versionId = "22222222-2222-2222-2222-222222222222"

    private fun repo(api: DownloadApiService) = DownloadRepositoryImpl(
        apiService = api,
        downloadDao = dao,
        cacheStore = cache,
        dispatchers = dispatchers,
    )

    @Test
    fun `queueDownload caches ciphertext and observes COMPLETED`() = runTest {
        val envelope = ByteArray(100) { it.toByte() }
        val repo = repo(FakeDownloadApiService(envelope = envelope))

        val result = repo.queueDownload(fileId, versionId)

        assertIs<Result.Success<Unit>>(result)
        val statuses = repo.observeDownloads().first()
        assertEquals(1, statuses.size)
        assertEquals(DownloadState.COMPLETED, statuses[0].state)
        assertEquals(fileId, statuses[0].fileId)
        // Ciphertext is cached at rest.
        assertContentEquals(envelope, cache.read(fileId, versionId)!!)
    }

    @Test
    fun `queueDownload is idempotent when already completed`() = runTest {
        val api = FakeDownloadApiService(envelope = ByteArray(50))
        val repo = repo(api)

        repo.queueDownload(fileId, versionId)
        val callsAfterFirst = api.getUrlCalls
        repo.queueDownload(fileId, versionId)

        assertEquals(callsAfterFirst, api.getUrlCalls, "second queue must not re-fetch")
        assertEquals(1, dao.observeAll().first().size)
    }

    @Test
    fun `evictDownload removes cache and row`() = runTest {
        val repo = repo(FakeDownloadApiService(envelope = ByteArray(40)))
        repo.queueDownload(fileId, versionId)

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

        val result = repo.queueDownload(fileId, versionId)

        assertIs<Result.Failure<DataError>>(result)
        val statuses = repo.observeDownloads().first()
        assertEquals(DownloadState.FAILED, statuses.single().state)
        assertNull(cache.read(fileId, versionId))
    }

    private fun <T> assertContentEquals(expected: ByteArray, actual: ByteArray) {
        assertEquals(expected.size, actual.size)
        assertTrue(expected.contentEquals(actual))
    }
}

private class FakeDownloadApiService(
    private val envelope: ByteArray = ByteArray(0),
    private val urlResult: Result<DownloadUrlInfo, DataError>? = null,
) : DownloadApiService(httpClient = NoopHttpClient) {

    var getUrlCalls = 0
        private set

    override suspend fun getDownloadUrl(
        fileId: String,
        versionId: String,
    ): Result<DownloadUrlInfo, DataError> {
        getUrlCalls++
        return urlResult ?: Result.Success(
            DownloadUrlInfo(url = "https://s3.test/blob", expiresAt = Instant.fromEpochSeconds(0)),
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

    override suspend fun write(fileId: String, versionId: String, envelope: ByteArray): String {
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

    override suspend fun delete(fileId: String) {
        rows.update { current -> current.filterNot { it.fileId == fileId } }
    }
}
