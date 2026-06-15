package com.plcoding.foldio.filemanagement.data

import androidx.paging.PagingSource
import com.plcoding.foldio.core.data.paging.DataErrorException
import com.plcoding.foldio.core.database.ItemDao
import com.plcoding.foldio.core.database.ItemEntity
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.http.HttpStatusCode
import io.ktor.http.Url
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import io.ktor.utils.io.ByteReadChannel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Pins the cursor + Room-warm-cache contract for the W7 standalone
 * Recents tab (AC-W7-017a / AC-W7-035 / ERR-005):
 *
 *   - Page 1 omits the cursor query param entirely; subsequent pages
 *     carry the opaque server cursor verbatim.
 *   - Terminal page (`hasMore=false`) sets `nextKey=null` so Paging stops.
 *   - Empty server response yields an empty `LoadResult.Page` with no
 *     `LoadResult.Error`.
 *   - Network failure surfaces as `LoadResult.Error(DataErrorException(...))`
 *     so Paging's LoadState.Error pipeline fires.
 *   - Successful pages upsert into [ItemDao] so the offline-cache surface
 *     (browser / move-picker) stays warm (AC-W7-035).
 */
class RecentsPagingSourceTest {

    @Test
    fun `load forwards no cursor on the initial page`() = runTest {
        val captured = mutableListOf<Url>()
        val service = serviceWith(
            capture = { captured += it },
            responses = listOf(PAGE_ONE_WITH_MORE),
        )
        val dao = RecordingItemDao()
        val source = RecentsPagingSource(filesApiService = service, itemDao = dao)

        val result = source.load(PagingSource.LoadParams.Refresh(null, 30, false))

        assertTrue(result is PagingSource.LoadResult.Page)
        assertEquals(1, captured.size)
        val params = captured[0].parameters.toString()
        assertTrue("cursor=" !in params, "initial page must omit cursor; params=$params")
        assertTrue("limit=30" in params, "limit must be forwarded; params=$params")
    }

    @Test
    fun `load forwards the server cursor on the append page`() = runTest {
        val captured = mutableListOf<Url>()
        val service = serviceWith(
            capture = { captured += it },
            responses = listOf(PAGE_ONE_WITH_MORE, PAGE_TWO_TERMINAL),
        )
        val dao = RecordingItemDao()
        val source = RecentsPagingSource(filesApiService = service, itemDao = dao)

        val page1 = source.load(PagingSource.LoadParams.Refresh(null, 30, false))
        assertTrue(page1 is PagingSource.LoadResult.Page)
        val nextKey = page1.nextKey
        assertNotNull(nextKey, "page 1 should expose a next cursor while hasMore=true")
        assertEquals("cursor-2", nextKey)

        val page2 = source.load(PagingSource.LoadParams.Append(nextKey, 30, false))
        assertTrue(page2 is PagingSource.LoadResult.Page)
        assertNull(page2.nextKey, "terminal page must report nextKey=null")

        assertEquals(2, captured.size)
        assertTrue("cursor=" !in captured[0].parameters.toString())
        assertTrue("cursor=cursor-2" in captured[1].parameters.toString())
    }

    @Test
    fun `empty server response yields an empty page without error`() = runTest {
        val service = serviceWith(
            capture = { },
            responses = listOf(EMPTY_TERMINAL),
        )
        val dao = RecordingItemDao()
        val source = RecentsPagingSource(filesApiService = service, itemDao = dao)

        val result = source.load(PagingSource.LoadParams.Refresh(null, 30, false))

        assertTrue(result is PagingSource.LoadResult.Page)
        assertTrue(result.data.isEmpty())
        assertNull(result.nextKey)
        assertEquals(0, dao.upsertedBatches.size, "empty page must not call upsertAll")
    }

    @Test
    fun `network failure surfaces as LoadResult Error wrapping DataErrorException`() = runTest {
        val engine = MockEngine { _ ->
            respond(
                content = ByteReadChannel(""),
                status = HttpStatusCode.InternalServerError,
                headers = headersOf("Content-Type" to listOf("application/json")),
            )
        }
        val service = FilesApiService(httpClientWith(engine))
        val source = RecentsPagingSource(filesApiService = service, itemDao = RecordingItemDao())

        val result = source.load(PagingSource.LoadParams.Refresh(null, 30, false))

        assertTrue(result is PagingSource.LoadResult.Error)
        assertTrue(result.throwable is DataErrorException)
    }

    @Test
    fun `successful page upserts items into the Room cache`() = runTest {
        val service = serviceWith(
            capture = { },
            responses = listOf(PAGE_ONE_WITH_MORE),
        )
        val dao = RecordingItemDao()
        val source = RecentsPagingSource(filesApiService = service, itemDao = dao)

        val result = source.load(PagingSource.LoadParams.Refresh(null, 30, false))
        assertTrue(result is PagingSource.LoadResult.Page)

        assertEquals(1, dao.upsertedBatches.size, "successful page must upsert once")
        assertEquals(1, dao.upsertedBatches[0].size)
        assertEquals("id-1", dao.upsertedBatches[0][0].id)
    }

    @Test
    fun `folders are excluded from the page but still warmed into the Room cache`() = runTest {
        val service = serviceWith(
            capture = { },
            responses = listOf(PAGE_MIXED_FOLDER_AND_FILE),
        )
        val dao = RecordingItemDao()
        val source = RecentsPagingSource(filesApiService = service, itemDao = dao)

        val result = source.load(PagingSource.LoadParams.Refresh(null, 30, false))
        assertTrue(result is PagingSource.LoadResult.Page)

        // Recents surfaces files only — the folder is dropped from the page.
        assertEquals(1, result.data.size)
        assertEquals("file-1", result.data[0].id)

        // ...but the cache is warmed with BOTH so the browser / move-picker
        // stay offline-readable.
        assertEquals(1, dao.upsertedBatches.size)
        assertEquals(setOf("folder-1", "file-1"), dao.upsertedBatches[0].map { it.id }.toSet())
    }

