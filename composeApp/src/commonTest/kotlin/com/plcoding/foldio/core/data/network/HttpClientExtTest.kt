package com.plcoding.foldio.core.data.network

import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.Result
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.get
import io.ktor.client.statement.HttpResponse
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import io.ktor.utils.io.ByteReadChannel
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Unit tests for [responseToResult] and [safeCall].
 *
 * Pins the HTTP status → [DataError.Remote] mapping. The request path itself is
 * exercised via Ktor's [MockEngine] so we test the real JSON deserialization +
 * content negotiation stack.
 */
class HttpClientExtTest {

    @Serializable
    data class TestPayload(val value: String)

    private fun clientForStatus(
        status: HttpStatusCode,
        body: String = "",
        contentType: ContentType = ContentType.Application.Json,
    ): HttpClient = HttpClient(
        MockEngine { _ ->
            respond(
                content = ByteReadChannel(body),
                status = status,
                headers = headersOf("Content-Type", contentType.toString()),
            )
        },
    ) {
        install(ContentNegotiation) {
            json(Json { ignoreUnknownKeys = true })
        }
    }

    private suspend fun callAs200(
        client: HttpClient,
        route: String = "https://example.com/",
    ): Result<TestPayload, DataError.Remote> = safeCall { client.get(route) }

    private suspend fun callAsUnit(
        client: HttpClient,
        route: String = "https://example.com/",
    ): Result<Unit, DataError.Remote> = safeCall { client.get(route) }

    // region 2xx

    @Test
    fun `2xx with deserializable body returns Success with parsed body`() = runTest {
        val client = clientForStatus(
            status = HttpStatusCode.OK,
            body = """{"value":"hello"}""",
        )

        val result: Result<TestPayload, DataError.Remote> = callAs200(client)

        assertTrue(result is Result.Success)
        assertEquals("hello", result.data.value)
    }

    @Test
    fun `2xx with non-deserializable body returns a network failure`() = runTest {
        val client = clientForStatus(
            status = HttpStatusCode.OK,
            body = "not-json-at-all",
        )

        val result: Result<TestPayload, DataError.Remote> = callAs200(client)

        // Parse failure on the happy path must map to a Failure — NOT a Success with
        // garbage data. The exact variant differs per platform:
        //   - Android wraps kotlinx SerializationException and returns SERIALIZATION.
        //   - iOS/Native throws a JsonConvertException that the generic Exception
        //     handler catches, which returns UNKNOWN.
        // Pinning that cross-platform difference here would couple the test to
        // implementation details, so we accept either variant as long as it's a
        // failure (and specifically not success or a spurious HTTP error code).
        assertTrue(result is Result.Failure)
        assertTrue(
            result.error == DataError.Remote.SERIALIZATION ||
                result.error == DataError.Remote.UNKNOWN,
            "Expected SERIALIZATION or UNKNOWN, got ${result.error}",
        )
    }

    // endregion 2xx

    // region error codes

    @Test
    fun `400 maps to BAD_REQUEST`() = runTest {
        assertMapping(HttpStatusCode.BadRequest, DataError.Remote.BAD_REQUEST)
    }

    @Test
    fun `401 maps to UNAUTHORIZED`() = runTest {
        assertMapping(HttpStatusCode.Unauthorized, DataError.Remote.UNAUTHORIZED)
    }

    @Test
    fun `403 maps to FORBIDDEN`() = runTest {
        assertMapping(HttpStatusCode.Forbidden, DataError.Remote.FORBIDDEN)
    }

    @Test
    fun `404 maps to NOT_FOUND`() = runTest {
        assertMapping(HttpStatusCode.NotFound, DataError.Remote.NOT_FOUND)
    }

    @Test
    fun `408 maps to REQUEST_TIMEOUT`() = runTest {
        assertMapping(HttpStatusCode.RequestTimeout, DataError.Remote.REQUEST_TIMEOUT)
    }

    @Test
    fun `409 maps to CONFLICT`() = runTest {
        assertMapping(HttpStatusCode.Conflict, DataError.Remote.CONFLICT)
    }

    @Test
    fun `413 maps to PAYLOAD_TOO_LARGE`() = runTest {
        assertMapping(HttpStatusCode.PayloadTooLarge, DataError.Remote.PAYLOAD_TOO_LARGE)
    }

    @Test
    fun `429 maps to TOO_MANY_REQUESTS`() = runTest {
        assertMapping(HttpStatusCode.TooManyRequests, DataError.Remote.TOO_MANY_REQUESTS)
    }

    @Test
    fun `500 maps to SERVER_ERROR`() = runTest {
        assertMapping(HttpStatusCode.InternalServerError, DataError.Remote.SERVER_ERROR)
    }

    @Test
    fun `503 maps to SERVICE_UNAVAILABLE`() = runTest {
        assertMapping(HttpStatusCode.ServiceUnavailable, DataError.Remote.SERVICE_UNAVAILABLE)
    }

    @Test
    fun `unmapped 5xx code maps to UNKNOWN`() = runTest {
        // 599 is not in the mapping table — should fall through to UNKNOWN.
        assertMapping(HttpStatusCode(599, "Custom"), DataError.Remote.UNKNOWN)
    }

    // endregion error codes

    private suspend fun assertMapping(
        status: HttpStatusCode,
        expected: DataError.Remote,
    ) {
        val client = clientForStatus(status)
        val result: Result<Unit, DataError.Remote> = callAsUnit(client)

        assertTrue(result is Result.Failure, "Expected failure for status $status, got $result")
        assertEquals(expected, result.error)
    }
}
