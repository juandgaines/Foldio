package com.plcoding.foldio.upload.data

import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.upload.data.dto.InitiateUploadRequest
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
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * #299 — pins the `409 STORAGE_QUOTA_EXCEEDED` details parsing + `GET /uploads`
 * decoding through the PRODUCTION deserializers (wire-DTO-drift rule). The JSON
 * fixtures are copied verbatim from `docs/backend-api/04-upload-flow.md`.
 */
class UploadApiServiceQuotaTest {

    private val request = InitiateUploadRequest.build(
        fileId = "f-1",
        versionId = "v-1",
        fileName = "report.pdf",
        plaintextSize = 52428800,
        mimeType = "application/pdf",
        parentId = null,
        chunkSize = com.plcoding.foldio.core.domain.crypto.ChunkCipher.CHUNK_SIZE_BYTES,
        ciphertextSha256 = "a".repeat(64),
        wrappedDek = "d2VsbA==",
    )

    private fun serviceReturning(status: HttpStatusCode, body: String): UploadApiService {
        val engine = MockEngine {
            respond(
                content = ByteReadChannel(body),
                status = status,
                headers = headersOf("Content-Type" to listOf("application/json")),
            )
        }
        val client = HttpClient(engine) {
            install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true }) }
        }
        return UploadApiService(client)
    }

    @Test
    fun `409 STORAGE_QUOTA_EXCEEDED parses all five details fields`() = runTest {
        // Reclaimable case (storedBytes < quotaBytes, reclaimableBytes > 0).
        val service = serviceReturning(
            HttpStatusCode.Conflict,
            """
            {
              "code": "STORAGE_QUOTA_EXCEEDED",
              "message": "Upload would exceed your storage quota",
              "details": {
                "quotaBytes": 10737418240,
                "storedBytes": 9000000000,
                "reservedBytes": 1500000000,
                "requestedBytes": 52428872,
                "reclaimableBytes": 1500000000
              }
            }
            """.trimIndent(),
        )

        val result = service.initiate(request)

        assertTrue(result is Result.Failure, "expected failure, got $result")
        val error = result.error
        assertTrue(error is UploadErrorCode.StorageQuotaExceeded)
        val details = error.details
        assertTrue(details != null, "expected details, got null")
        assertEquals(10737418240, details.quotaBytes)
        assertEquals(9000000000, details.storedBytes)
        assertEquals(1500000000, details.reservedBytes)
        assertEquals(52428872, details.requestedBytes)
        assertEquals(1500000000, details.reclaimableBytes)
        // storedBytes < quotaBytes → not genuinely full; reclaimable.
        assertEquals(false, details.isGenuinelyFull)
        assertEquals(true, details.isReclaimable)
    }

    @Test
    fun `409 STORAGE_QUOTA_EXCEEDED genuinely-full sets isGenuinelyFull`() = runTest {
        val service = serviceReturning(
            HttpStatusCode.Conflict,
            """
            {
              "code": "STORAGE_QUOTA_EXCEEDED",
              "message": "full",
              "details": {
                "quotaBytes": 10737418240,
                "storedBytes": 10737418240,
                "reservedBytes": 0,
                "requestedBytes": 52428872,
                "reclaimableBytes": 0
              }
            }
            """.trimIndent(),
        )

        val result = service.initiate(request)

        assertTrue(result is Result.Failure)
        val error = result.error
        assertTrue(error is UploadErrorCode.StorageQuotaExceeded)
        val details = error.details!!
        assertEquals(true, details.isGenuinelyFull)
        assertEquals(false, details.isReclaimable)
    }

    @Test
    fun `409 STORAGE_QUOTA_EXCEEDED with null details yields null details`() = runTest {
        val service = serviceReturning(
            HttpStatusCode.Conflict,
            """{"code":"STORAGE_QUOTA_EXCEEDED","message":"full","details":null}""",
        )

        val result = service.initiate(request)

        assertTrue(result is Result.Failure)
        val error = result.error
        assertTrue(error is UploadErrorCode.StorageQuotaExceeded)
        assertNull(error.details)
    }

    @Test
    fun `409 STORAGE_QUOTA_EXCEEDED with partial details defaults missing to zero`() = runTest {
        // Only two of the five fields present — the rest default to 0, no crash.
        val service = serviceReturning(
            HttpStatusCode.Conflict,
            """
            {
              "code": "STORAGE_QUOTA_EXCEEDED",
              "message": "full",
              "details": { "quotaBytes": 10737418240, "storedBytes": 9000000000 }
            }
            """.trimIndent(),
        )

        val result = service.initiate(request)

        assertTrue(result is Result.Failure)
        val error = result.error
        assertTrue(error is UploadErrorCode.StorageQuotaExceeded)
        val details = error.details!!
        assertEquals(10737418240, details.quotaBytes)
        assertEquals(9000000000, details.storedBytes)
        assertEquals(0, details.reservedBytes)
        assertEquals(0, details.requestedBytes)
        assertEquals(0, details.reclaimableBytes)
    }

    @Test
    fun `409 FILE_DUPLICATE_NAME parses the existing-file details`() = runTest {
        val service = serviceReturning(
            HttpStatusCode.Conflict,
            """
            {
              "code": "FILE_DUPLICATE_NAME",
              "message": "A file with this name already exists",
              "details": {
                "existingFileId": "file-abc",
                "existingName": "report.pdf",
                "currentVersionId": "ver-123",
                "size": 52428800
              }
            }
            """.trimIndent(),
        )

        val result = service.initiate(request)

        assertTrue(result is Result.Failure, "expected failure, got $result")
        val error = result.error
        assertTrue(error is UploadErrorCode.DuplicateName, "expected DuplicateName, got $error")
        assertEquals("file-abc", error.existingFileId)
        assertEquals("report.pdf", error.existingName)
        assertEquals("ver-123", error.currentVersionId)
        assertEquals(52428800, error.sizeBytes)
    }

    @Test
    fun `409 FILE_DUPLICATE_NAME without existingFileId falls back to generic conflict`() = runTest {
        val service = serviceReturning(
            HttpStatusCode.Conflict,
            """{"code":"FILE_DUPLICATE_NAME","message":"dup","details":null}""",
        )

        val result = service.initiate(request)

        assertTrue(result is Result.Failure)
        // No existingFileId → can't drive the dialog → generic CONFLICT, not DuplicateName.
        assertTrue(result.error !is UploadErrorCode.DuplicateName, "got ${result.error}")
    }

    @Test
    fun `GET uploads decodes array including null deviceName and parentId`() = runTest {
        val service = serviceReturning(
            HttpStatusCode.OK,
            """
            [
              {
                "uploadId": "u-1",
                "fileName": "report.pdf",
                "deviceName": "MacBook Pro",
                "plaintextSize": 52428800,
                "reservedBytes": 52428872,
                "status": "IN_PROGRESS",
                "parentId": "p-1",
                "lastSuccessfulChunk": 6,
                "totalChunks": 10,
                "createdAt": "2026-06-14T10:00:00Z",
                "expiresAt": "2026-06-14T11:00:00Z"
              },
              {
                "uploadId": "u-2",
                "fileName": "queued.bin",
                "deviceName": null,
                "plaintextSize": 1024,
                "reservedBytes": 1052,
                "status": "INITIATED",
                "parentId": null,
                "lastSuccessfulChunk": -1,
                "totalChunks": 1,
                "createdAt": null,
                "expiresAt": null
              }
            ]
            """.trimIndent(),
        )

        val result = service.listActiveUploads()

        assertTrue(result is Result.Success, "expected success, got $result")
        val uploads = result.data
        assertEquals(2, uploads.size)

        val first = uploads[0]
        assertEquals("u-1", first.uploadId)
        assertEquals("report.pdf", first.fileName)
        assertEquals("MacBook Pro", first.deviceName)
        assertEquals(52428800, first.plaintextSize)
        assertEquals(52428872, first.reservedBytes)
        assertEquals("IN_PROGRESS", first.status)
        assertEquals("p-1", first.parentId)
        assertEquals(6, first.lastSuccessfulChunk)
        assertEquals(10, first.totalChunks)

        val second = uploads[1]
        assertNull(second.deviceName)
        assertNull(second.parentId)
        assertEquals(-1, second.lastSuccessfulChunk)
        assertNull(second.createdAt)
    }
}
