package com.plcoding.foldio.core.data.network

import com.plcoding.foldio.core.logging.FoldioLogger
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

// REST timeouts: bounded defaults applied globally to the shared HttpClient.
// Tuned for typical backend SLAs on this product — generous enough that a
// healthy-but-slow request still completes, tight enough that a hung server
// surfaces a useful error inside a UI-acceptable window.
//
// SSE deliberately overrides these via the per-request `timeout { … }` DSL
// (KtorSyncRepository.openSseFlow → INFINITE_TIMEOUT_MS) — see install(HttpTimeout).
private const val REQUEST_TIMEOUT_MS: Long = 30_000L
private const val CONNECT_TIMEOUT_MS: Long = 15_000L
private const val SOCKET_TIMEOUT_MS: Long = 30_000L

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
fun createHttpClient(
    isDebug: Boolean,
    foldioLogger: FoldioLogger,
    deviceIdProvider: DeviceIdProvider,
    extraConfig: HttpClientConfig<*>.() -> Unit = {},
): HttpClient {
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
        // HttpTimeout: bounded global defaults for REST calls + per-request DSL
        // for SSE. The defaults below stop a slow / hung backend from blocking
        // the UI indefinitely (the old "socket_timeout=unknown" error symptom).
        // SSE consumers (KtorSyncRepository.openSseFlow) opt INTO infinite
        // socket / request timeouts via the per-request `timeout { … }` DSL,
        // so this global config does NOT affect SSE — the per-request override
        // wins. The app-level HEARTBEAT_TIMEOUT watchdog still bounds SSE
        // liveness.
        install(HttpTimeout) {
            requestTimeoutMillis = REQUEST_TIMEOUT_MS
            connectTimeoutMillis = CONNECT_TIMEOUT_MS
            socketTimeoutMillis = SOCKET_TIMEOUT_MS
        }
        install(Logging) {
            // FoldioLogger-backed logger — writes to Logcat on Android (tag `KtorHttp`)
            // and to stdout on iOS (captured by Xcode's debug console) via Kermit.
            logger = ktorLogger(foldioLogger)

            // BUILD-CONDITIONAL log level:
            //   debug   → LogLevel.BODY    (helpful for diagnosing API integrations)
            //   release → LogLevel.HEADERS (mandatory per AC-001-042 — request bodies
            //             expose email + verification tokens + master-key wrap material
            //             even under ZK auth where passwords aren't on the wire)
            //
            // KNOWN SIDE-EFFECT of LogLevel.BODY (KTOR-7160): the Logging plugin
            // drains response bodies for logging, which kills `text/event-stream`
            // streaming. So **SSE will not work in debug builds** as long as the
            // shared HttpClient runs at BODY level. Release builds (HEADERS) are
            // unaffected. The medium-term fix is splitting SSE onto its own
            // HttpClient with a HEADERS-only Logging config — tracked as a
            // follow-up. For now, debug developers either tolerate broken SSE
            // for the body-log debug value or temporarily switch to HEADERS
            // locally.
            level = if (isDebug) LogLevel.BODY else LogLevel.HEADERS
        }
        defaultRequest {
            url("$BASE_URL_HTTP/")
            contentType(ContentType.Application.Json)
            // Backend-spec-017 device identity headers — emitted on every
            // request (REST + SSE registration) so multi-device log
            // correlation works. The server logs these as
            // `initiator=<platform>/<deviceId-prefix>` and uses them to
            // distinguish which physical device of a given user did what.
            // Tolerated as missing by the server (legacy client builds);
            // present on every request from this build forward.
            headers {
                set("X-Device-Id", deviceIdProvider.deviceId())
                set("X-App-Platform", deviceIdProvider.platform.wireValue)
            }
        }
        extraConfig()
    }
}
