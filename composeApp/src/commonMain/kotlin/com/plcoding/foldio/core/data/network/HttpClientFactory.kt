package com.plcoding.foldio.core.data.network

import co.touchlab.kermit.Logger as KermitLogger
import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.engine.HttpClientEngineFactory
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.plugins.logging.LogLevel
import io.ktor.client.plugins.logging.Logger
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
 * - Request/response logging via Kermit (level depends on [isDebug])
 * - Default base URL and content type headers
 *
 * Callers (e.g. the auth DI module) can supply [extraConfig] to install feature-level
 * plugins such as the token interceptor without having to duplicate the base setup.
 *
 * All feature API services use this single HttpClient instance (registered as a
 * singleton in Koin).
 *
 * @param isDebug When true, HTTP bodies are logged (useful for debugging locally).
 *                When false (release builds), only headers are logged to protect
 *                credentials per AC-001-042 / spec 015. The flag is sourced from each
 *                platform entry point: `BuildConfig.DEBUG` on Android, `Platform.isDebugBinary`
 *                on iOS.
 */
fun createHttpClient(
    isDebug: Boolean,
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
        install(Logging) {
            // Kermit-backed logger — writes to Logcat on Android (tag `KtorHttp`) and to
            // stdout on iOS (captured by Xcode's debug console).
            logger = ktorKermitLogger

            // SECURITY (spec 015 / AC-001-042): LogLevel.BODY logs request/response bodies
            // which on /auth/login and /auth/register would include plaintext email +
            // password. Ktor's Authorization-header redaction does NOT cover request
            // bodies. So we split based on the build:
            //   - debug: LogLevel.ALL (bodies visible for local debugging)
            //   - release: LogLevel.HEADERS (safe for production)
            // The `isDebug` flag is sourced from the platform entry point and injected
            // via Koin, so release APKs can NEVER accidentally log credentials.
            level = if (isDebug) LogLevel.ALL else LogLevel.HEADERS
        }
        defaultRequest {
            url("$BASE_URL_HTTP/")
            contentType(ContentType.Application.Json)
        }
        extraConfig()
    }
}
