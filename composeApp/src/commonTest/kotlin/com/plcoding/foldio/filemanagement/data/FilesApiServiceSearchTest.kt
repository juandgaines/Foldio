package com.plcoding.foldio.filemanagement.data

import com.plcoding.foldio.core.domain.util.Result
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
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Pins AC-W6-023 / AC-W6-030: `GET /search` forwards the query and optionally
 * the parentId scope param.
 */
class FilesApiServiceSearchTest {

    @Test
    fun `search omits parentId from query when null - matches everywhere scope`() = runTest {
        var captured: Parameters? = null
        val service = serviceCapturing { url -> captured = url.parameters }

        val result = service.search(query = "report", cursor = null, limit = 30, parentId = null)

        assertTrue(result is Result.Success)
        val q = requireNotNull(captured)
        assertEquals("report", q["q"], "expected q=report in $q")
        assertEquals("30", q["limit"], "expected limit=30 in $q")
        assertNull(
            q["parentId"],
            "parentId must be omitted when null — server treats absence as 'everywhere'. q=$q",
        )
    }

    @Test
    fun `search includes parentId in query when non-null - scopes to folder subtree`() = runTest {
        var captured: Parameters? = null
        val service = serviceCapturing { url -> captured = url.parameters }

        service.search(
            query = "report",
            cursor = null,
            limit = 30,
            parentId = "folder-abc",
        )

        val q = requireNotNull(captured)
        assertEquals("report", q["q"], "expected q=report in $q")
        assertEquals("folder-abc", q["parentId"], "expected parentId=folder-abc in $q")
    }

    @Test
    fun `search forwards opaque cursor verbatim on subsequent pages`() = runTest {
        var captured: Parameters? = null
        val service = serviceCapturing { url -> captured = url.parameters }

        service.search(
            query = "report",
            cursor = "page2-cursor",
            limit = 30,
            parentId = "folder-abc",
        )

        val q = requireNotNull(captured)
        assertEquals("page2-cursor", q["cursor"], "expected cursor in $q")
        assertEquals("folder-abc", q["parentId"], "parentId must persist across pages; q=$q")
    }

    @Test
    fun `search keeps q value verbatim - no client-side transformation`() = runTest {
        var captured: Parameters? = null
        val service = serviceCapturing { url -> captured = url.parameters }

        service.search(
            query = "Mixed CASE WHITESPACE",
            cursor = null,
            limit = 30,
            parentId = null,
        )

        val q = requireNotNull(captured)
        // Assert the decoded value is verbatim — the client applies no
        // trim/lowercase/normalisation. Wire-level `+` vs `%20` encoding is a
        // Ktor detail, not a client transformation. (AC-W6-023)
        assertEquals(
            "Mixed CASE WHITESPACE",
            q["q"],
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
