package com.plcoding.foldio.settings.data

import com.plcoding.foldio.core.domain.util.DataError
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

class AccountApiServiceTest {

    @Test
    fun `getAccount hits account route and deserializes the profile`() = runTest {
        var path: String? = null
        val service = serviceReturning(
            capture = { path = it },
            status = HttpStatusCode.OK,
            body = """{"email":"user@example.com","createdAt":"2026-04-12T08:00:00Z"}""",
        )

        val result = service.getAccount()

        assertTrue(result is Result.Success, "expected success, was $result")
        assertEquals("user@example.com", result.data.email)
        assertEquals("/api/v1/account", path)
    }

    @Test
    fun `getAccount maps 401 to UNAUTHORIZED`() = runTest {
        val service = serviceReturning(
            capture = {},
            status = HttpStatusCode.Unauthorized,
            body = "",
        )

        val result = service.getAccount()

        assertTrue(result is Result.Failure)
        assertEquals(DataError.Remote.UNAUTHORIZED, result.error)
    }

    private fun serviceReturning(
        capture: (String) -> Unit,
        status: HttpStatusCode,
        body: String,
    ): AccountApiService {
        val engine = MockEngine { request ->
            capture(request.url.encodedPath)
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
        return AccountApiService(client)
    }
}
