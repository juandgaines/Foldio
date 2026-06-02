package com.plcoding.foldio.filemanagement.data

import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.filemanagement.data.dto.CopyFileRequest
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
import kotlin.test.assertIs
import kotlin.test.assertNull

/**
 * Pins the wire-shape contract for `POST /files/{id}/copy` and
 * `GET /files/copy-async/{operationId}` per `docs/backend-api/03-items.md`.
 *
 * Why this file exists: PR #186 declared `CopyFileResultDto` /
 * `FolderCopyAcceptedDto` against a spec-doc proposal rather than the live
 * backend, and the spec doc + backend drifted. Two device-test rounds
 * surfaced two separate `JsonConvertException` regressions — once on the
 * file path (`ad33ca3`), once on the folder path (this commit). Both
 * landed in production because no integration test exercised the actual
 * server payload shapes — only the request-side serialization.
 *
 * Each test below feeds a literal byte-for-byte copy of the spec's
 * documented response example into a Ktor `MockEngine` and asserts the
 * DTO parses without throwing. A future server-side schema rename will
 * break these tests at compile / test time instead of at user device-test
 * time.
 */
class FilesApiServiceCopyDtoTest {

    @Test
    fun `200 OK file copy parses the spec-documented shape`() = runTest {
        // Exact JSON from docs/backend-api/03-items.md L347-350.
        val body = """
            {
              "fileId": "ae476367-1234-5678-9abc-def012345678",
              "versionId": "55555555-aaaa-bbbb-cccc-dddddddddddd",
              "createdAt": "2026-05-07T10:00:00Z"
            }
        """.trimIndent()
        val service = serviceReturning(status = HttpStatusCode.OK, body = body)

        val result = service.copyFile(
            sourceFileId = "src-1",
            request = CopyFileRequest(),
        )

        assertIs<Result.Success<CopyFileApiOutcome>>(result)
        val outcome = assertIs<CopyFileApiOutcome.Sync>(result.data)
        assertEquals("ae476367-1234-5678-9abc-def012345678", outcome.dto.fileId)
        assertEquals("55555555-aaaa-bbbb-cccc-dddddddddddd", outcome.dto.versionId)
        assertEquals("2026-05-07T10:00:00Z", outcome.dto.createdAt)
    }

    @Test
    fun `202 Accepted folder copy parses the spec-documented shape`() = runTest {
        // Exact JSON from docs/backend-api/03-items.md L355-361.
        val body = """
            {
              "operationId": "11111111-2222-3333-4444-555555555555",
              "status": "IN_PROGRESS",
              "totalItems": 42,
              "parentId": "99999999-8888-7777-6666-555555555555",
              "createdAt": "2026-05-07T10:00:00Z"
            }
        """.trimIndent()
        val service = serviceReturning(status = HttpStatusCode.Accepted, body = body)

        val result = service.copyFile(
            sourceFileId = "src-folder",
            request = CopyFileRequest(),
        )

        assertIs<Result.Success<CopyFileApiOutcome>>(result)
        val outcome = assertIs<CopyFileApiOutcome.Async>(result.data)
        assertEquals("11111111-2222-3333-4444-555555555555", outcome.dto.operationId)
        assertEquals("IN_PROGRESS", outcome.dto.status)
        assertEquals(42, outcome.dto.totalItems)
        assertEquals("99999999-8888-7777-6666-555555555555", outcome.dto.parentId)
        assertEquals("2026-05-07T10:00:00Z", outcome.dto.createdAt)
    }

    @Test
    fun `202 Accepted folder copy parses null parentId for root destination`() = runTest {
        // Same shape but with parentId=null, exercising the root-destination
        // path (no destination folder; paste-to-root).
        val body = """
            {
              "operationId": "op-1",
              "status": "IN_PROGRESS",
              "totalItems": 1,
              "parentId": null,
              "createdAt": "2026-05-07T10:00:00Z"
            }
        """.trimIndent()
        val service = serviceReturning(status = HttpStatusCode.Accepted, body = body)

        val result = service.copyFile(
            sourceFileId = "src-folder",
            request = CopyFileRequest(parentId = null),
        )

        assertIs<Result.Success<CopyFileApiOutcome>>(result)
        val outcome = assertIs<CopyFileApiOutcome.Async>(result.data)
        assertNull(outcome.dto.parentId)
    }

