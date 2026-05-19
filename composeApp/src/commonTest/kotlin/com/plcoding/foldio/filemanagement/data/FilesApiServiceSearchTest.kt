package com.plcoding.foldio.filemanagement.data

import com.plcoding.foldio.core.domain.util.Result
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import io.ktor.utils.io.ByteReadChannel
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Pins AC-W6-023 / AC-W6-030: `GET /search` forwards the query and optionally
 * the parentId scope param.
 */
class FilesApiServiceSearchTest {

    @Test
    fun `search omits parentId from query when null - matches everywhere scope`() = runTest {
        var capturedQuery: String? = null
        val service = serviceCapturing { url -> capturedQuery = url.parameters.toString() }

        val result = service.search(query = "report", cursor = null, limit = 30, parentId = null)

        assertTrue(result is Result.Success)
        val q = requireNotNull(capturedQuery)
        assertTrue("q=report" in q, "expected q=report in $q")
        assertTrue("limit=30" in q, "expected limit=30 in $q")
        assertFalse(
            "parentId" in q,
            "parentId must be omitted when null — server treats absence as 'everywhere'. q=$q",
        )
    }

    @Test
    fun `search includes parentId in query when non-null - scopes to folder subtree`() = runTest {
        var capturedQuery: String? = null
        val service = serviceCapturing { url -> capturedQuery = url.parameters.toString() }

        service.search(
            query = "report",
            cursor = null,
            limit = 30,
            parentId = "folder-abc",
        )

        val q = requireNotNull(capturedQuery)
        assertTrue("q=report" in q, "expected q=report in $q")
        assertTrue("parentId=folder-abc" in q, "expected parentId=folder-abc in $q")
    }

    @Test
    fun `search forwards opaque cursor verbatim on subsequent pages`() = runTest {
        var capturedQuery: String? = null
        val service = serviceCapturing { url -> capturedQuery = url.parameters.toString() }

        service.search(
            query = "report",
            cursor = "page2-cursor",
            limit = 30,
            parentId = "folder-abc",
        )

        val q = requireNotNull(capturedQuery)
        assertTrue("cursor=page2-cursor" in q, "expected cursor in $q")
        assertTrue("parentId=folder-abc" in q, "parentId must persist across pages; q=$q")
    }

    @Test
    fun `search keeps q value verbatim - no client-side transformation`() = runTest {
        var capturedQuery: String? = null
        val service = serviceCapturing { url -> capturedQuery = url.parameters.toString() }

        service.search(
            query = "Mixed CASE WHITESPACE",
            cursor = null,
            limit = 30,
            parentId = null,
        )

        val q = requireNotNull(capturedQuery)
        // Ktor URL-encodes spaces as `+` in query params; the underlying value
        // is unchanged, which is what AC-W6-023 asserts.
        assertTrue(
            "q=Mixed+CASE+WHITESPACE" in q || "q=Mixed%20CASE%20WHITESPACE" in q,
            "client must not transform the query string; got q=$q",
        )
    }

    private fun serviceCapturing(
        capture: (io.ktor.http.Url) -> Unit,
    ): FilesApiService {
        val emptyList = """{"items":[],"nextCursor":null,"hasMore":false}"""
        val engine = MockEngine { request ->
            capture(request.url)
            respond(
                content = ByteReadChannel(emptyList),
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
}
