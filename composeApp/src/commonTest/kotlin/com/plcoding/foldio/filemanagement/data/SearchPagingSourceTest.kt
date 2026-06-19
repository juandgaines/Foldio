package com.plcoding.foldio.filemanagement.data

import androidx.paging.PagingSource
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.http.HttpStatusCode
import io.ktor.http.Parameters
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import io.ktor.utils.io.ByteReadChannel
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Pins AC-W6-030 cursor + parentId propagation: every page request issued by
 * a single [SearchPagingSource] must carry the same parentId, and pages walk
 * forward via the opaque server cursor.
 */
class SearchPagingSourceTest {

    @Test
    fun `load forwards parentId on the initial page request`() = runTest {
        val capturedQueries = mutableListOf<Parameters>()
        val service = serviceWith(
            capture = { url -> capturedQueries += url.parameters },
            responses = listOf(PAGE_ONE_WITH_MORE),
        )

        val source = SearchPagingSource(
            query = "report",
            filesApiService = service,
            parentId = "folder-abc",
        )

        val result = source.load(PagingSource.LoadParams.Refresh(null, 30, false))

        assertTrue(result is PagingSource.LoadResult.Page)
        assertEquals(1, capturedQueries.size)
        assertEquals("folder-abc", capturedQueries[0]["parentId"])
        assertEquals("report", capturedQueries[0]["q"])
    }

    @Test
    fun `load forwards parentId on subsequent append page with cursor`() = runTest {
        val capturedQueries = mutableListOf<Parameters>()
        val service = serviceWith(
            capture = { url -> capturedQueries += url.parameters },
            responses = listOf(PAGE_ONE_WITH_MORE, PAGE_TWO_TERMINAL),
        )

        val source = SearchPagingSource(
            query = "report",
            filesApiService = service,
            parentId = "folder-abc",
        )

        val page1 = source.load(PagingSource.LoadParams.Refresh(null, 30, false))
        assertTrue(page1 is PagingSource.LoadResult.Page)
        val nextKey = page1.nextKey
        assertNotNull(nextKey, "page 1 should expose a next cursor while hasMore=true")

        val page2 = source.load(PagingSource.LoadParams.Append(nextKey, 30, false))
        assertTrue(page2 is PagingSource.LoadResult.Page)
        assertEquals(null, page2.nextKey, "terminal page must report nextKey=null")

        assertEquals(2, capturedQueries.size)
        // Same parentId on both requests — the scope is stable across pages.
        assertEquals("folder-abc", capturedQueries[0]["parentId"])
        assertEquals("folder-abc", capturedQueries[1]["parentId"])
        // Cursor only on the append.
        assertNull(capturedQueries[0]["cursor"])
        assertEquals("cursor-2", capturedQueries[1]["cursor"])
    }

    @Test
    fun `load omits parentId when scope is everywhere`() = runTest {
        val capturedQueries = mutableListOf<Parameters>()
        val service = serviceWith(
            capture = { url -> capturedQueries += url.parameters },
            responses = listOf(PAGE_TWO_TERMINAL),
        )

        val source = SearchPagingSource(
            query = "report",
            filesApiService = service,
            parentId = null,
        )

        val result = source.load(PagingSource.LoadParams.Refresh(null, 30, false))
        assertTrue(result is PagingSource.LoadResult.Page)
        assertNull(
            capturedQueries[0]["parentId"],
            "parentId must be omitted for Everywhere scope; q=${capturedQueries[0]}",
        )
    }

    @Test
    fun `load returns empty page without hitting the network when query is blank`() = runTest {
        val capturedQueries = mutableListOf<Parameters>()
        val service = serviceWith(
            capture = { url -> capturedQueries += url.parameters },
            responses = listOf(PAGE_TWO_TERMINAL),
        )

        val source = SearchPagingSource(
            query = "   ",
            filesApiService = service,
            parentId = "folder-abc",
        )

        val result = source.load(PagingSource.LoadParams.Refresh(null, 30, false))
        assertTrue(result is PagingSource.LoadResult.Page)
        assertTrue(result.data.isEmpty())
        assertTrue(capturedQueries.isEmpty(), "blank query must not hit the network")
    }

    private fun serviceWith(
        capture: (io.ktor.http.Url) -> Unit,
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
        val client = HttpClient(engine) {
            install(ContentNegotiation) {
                json(Json { ignoreUnknownKeys = true })
            }
        }
        return FilesApiService(client)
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

        const val PAGE_TWO_TERMINAL = """
            {
              "items": [],
              "nextCursor": null,
              "hasMore": false
            }
        """
    }
}
