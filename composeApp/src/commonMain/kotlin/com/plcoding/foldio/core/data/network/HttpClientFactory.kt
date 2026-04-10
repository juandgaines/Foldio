package com.plcoding.foldio.core.data.network

import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngineFactory
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.plugins.logging.LogLevel
import io.ktor.client.plugins.logging.Logging
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json

/**
 * Platform-specific HTTP client engine factory.
 * Android returns OkHttp, iOS returns Darwin.
 */
expect fun createPlatformEngine(): HttpClientEngineFactory<*>

/**
 * Creates the shared Ktor [HttpClient] configured with:
 * - JSON content negotiation via kotlinx.serialization
 * - Request/response logging
 * - Default base URL and content type headers
 *
 * All feature API services use this single HttpClient instance (registered as a singleton in Koin).
 */
fun createHttpClient(): HttpClient {
    return HttpClient(createPlatformEngine()) {
        install(ContentNegotiation) {
            json(
                Json {
                    ignoreUnknownKeys = true
                    isLenient = true
                    prettyPrint = false
                }
            )
        }
        install(Logging) {
            level = LogLevel.BODY
        }
        defaultRequest {
            url("https://api.foldio.app/v1/")
            contentType(ContentType.Application.Json)
        }
    }
}