    @Test
    fun `copy-async poll parses the in-progress shape from the spec`() = runTest {
        // Live IN_PROGRESS shape per docs/backend-api/03-items.md L406 ("would
        // show processedItems + failedItems < totalItems, status: IN_PROGRESS,
        // completedAt: null, failureKind: null").
        val body = """
            {
              "operationId": "op-1",
              "status": "IN_PROGRESS",
              "totalItems": 42,
              "processedItems": 25,
              "failedItems": 0,
              "parentId": "dest-1",
              "createdAt": "2026-05-07T10:00:00Z",
              "completedAt": null,
              "failureKind": null,
              "errorCode": null,
              "failedItemsDetail": []
            }
        """.trimIndent()
        val service = serviceReturning(status = HttpStatusCode.OK, body = body)

        val result = service.getCopyAsyncStatus(operationId = "op-1")

        assertIs<Result.Success<*>>(result)
        val dto = result.data as com.plcoding.foldio.filemanagement.data.dto.FolderCopyStatusDto
        assertEquals("op-1", dto.operationId)
        assertEquals("IN_PROGRESS", dto.status)
        assertEquals(42, dto.totalItems)
        assertEquals(25, dto.processedItems)
        assertEquals(0, dto.failedItems)
        assertEquals("dest-1", dto.parentId)
        assertNull(dto.completedAt)
        assertNull(dto.failureKind)
        assertNull(dto.errorCode)
        assertEquals(0, dto.failedItemsDetail.size)
    }

    @Test
    fun `copy-async poll parses a terminal PARTIAL failure with per-item detail`() = runTest {
        // Exact JSON from docs/backend-api/03-items.md L388-404 (the PARTIAL
        // failure example showing both failureKind + failedItemsDetail).
        val body = """
            {
              "operationId": "op-1",
              "status": "FAILED",
              "totalItems": 42,
              "processedItems": 30,
              "failedItems": 12,
              "parentId": "dest-1",
              "createdAt": "2026-05-07T10:00:00Z",
              "completedAt": "2026-05-07T10:05:22Z",
              "failureKind": "PARTIAL",
              "errorCode": null,
              "failedItemsDetail": [
                { "itemId": "bad-1", "errorCode": "FILE_QUOTA_EXCEEDED", "name": "report.pdf" }
              ]
            }
        """.trimIndent()
        val service = serviceReturning(status = HttpStatusCode.OK, body = body)

        val result = service.getCopyAsyncStatus(operationId = "op-1")

        assertIs<Result.Success<*>>(result)
        val dto = result.data as com.plcoding.foldio.filemanagement.data.dto.FolderCopyStatusDto
        assertEquals("FAILED", dto.status)
        assertEquals("PARTIAL", dto.failureKind)
        assertEquals(1, dto.failedItemsDetail.size)
        val failed = dto.failedItemsDetail.first()
        assertEquals("bad-1", failed.itemId)
        assertEquals("FILE_QUOTA_EXCEEDED", failed.errorCode)
        assertEquals("report.pdf", failed.name)
    }

    private fun serviceReturning(
        status: HttpStatusCode,
        body: String,
    ): FilesApiService {
        val engine = MockEngine { _ ->
            respond(
                content = ByteReadChannel(body),
                status = status,
                headers = headersOf("Content-Type" to listOf("application/json")),
            )
        }
        val client = HttpClient(engine) {
            install(ContentNegotiation) {
                // Production HttpClient also uses ignoreUnknownKeys = true via
                // HttpClientFactory; mirror that here so the test exercises
                // the same forgiveness contract (a future server-added field
                // doesn't break clients).
                json(Json { ignoreUnknownKeys = true })
            }
        }
        return FilesApiService(client)
    }
}
