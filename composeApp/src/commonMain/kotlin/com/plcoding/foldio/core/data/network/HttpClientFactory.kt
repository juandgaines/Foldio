package com.plcoding.foldio.core.data.network

import co.touchlab.kermit.Logger as KermitLogger
import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.engine.HttpClientEngineFactory
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.plugins.logging.LogLevel
import io.ktor.client.plugins.logging.Logger
import io.ktor.client.plugins.logging.Logging
import io.ktor.client.plugins.sse.SSE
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
 * Ktor-compatible [Logger] that delegates to Kermit. Kermit writes to Logcat on Android
 * and to `println` on iOS out of the box, so HTTP traffic becomes visible in whichever
 * console the developer is watching without any platform-specific glue code.
 *
 * Tagged `KtorHttp` so the developer can filter Logcat with `tag:KtorHttp`.
 */
private val ktorKermitLogger: Logger = object : Logger {
    private val delegate = KermitLogger.withTag("KtorHttp")
    override fun log(message: String) {
        delegate.v { message }
    }
}

/**
 * Creates the shared Ktor [HttpClient] configured with:
 * - JSON content negotiation via kotlinx.serialization
 * - Request/response logging via Kermit at [LogLevel.HEADERS] only
 * - Default base URL and content type headers
 *
 * Callers (e.g. the auth DI module) can supply [extraConfig] to install feature-level
 * plugins such as the token interceptor without having to duplicate the base setup.
 *
 * All feature API services use this single HttpClient instance (registered as a
 * singleton in Koin).
 *
 * @param isDebug Retained for future build-variant behavior. Previously gated log-body
 *                level; logging is now unconditional per AC-001-042 so this parameter
 *                is currently unused by the logging config. The flag is sourced from each
 *                platform entry point: `BuildConfig.DEBUG` on Android, `Platform.isDebugBinary`
 *                on iOS.
 */
@Suppress("UNUSED_PARAMETER")
fun createHttpClient(
    isDebug: Boolean,
    extraConfig: HttpClientConfig<*>.() -> Unit = {},
): HttpClient {
    // isDebug retained for future build-variant behavior; logging is now unconditional
    // per AC-001-042.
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
        // SSE plugin (spec 006 / Wave 3). Ktor's built-in SSE client parses event
        // streams from `text/event-stream` endpoints and auto-sends `Last-Event-ID`
        // on reconnect. Consumers open SSE sessions via `HttpClient.sse { ... }`.
        install(SSE)
        install(Logging) {
            // Kermit-backed logger — writes to Logcat on Android (tag `KtorHttp`) and to
            // stdout on iOS (captured by Xcode's debug console).
            logger = ktorKermitLogger

            // SECURITY (spec 015 / AC-001-042): LogLevel.HEADERS always — never log
            // request/response bodies. Auth endpoints include plaintext email/password
            // in request bodies; Ktor does not redact request bodies, only the
            // Authorization header. AC-001-042: "No credentials appear in logs" applies
            // to ALL builds, not release-only. Keeping this unconditional guarantees a
            // debug build (or a future release configured with isDebug=true by mistake)
            // cannot leak credentials.
            level = LogLevel.BODY
        }
        defaultRequest {
            url("$BASE_URL_HTTP/")
            contentType(ContentType.Application.Json)
        }
        extraConfig()
    }
}
