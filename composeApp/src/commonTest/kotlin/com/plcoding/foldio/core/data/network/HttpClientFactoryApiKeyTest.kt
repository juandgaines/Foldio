package com.plcoding.foldio.core.data.network

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.DefaultRequest
import io.ktor.client.request.get
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.utils.io.ByteReadChannel
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

class HttpClientFactoryApiKeyTest {

    @Test
    fun `StaticApiKeyProvider returns the value it was constructed with`() {
        assertEquals("abc-key", StaticApiKeyProvider("abc-key").apiKey())
        assertEquals("", StaticApiKeyProvider("").apiKey())
    }

    @Test
    fun `defaultRequest attaches x-api-key header from the provider on every call`() = runTest {
        val captured = mutableListOf<String?>()
        val engine = MockEngine { request ->
            captured += request.headers["x-api-key"]
            respond(
                content = ByteReadChannel("{}"),
                status = HttpStatusCode.OK,
                headers = headersOf("Content-Type", "application/json"),
            )
        }
        val provider: ApiKeyProvider = StaticApiKeyProvider("my-secret-key")
        val client = HttpClient(engine) {
            install(DefaultRequest) {
                headers {
                    set("x-api-key", provider.apiKey())
                }
            }
        }

        client.get("https://example.com/api/v1/files")
        client.get("https://example.com/api/v1/storage/usage")
        client.close()

        assertEquals(2, captured.size)
        captured.forEach { headerValue ->
            assertNotNull(headerValue, "x-api-key header must be present")
            assertEquals("my-secret-key", headerValue)
        }
    }
}
