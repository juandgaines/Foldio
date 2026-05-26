package com.plcoding.foldio.upload.data

import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.upload.data.dto.CompleteUploadRequest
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
 * Pins the `/complete` failure classification fixed after a device bug
 * (2026-05-26): a `500 S3_ERROR` whose message says the multipart upload is
 * gone must be reclassified as the terminal [UploadErrorCode.SessionExpired]
 * (→ Retry re-initiates), NOT a transient error — otherwise the Worker
 * `Result.retry()`s against a dead S3 object forever. A generic `500` stays
 * [DataError.Remote.SERVER_ERROR] (genuinely retryable), and a `404`/`410`
 * stays [DataError.Remote.NOT_FOUND] (the repository's `finalize` maps that to
 * SessionExpired in turn).
 */
class UploadApiServiceCompleteTest {

    private val request = CompleteUploadRequest(
        totalChunks = 10,
        fileChecksum = "sha256:abc",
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
    fun `500 S3_ERROR upload-not-found maps to terminal SessionExpired`() = runTest {
        val service = serviceReturning(
            HttpStatusCode.InternalServerError,
            """{"code":"S3_ERROR","message":"Storage error: Upload not found","details":null}""",
        )

        val result = service.complete("u-1", request)

        assertTrue(result is Result.Failure, "expected failure, got $result")
        assertEquals(UploadErrorCode.SessionExpired, result.error)
    }

    @Test
    fun `500 S3_ERROR does-not-exist also maps to SessionExpired`() = runTest {
        val service = serviceReturning(
            HttpStatusCode.InternalServerError,
            """{"code":"S3_ERROR","message":"The specified upload does not exist (NoSuchUpload)"}""",
        )

        val result = service.complete("u-1", request)

        assertTrue(result is Result.Failure)
        assertEquals(UploadErrorCode.SessionExpired, result.error)
    }

    @Test
    fun `generic 500 S3_ERROR stays a retryable SERVER_ERROR`() = runTest {
        // A transient storage hiccup whose message is NOT object-gone must stay
        // retryable — re-initiating would needlessly re-upload the whole file.
        val service = serviceReturning(
            HttpStatusCode.InternalServerError,
            """{"code":"S3_ERROR","message":"Internal storage timeout, please retry"}""",
        )

        val result = service.complete("u-1", request)

        assertTrue(result is Result.Failure)
        assertEquals(DataError.Remote.SERVER_ERROR, result.error)
    }

    @Test
    fun `non-S3 500 stays a retryable SERVER_ERROR`() = runTest {
        val service = serviceReturning(
            HttpStatusCode.InternalServerError,
            """{"code":"INTERNAL_ERROR","message":"boom"}""",
        )

        val result = service.complete("u-1", request)

        assertTrue(result is Result.Failure)
        assertEquals(DataError.Remote.SERVER_ERROR, result.error)
    }

    @Test
    fun `410 stays NOT_FOUND - finalize maps it to SessionExpired`() = runTest {
        val service = serviceReturning(
            HttpStatusCode.Gone,
            """{"code":"UPLOAD_SESSION_EXPIRED","message":"expired"}""",
        )

        val result = service.complete("u-1", request)

        assertTrue(result is Result.Failure)
        assertEquals(DataError.Remote.NOT_FOUND, result.error)
    }
}