    @Test
    fun `getRefreshKey returns null so refresh restarts at page 1`() = runTest {
        val source = RecentsPagingSource(
            filesApiService = serviceWith({ }, listOf(EMPTY_TERMINAL)),
            itemDao = RecordingItemDao(),
        )
        val refreshKey = source.getRefreshKey(
            androidx.paging.PagingState(
                pages = emptyList(),
                anchorPosition = null,
                config = androidx.paging.PagingConfig(pageSize = 30),
                leadingPlaceholderCount = 0,
            )
        )
        assertNull(refreshKey)
    }

    private fun serviceWith(
        capture: (Url) -> Unit,
        responses: List<String>,
    ): FilesApiService {
        var idx = 0
        val engine = MockEngine { request ->
            capture(request.url)
            val body = responses[idx.coerceAtMost(responses.lastIndex)]
            idx++
            respond(
                content = ByteReadChannel(body),
                status = HttpStatusCode.OK,
                headers = headersOf("Content-Type" to listOf("application/json")),
            )
        }
        return FilesApiService(httpClientWith(engine))
    }

    private fun httpClientWith(engine: MockEngine): HttpClient =
        HttpClient(engine) {
            install(ContentNegotiation) {
                json(Json { ignoreUnknownKeys = true })
            }
        }

    private companion object {
        const val PAGE_ONE_WITH_MORE = """
            {
              "items": [
                {
                  "id": "id-1",
                  "type": "REGULAR",
                  "name": "report.pdf",
                  "parentId": "folder-abc",
                  "mimeType": "application/pdf",
                  "sizeBytes": 100,
                  "currentVersionId": "v-1",
                  "createdAt": "2026-05-07T10:00:00Z",
                  "updatedAt": "2026-05-07T10:00:00Z"
                }
              ],
              "nextCursor": "cursor-2",
              "hasMore": true
            }
        """

        const val PAGE_MIXED_FOLDER_AND_FILE = """
            {
              "items": [
                {
                  "id": "folder-1",
                  "type": "FOLDER",
                  "name": "Reports",
                  "parentId": null,
                  "mimeType": null,
                  "sizeBytes": 0,
                  "currentVersionId": null,
                  "createdAt": "2026-05-07T10:00:00Z",
                  "updatedAt": "2026-05-07T10:02:00Z"
                },
                {
                  "id": "file-1",
                  "type": "REGULAR",
                  "name": "report.pdf",
                  "parentId": "folder-1",
                  "mimeType": "application/pdf",
                  "sizeBytes": 100,
                  "currentVersionId": "v-1",
                  "createdAt": "2026-05-07T10:00:00Z",
                  "updatedAt": "2026-05-07T10:01:00Z"
                }
              ],
              "nextCursor": null,
              "hasMore": false
            }
        """

        const val PAGE_TWO_TERMINAL = """
            {
              "items": [],
              "nextCursor": null,
              "hasMore": false
            }
        """

        const val EMPTY_TERMINAL = """
            {
              "items": [],
              "nextCursor": null,
              "hasMore": false
            }
        """
    }
}

/**
 * Minimal DAO test double recording every `upsertAll` call so the test can
 * assert the Room-warm-cache side effect from [RecentsPagingSource].
 *
 * Every other method either returns an empty result or throws — the test
 * does not exercise those paths.
 */
private class RecordingItemDao : ItemDao {
    val upsertedBatches = mutableListOf<List<ItemEntity>>()

    override suspend fun upsertAll(items: List<ItemEntity>) {
        upsertedBatches += items
    }

    override fun pagingSourceByNameAsc(parentId: String?, filesOnly: Boolean, kindFilter: String?) = unsupported()
    override fun pagingSourceByNameDesc(parentId: String?, filesOnly: Boolean, kindFilter: String?) = unsupported()
    override fun pagingSourceByDateAsc(parentId: String?, filesOnly: Boolean, kindFilter: String?) = unsupported()
    override fun pagingSourceByDateDesc(parentId: String?, filesOnly: Boolean, kindFilter: String?) = unsupported()
    override fun pagingSourceBySizeAsc(parentId: String?, filesOnly: Boolean, kindFilter: String?) = unsupported()
    override fun pagingSourceBySizeDesc(parentId: String?, filesOnly: Boolean, kindFilter: String?) = unsupported()
    override fun pagingSourceByTypeAsc(parentId: String?, filesOnly: Boolean, kindFilter: String?) = unsupported()
    override fun pagingSourceByTypeDesc(parentId: String?, filesOnly: Boolean, kindFilter: String?) = unsupported()
    override suspend fun getByParentId(parentId: String?): List<ItemEntity> = emptyList()
    override fun observeFoldersByParentId(parentId: String?): Flow<List<ItemEntity>> = flowOf(emptyList())
    override suspend fun getById(id: String): ItemEntity? = null
    override suspend fun getRecents(limit: Int): List<ItemEntity> = emptyList()
    override suspend fun upsert(item: ItemEntity) = Unit
    override suspend fun deleteById(id: String) = Unit
    override suspend fun updateParentId(id: String, newParentId: String?) = Unit
    override suspend fun clearByParent(parentId: String?) = Unit
    override suspend fun countByParent(parentId: String?): Int = 0
    override suspend fun clearAll() = Unit

    private fun unsupported(): Nothing =
        throw UnsupportedOperationException("paging-source DAO method not used by RecentsPagingSourceTest")
}
