package com.plcoding.foldio.conflicts.data

import com.plcoding.foldio.conflicts.data.dto.KeepBothCoordinationDto
import com.plcoding.foldio.conflicts.data.dto.ResolutionAcceptedDto
import com.plcoding.foldio.conflicts.domain.ConflictResolutionError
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
import kotlin.test.assertIs

/**
 * Pins the wire-shape contract for the three resolve endpoints in
 * `docs/backend-api/10-conflict-resolution.md`.
 *
 * Per [[feedback_wire_dto_drift_needs_mockengine_fixtures]] — every DTO has a
 * fixture parsing the literal JSON example from the spec, so a server-side
 * payload rename breaks these tests at test time instead of at user-device
 * time. Twin precedent: `FilesApiServiceCopyDtoTest.kt`.
 */
class ConflictApiServiceDtoTest {

    @Test
    fun `keep-mine 200 OK parses the spec-documented shape`() = runTest {
        // Exact JSON from docs/backend-api/10-conflict-resolution.md §KEEP_MINE Response.
        val body = """
            {
              "kind": "KEEP_MINE",
              "currentVersionId": "uuid-of-version-now-current"
            }
        """.trimIndent()
        val service = serviceReturning(status = HttpStatusCode.OK, body = body)

        val result = service.keepMine(
            fileId = "file-1",
            baseVersionId = "base-v",
            mineVersionId = "mine-v",
        )

        val success = assertIs<Result.Success<ResolutionAcceptedDto>>(result)
        assertEquals("KEEP_MINE", success.data.kind)
        assertEquals("uuid-of-version-now-current", success.data.currentVersionId)
    }

    @Test
    fun `keep-theirs 200 OK parses the spec-documented shape`() = runTest {
        // Exact JSON from docs/backend-api/10-conflict-resolution.md §KEEP_THEIRS Response.
        val body = """
            {
              "kind": "KEEP_THEIRS",
              "currentVersionId": "uuid-of-version-already-current"
            }
        """.trimIndent()
        val service = serviceReturning(status = HttpStatusCode.OK, body = body)

        val result = service.keepTheirs(
            fileId = "file-1",
            baseVersionId = "base-v",
        )

        val success = assertIs<Result.Success<ResolutionAcceptedDto>>(result)
        assertEquals("KEEP_THEIRS", success.data.kind)
        assertEquals("uuid-of-version-already-current", success.data.currentVersionId)
    }

    @Test
    fun `keep-both 200 OK parses the spec-documented coordination shape`() = runTest {
        // Exact JSON from docs/backend-api/10-conflict-resolution.md §KEEP_BOTH Response.
        val body = """
            {
              "keepBothToken": "opaque-string",
              "sourceFileId": "uuid",
              "sourceVersionId": "uuid",
              "suggestedFileName": "report (2).pdf"
            }
        """.trimIndent()
        val service = serviceReturning(status = HttpStatusCode.OK, body = body)

        val result = service.keepBoth(
            fileId = "file-1",
            baseVersionId = "base-v",
            sourceVersionId = "mine-v",
        )

        val success = assertIs<Result.Success<KeepBothCoordinationDto>>(result)
        assertEquals("opaque-string", success.data.keepBothToken)
        assertEquals("uuid", success.data.sourceFileId)
        assertEquals("uuid", success.data.sourceVersionId)
        assertEquals("report (2).pdf", success.data.suggestedFileName)
    }

    @Test
    fun `keep-both 400 KEEP_BOTH_TOKEN_INVALID maps to typed error`() = runTest {
        // 400 envelope per `09-errors.md`; code value per `10-conflict-resolution.md §KEEP_BOTH Errors`.
        val body = """
            {
              "code": "KEEP_BOTH_TOKEN_INVALID",
              "message": "The keep-both token is missing, expired, or belongs to another user"
            }
        """.trimIndent()
        val service = serviceReturning(status = HttpStatusCode.BadRequest, body = body)

        val result = service.keepBoth(
            fileId = "file-1",
            baseVersionId = "base-v",
            sourceVersionId = "mine-v",
        )

        val failure = assertIs<Result.Failure<ConflictResolutionError>>(result)
        assertEquals(ConflictResolutionError.KeepBothTokenInvalid, failure.error)
    }

    @Test
    fun `keep-mine 409 FILE_VERSION_CONFLICT maps to VersionMismatch`() = runTest {
        // Stale-base path per §KEEP_MINE Semantics ("rows affected = 0").
        val body = """
            {
              "code": "FILE_VERSION_CONFLICT",
              "message": "File was modified by another device",
              "details": {
                "currentVersionId": "uuid-server-current",
                "conflictVersionId": "uuid-client-tried"
              }
            }
        """.trimIndent()
        val service = serviceReturning(status = HttpStatusCode.Conflict, body = body)

        val result = service.keepMine(
            fileId = "file-1",
            baseVersionId = "stale-base",
            mineVersionId = "mine-v",
        )

        val failure = assertIs<Result.Failure<ConflictResolutionError>>(result)
        assertEquals(ConflictResolutionError.VersionMismatch, failure.error)
    }

    @Test
    fun `keep-theirs 404 FILE_NOT_FOUND maps to FileNotFound`() = runTest {
        // 404 envelope per §KEEP_THEIRS Errors.
        val body = """
            {
              "code": "FILE_NOT_FOUND",
              "message": "File not found"
            }
        """.trimIndent()
        val service = serviceReturning(status = HttpStatusCode.NotFound, body = body)

        val result = service.keepTheirs(
            fileId = "missing-file",
            baseVersionId = "base-v",
        )

        val failure = assertIs<Result.Failure<ConflictResolutionError>>(result)
        assertEquals(ConflictResolutionError.FileNotFound, failure.error)
    }

    @Test
    fun `unknown 4xx error code falls back to Unknown without throwing`() = runTest {
        val body = """
            {
              "code": "SOMETHING_NEW",
              "message": "A future error variant"
            }
        """.trimIndent()
        val service = serviceReturning(status = HttpStatusCode.BadRequest, body = body)

        val result = service.keepBoth(
            fileId = "file-1",
            baseVersionId = "base-v",
            sourceVersionId = "mine-v",
        )

        val failure = assertIs<Result.Failure<ConflictResolutionError>>(result)
        val unknown = assertIs<ConflictResolutionError.Unknown>(failure.error)
        assertEquals("SOMETHING_NEW", unknown.message)
    }

    private fun serviceReturning(
        status: HttpStatusCode,
        body: String,
    ): ConflictApiService {
        val engine = MockEngine { _ ->
            respond(
                content = ByteReadChannel(body),
                status = status,
                headers = headersOf("Content-Type" to listOf("application/json")),
            )
        }
        val client = HttpClient(engine) {
            install(ContentNegotiation) {
                // Production HttpClient uses ignoreUnknownKeys via HttpClientFactory;
                // mirror that here so the test exercises the same forgiveness
                // contract (a future server-added field doesn't break clients).
                json(Json { ignoreUnknownKeys = true })
            }
        }
        return ConflictApiService(client)
    }
}
