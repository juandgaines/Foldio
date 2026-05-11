package com.plcoding.foldio.core.data.network

import com.plcoding.foldio.core.logging.FoldioLogger
import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.engine.HttpClientEngineFactory
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.HttpTimeoutConfig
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
import kotlin.time.Duration.Companion.seconds

/**
 * Platform-specific HTTP client engine factory.
 * Android returns OkHttp, iOS returns Darwin.
 */
expect fun createPlatformEngine(): HttpClientEngineFactory<*>

/**
 * Ktor-compatible [Logger] that delegates to [FoldioLogger]. Tagged `KtorHttp`
 * so the developer can filter Logcat / Xcode console with `tag:KtorHttp`.
 *
 * Ktor's logger interface only models a single `log(message)` call (verbose-
 * level by Ktor convention), so we route everything to `FoldioLogger.debug`.
 */
private fun ktorLogger(foldioLogger: FoldioLogger): Logger = object : Logger {
    override fun log(message: String) {
        foldioLogger.debug(KTOR_LOG_TAG, message)
    }
}

private const val KTOR_LOG_TAG = "KtorHttp"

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
    foldioLogger: FoldioLogger,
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
        // HttpTimeout is required so the SSE consumer can `timeout { … }` per request
        // (see KtorSyncRepository.openSseFlow). The globals below tune regular HTTP
        // requests; **SSE is completely independent** and overrides both fields to
        // INFINITE on its per-request `timeout { … }` block.
        //
        //   requestTimeoutMillis = INFINITE: HTTP has no end-to-end cap. The ZK login
        //     can sit waiting on slow server-side verification — capping the whole
        //     request just produces false timeouts. socketTimeoutMillis below catches
        //     genuinely dead connections.
        //   socketTimeoutMillis = 60s: 60s of no bytes from the server = dead socket.
        //     Generous enough for slow auth/upload responses, tight enough that a real
        //     drop fails to retry in reasonable time.
        //   connectTimeoutMillis = 15s: fail fast on bad DNS / unreachable host.
        //
        // SSE timeouts live in KtorSyncRepository.openSseFlow's `timeout { … }` block
        // and use INFINITE because idle detection for SSE is owned by the app-level
        // HEARTBEAT_TIMEOUT watchdog, not the HTTP layer.
        install(HttpTimeout) {
            requestTimeoutMillis = HttpTimeoutConfig.INFINITE_TIMEOUT_MS
            socketTimeoutMillis = 60.seconds.inWholeMilliseconds
            connectTimeoutMillis = 15.seconds.inWholeMilliseconds
        }
        install(Logging) {
            // FoldioLogger-backed logger — writes to Logcat on Android (tag `KtorHttp`)
            // and to stdout on iOS (captured by Xcode's debug console) via Kermit.
            logger = ktorLogger(foldioLogger)

            // SECURITY (spec 015 / AC-001-042): LogLevel.HEADERS always — never log
            // request/response bodies. Even under ZK auth where the wire carries
            // `authKey` (Argon2id-derived) instead of the plaintext password, request
            // bodies still expose email + verification tokens + master-key wrap
            // material. Keep credentials out of logs across all builds.
            //
            // STREAMING (KTOR-7160): LogLevel.BODY also breaks SSE because the Logging
            // plugin drains the response body for logging, which kills the live event
            // stream. HEADERS is the only safe level when the same client services
            // both REST endpoints and `/sync/events`. Do NOT raise this without first
            // splitting SSE onto its own HttpClient.
            level = LogLevel.HEADERS
        }
        defaultRequest {
            url("$BASE_URL_HTTP/")
            contentType(ContentType.Application.Json)
        }
        extraConfig()
    }
}
