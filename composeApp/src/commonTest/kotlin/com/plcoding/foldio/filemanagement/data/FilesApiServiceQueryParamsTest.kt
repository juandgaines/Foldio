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
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Pins UPG-002-012: getItems forwards sort/order/kind to `GET /files`.
 * Kind is omitted from the query string when null so the server includes
 * folders in the result.
 */
class FilesApiServiceQueryParamsTest {

    @Test
    fun `getItems sends sort and order and kind on the query string`() = runTest {
        var capturedQuery: String? = null
        val service = serviceCapturing { url -> capturedQuery = url.parameters.toString() }

        val result = service.getItems(
            parentId = "p-1",
            cursor = null,
            limit = 20,
            sort = "date",
            order = "desc",
            kind = "IMAGE",
        )

        assertTrue(result is Result.Success)
        val q = requireNotNull(capturedQuery)
        assertTrue("sort=date" in q, "expected sort=date in $q")
        assertTrue("order=desc" in q, "expected order=desc in $q")
        assertTrue("kind=IMAGE" in q, "expected kind=IMAGE in $q")
        assertTrue("parentId=p-1" in q, "expected parentId=p-1 in $q")
        assertTrue("limit=20" in q, "expected limit=20 in $q")
    }

    @Test
    fun `getItems omits kind from query string when null`() = runTest {
        var capturedQuery: String? = null
        val service = serviceCapturing { url -> capturedQuery = url.parameters.toString() }

        service.getItems(
            parentId = null,
            cursor = null,
            limit = 20,
            sort = "name",
            order = "asc",
            kind = null,
        )

        val q = requireNotNull(capturedQuery)
        assertTrue(
            "kind" !in q,
            "kind must not appear when null — null means All, including folders. q=$q",
        )
    }

    @Test
    fun `getItems uses default sort name and order asc when caller omits them`() = runTest {
        // Back-compat assertion (UPG-002-013): existing call sites that only
        // pass parentId continue to work and produce a sensible request.
        var capturedQuery: String? = null
        val service = serviceCapturing { url -> capturedQuery = url.parameters.toString() }

        service.getItems(parentId = null, cursor = null, limit = 20)

        val q = requireNotNull(capturedQuery)
        assertTrue("sort=name" in q)
        assertTrue("order=asc" in q)
        assertTrue("kind" !in q)
    }

    @Test
    fun `getItems omits parentId from query when null - matches root listing contract`() = runTest {
        var capturedQuery: String? = null
        val service = serviceCapturing { url -> capturedQuery = url.parameters.toString() }

        service.getItems(parentId = null, cursor = null, limit = 20)
        val q = requireNotNull(capturedQuery)
        assertTrue("parentId" !in q, "root-level list omits parentId; q=$q")
    }

    // #106: force literal server JSON (with the new breadcrumb array) through the
    // prod deserializer — guards against DTO drift the way other wire tests do.
    @Test
    fun `getItems deserializes the breadcrumb trail from the response envelope`() = runTest {
        val json = """
            {
              "items": [],
              "nextCursor": null,
              "hasMore": false,
              "breadcrumb": [
                { "id": "a", "name": "Projects" },
                { "id": "b", "name": "Q2" }
              ]
            }
        """.trimIndent()
        val result = serviceReturning(json).getItems(parentId = "b", cursor = null, limit = 20)

        assertTrue(result is Result.Success)
        val crumbs = (result as Result.Success).data.breadcrumb
        assertEquals(listOf("a", "b"), crumbs.map { it.id })
        assertEquals(listOf("Projects", "Q2"), crumbs.map { it.name })
    }

    @Test
    fun `getItems tolerates a response with no breadcrumb field`() = runTest {
        val result = serviceReturning("""{"items":[],"nextCursor":null,"hasMore":false}""")
            .getItems(parentId = null, cursor = null, limit = 20)

        assertTrue(result is Result.Success)
        assertTrue((result as Result.Success).data.breadcrumb.isEmpty())
    }

    private fun serviceReturning(json: String): FilesApiService {
        val engine = MockEngine {
            respond(
                content = ByteReadChannel(json),
                status = HttpStatusCode.OK,
                headers = headersOf("Content-Type" to listOf("application/json")),
            )
        }
        val client = HttpClient(engine) {
            install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true }) }
        }
        return FilesApiService(client)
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
