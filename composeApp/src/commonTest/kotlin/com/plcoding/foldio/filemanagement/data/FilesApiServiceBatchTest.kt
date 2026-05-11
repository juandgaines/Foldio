package com.plcoding.foldio.filemanagement.data

import com.plcoding.foldio.core.domain.util.Result
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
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
 * Pins UPG-002-026..029: sync batch endpoint contracts.
 *  - sync variants accept `itemIds` (not `fileIds`), return 204 No Content as Unit
 *
 * Async + poll variants and their domain plumbing were deleted in fix loop 1
 * for CRIT-001 (dead code — the routing threshold equalled the server cap, so
 * the async path was structurally unreachable). See
 * `docs/reviews/upg-002-r3-files-api-migration-code-review.md`.
 */
class FilesApiServiceBatchTest {

    @Test
    fun `batchDelete sync sends itemIds and parses 204 as Success`() = runTest {
        var capturedBody: String? = null
        var capturedPath: String? = null
        val service = serviceCapturing(status = HttpStatusCode.NoContent, body = "") { request ->
            capturedPath = request.url.encodedPath
            capturedBody = request.body.toByteArray().decodeToString()
        }

        val result = service.batchDelete(listOf("a", "b", "c"))

        assertTrue(result is Result.Success)
        assertEquals(Unit, result.data)
        assertTrue(
            "\"itemIds\"" in (capturedBody ?: ""),
            "expected itemIds field, got: $capturedBody",
        )
        assertTrue(
            "\"fileIds\"" !in (capturedBody ?: ""),
            "spec 002 originally said fileIds but R3 corrected to itemIds; got: $capturedBody",
        )
        assertTrue("/files/batch-delete" in (capturedPath ?: ""), "got: $capturedPath")
    }

    @Test
    fun `batchMove sync sends itemIds and targetParentId and parses 204 as Success`() = runTest {
        var capturedBody: String? = null
        val service = serviceCapturing(status = HttpStatusCode.NoContent, body = "") { request ->
            capturedBody = request.body.toByteArray().decodeToString()
        }

        val result = service.batchMove(itemIds = listOf("a"), targetParentId = "parent-1")

        assertTrue(result is Result.Success)
        val body = capturedBody ?: ""
        assertTrue("\"itemIds\"" in body, "expected itemIds, got: $body")
        assertTrue(
            "\"targetParentId\":\"parent-1\"" in body,
            "expected targetParentId in body, got: $body",
        )
    }

    private fun serviceCapturing(
        status: HttpStatusCode,
        body: String,
        capture: suspend (io.ktor.client.request.HttpRequestData) -> Unit,
    ): FilesApiService {
        val engine = MockEngine { request ->
            capture(request)
            respond(
                content = ByteReadChannel(body),
                status = status,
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
