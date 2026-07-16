package com.plcoding.foldio.filemanagement.data

import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.filemanagement.data.dto.CopyFileRequest
import com.plcoding.foldio.filemanagement.data.dto.UpdateItemRequest
import com.plcoding.foldio.filemanagement.domain.FileManagementError
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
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
 * Pins the FILE_-prefixed 409 error-code contract introduced by UPG-002 R3.
 * Backend renamed the four conflict codes (DUPLICATE_NAME -> FILE_DUPLICATE_NAME,
 * etc.) per docs/backend-api/03-items.md; without these tests a silent fall-through
 * to DataError.Remote.CONFLICT regresses every inline-conflict path
 * (rename / move / delete) covered by AC-002-013, -025, -026, -035, -045.
 */
class FilesApiServiceConflictTest {

    @Test
    fun `FILE_DUPLICATE_NAME 409 returns DuplicateName`() = runTest {
        val service = serviceReturningConflict(code = "FILE_DUPLICATE_NAME")

        val result = service.updateItem("id-1", UpdateItemRequest(name = "x"))

        assertTrue(result is Result.Failure)
        assertTrue(result.error is FileManagementError.DuplicateName)
    }

    @Test
    fun `FILE_CIRCULAR_MOVE 409 returns CircularMove`() = runTest {
        val service = serviceReturningConflict(code = "FILE_CIRCULAR_MOVE")

        val result = service.updateItem("id-1", UpdateItemRequest(parentId = "parent"))

        assertTrue(result is Result.Failure)
        assertEquals(FileManagementError.CircularMove, result.error)
    }

    @Test
    fun `FILE_ACTIVE_UPLOAD 409 on delete returns ActiveUpload`() = runTest {
        val service = serviceReturningConflict(code = "FILE_ACTIVE_UPLOAD")

        val result = service.deleteItem("id-1")

        assertTrue(result is Result.Failure)
        assertEquals(FileManagementError.ActiveUpload, result.error)
    }

    @Test
    fun `FILE_VERSION_CONFLICT 409 surfaces VersionConflict with currentVersionId`() = runTest {
        val service = serviceReturningConflict(
            code = "FILE_VERSION_CONFLICT",
            detailsJson = """{"currentVersionId":"v-42"}""",
        )

        val result = service.updateItem("id-1", UpdateItemRequest(name = "x"))

        assertTrue(result is Result.Failure)
        val error = result.error
        assertTrue(error is FileManagementError.VersionConflict)
        assertEquals("v-42", error.currentVersionId)
    }

    @Test
    fun `STORAGE_QUOTA_EXCEEDED 409 on copy returns StorageQuotaExceeded`() = runTest {
        // AC-DEK-API-004 / Finding 4 (dek-migration-code-review): the copy
        // endpoint's 409 body must be parsed for STORAGE_QUOTA_EXCEEDED so the
        // VM can render the actionable "you've used your storage limit"
        // snackbar instead of the generic CONFLICT copy.
        val service = serviceReturningConflict(code = "STORAGE_QUOTA_EXCEEDED")

        val result = service.copyFile(
            sourceFileId = "src-1",
            request = CopyFileRequest(parentId = "dest-1"),
        )

        assertTrue(result is Result.Failure)
        assertEquals(FileManagementError.StorageQuotaExceeded, result.error)
    }

    @Test
    fun `legacy non-prefixed conflict codes no longer parse as typed errors`() = runTest {
        // Regression guard: the unprefixed strings (DUPLICATE_NAME, etc.) used to
        // map to typed errors. After R3 they fall through to the generic conflict
        // so a server still emitting the old strings doesn't quietly impersonate
        // the new contract. AC-002-013/-025/-026/-035/-045 depend on the new
        // strings; a request returning the old ones is genuinely "unknown".
        val service = serviceReturningConflict(code = "DUPLICATE_NAME")

        val result = service.updateItem("id-1", UpdateItemRequest(name = "x"))

        assertTrue(result is Result.Failure)
        assertEquals(DataError.Remote.CONFLICT, result.error)
    }

    private fun serviceReturningConflict(
        code: String,
        detailsJson: String? = null,
    ): FilesApiService {
        val detailsField = detailsJson?.let { ""","details":$it""" } ?: ""
        val body = """{"code":"$code","message":"conflict"$detailsField}"""
        val engine = MockEngine { _ ->
            respond(
                content = ByteReadChannel(body),
                status = HttpStatusCode.Conflict,
                headers = headersOf("Content-Type" to listOf("application/json")),
            )
        }
        val client = HttpClient(engine) {
            install(ContentNegotiation) {
                json(Json { ignoreUnknownKeys = true })
            }
            // Mirror production HttpClientFactory's defaultRequest so updateItem's
            // typed PATCH body serializes; otherwise setBody fails before the 409
            // ever reaches parseConflictError.
            defaultRequest { contentType(ContentType.Application.Json) }
        }
        return FilesApiService(client)
    }
}
