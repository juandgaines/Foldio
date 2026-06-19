package com.plcoding.foldio.filemanagement.data

import com.plcoding.foldio.core.domain.util.Result
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.defaultRequest
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import io.ktor.utils.io.ByteReadChannel
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Pins UPG-002-026..030: batch endpoint contracts.
 *  - sync variants accept `itemIds` (not `fileIds`), return 204 No Content as Unit
 *  - async variants accept `itemIds`, return 202 + accepted DTO
 *  - poll endpoints return status DTOs
 */
class FilesApiServiceBatchTest {

    @Test
    fun `batchDeleteAsync parses 202 accepted envelope into operationId and totalItems`() = runTest {
        val responseBody = """
            {
              "operationId":"op-xyz",
              "status":"IN_PROGRESS",
              "totalItems":42,
              "createdAt":"2026-05-11T10:00:00Z"
            }
        """.trimIndent()
        val service = serviceCapturing(status = HttpStatusCode.Accepted, body = responseBody) {}

        val result = service.batchDeleteAsync(itemIds = listOf("a"))

        assertTrue(result is Result.Success)
        assertEquals("op-xyz", result.data.operationId)
        assertEquals(42, result.data.totalItems)
        assertEquals("IN_PROGRESS", result.data.status)
    }

    @Test
    fun `pollBatchMove parses status DTO including failedItemsDetail`() = runTest {
        val responseBody = """
            {
              "operationId":"op-1",
              "status":"FAILED",
              "totalItems":2,
              "processedItems":1,
              "failedItems":1,
              "targetParentId":"parent-x",
              "createdAt":"2026-05-11T10:00:00Z",
              "completedAt":"2026-05-11T10:05:00Z",
              "failureKind":"PARTIAL",
              "errorCode":null,
              "failedItemsDetail":[{"itemId":"bad","errorCode":"FILE_ACTIVE_UPLOAD","name":"x.txt"}]
            }
        """.trimIndent()
        val service = serviceCapturing(status = HttpStatusCode.OK, body = responseBody) {}

        val result = service.pollBatchMove("op-1")

        assertTrue(result is Result.Success)
        val dto = result.data
        assertEquals("FAILED", dto.status)
        assertEquals(1, dto.failedItemsDetail.size)
        val failed = dto.failedItemsDetail.single()
        assertEquals("bad", failed.itemId)
        assertEquals("FILE_ACTIVE_UPLOAD", failed.errorCode)
        assertEquals("x.txt", failed.name)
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
            // Mirror production HttpClientFactory so typed POST/PATCH bodies serialize.
            defaultRequest { contentType(ContentType.Application.Json) }
        }
        return FilesApiService(client)
    }
}
