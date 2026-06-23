package com.plcoding.foldio.core.data.network

import com.plcoding.foldio.core.domain.DevicePlatform
import com.plcoding.foldio.core.logging.FoldioLogger
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.get
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.utils.io.ByteReadChannel
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

class HttpClientFactoryApiKeyTest {

    private object FakeDeviceIdProvider : DeviceIdProvider {
        override val platform: DevicePlatform = DevicePlatform.ANDROID
        override fun deviceId(): String = "test-device-id"
    }

    private object SilentLogger : FoldioLogger {
        override fun debug(tag: String, message: String, throwable: Throwable?) = Unit
        override fun info(tag: String, message: String, throwable: Throwable?) = Unit
        override fun warn(tag: String, message: String, throwable: Throwable?) = Unit
        override fun error(tag: String, message: String, throwable: Throwable?) = Unit
    }

    @Test
    fun `createHttpClient attaches x-api-key from the provider on every request`() = runTest {
        val captured = mutableListOf<String?>()
        // Drives the REAL factory: the MockEngine records the header the factory's
        // own defaultRequest block sets. Deleting the x-api-key line in
        // HttpClientFactory now fails this test.
        val client = createHttpClient(
            isDebug = false,
            foldioLogger = SilentLogger,
            deviceIdProvider = FakeDeviceIdProvider,
            apiKeyProvider = StaticApiKeyProvider("my-secret-key"),
            engine = MockEngine { request ->
                captured += request.headers["x-api-key"]
                respond(
                    content = ByteReadChannel("{}"),
                    status = HttpStatusCode.OK,
                    headers = headersOf("Content-Type", "application/json"),
                )
            },
        )

        client.get("files")
        client.get("storage/usage")
        client.close()

        assertEquals(2, captured.size)
        captured.forEach { headerValue ->
            assertNotNull(headerValue, "x-api-key header must be present")
            assertEquals("my-secret-key", headerValue)
        }
    }

    @Test
    fun `StaticApiKeyProvider returns the value it was constructed with`() {
        assertEquals("abc-key", StaticApiKeyProvider("abc-key").apiKey())
        assertEquals("", StaticApiKeyProvider("").apiKey())
    }
}
