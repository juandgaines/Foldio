package com.plcoding.foldio.core.data.network

import com.plcoding.foldio.auth.domain.AuthError
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.get
import io.ktor.client.statement.HttpResponse
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Unit tests for [toAuthDataError] + [tryParseApiErrorDto] + [retryAfterSeconds].
 *
 * These are the pinned typed-error mappings between the server's `{code, message,
 * details}` envelope and the client-side [AuthError] sealed hierarchy. Closes
 * DEV-001 (validation details preserved) and DEV-002 (`AUTH_TOKEN_REUSE` is
 * distinguishable from a generic 401).
 */
class ApiErrorParserTest {

    /**
     * UPG-001-051 — `AUTH_KDF_MISMATCH` maps to [AuthError.KdfMismatch].
     */
    @Test
    fun `kdf mismatch code maps to KdfMismatch`() {
        val dto = ApiErrorDto(code = ApiErrorCodes.AUTH_KDF_MISMATCH)
        assertEquals(AuthError.KdfMismatch, dto.toAuthDataError(retryAfterSeconds = null))
    }

    /**
     * UPG-001-052 — `AUTH_INVALID_CREDENTIALS` maps to [AuthError.InvalidCredentials].
     */
    @Test
    fun `invalid credentials code maps to InvalidCredentials`() {
        val dto = ApiErrorDto(code = ApiErrorCodes.AUTH_INVALID_CREDENTIALS)
        assertEquals(AuthError.InvalidCredentials, dto.toAuthDataError(retryAfterSeconds = null))
    }

    /**
     * UPG-001-053 — `AUTH_VERIFICATION_TOKEN_INVALID` maps to
     * [AuthError.VerificationTokenInvalid].
     */
    @Test
    fun `verification token invalid code maps to VerificationTokenInvalid`() {
        val dto = ApiErrorDto(code = ApiErrorCodes.AUTH_VERIFICATION_TOKEN_INVALID)
        assertEquals(
            AuthError.VerificationTokenInvalid,
            dto.toAuthDataError(retryAfterSeconds = null),
        )
    }

    /**
     * UPG-001-054 — `AUTH_TOKEN_EXPIRED` maps to [AuthError.TokenExpired].
     */
    @Test
    fun `token expired code maps to TokenExpired`() {
        val dto = ApiErrorDto(code = ApiErrorCodes.AUTH_TOKEN_EXPIRED)
        assertEquals(AuthError.TokenExpired, dto.toAuthDataError(retryAfterSeconds = null))
    }

    /**
     * UPG-001-055 — `AUTH_INACTIVITY_EXPIRED` maps to [AuthError.InactivityExpired].
     */
    @Test
    fun `inactivity expired code maps to InactivityExpired`() {
        val dto = ApiErrorDto(code = ApiErrorCodes.AUTH_INACTIVITY_EXPIRED)
        assertEquals(AuthError.InactivityExpired, dto.toAuthDataError(retryAfterSeconds = null))
    }

    /**
     * UPG-001-056 — `AUTH_TOKEN_REUSE` maps to [AuthError.TokenReuse]. DEV-002
     * closure: the variant must be distinct from generic 401, otherwise the UI
     * cannot render the security-specific banner.
     */
    @Test
    fun `token reuse code maps to TokenReuse and is distinct from token expired`() {
        val reuse = ApiErrorDto(code = ApiErrorCodes.AUTH_TOKEN_REUSE)
            .toAuthDataError(retryAfterSeconds = null)
        val expired = ApiErrorDto(code = ApiErrorCodes.AUTH_TOKEN_EXPIRED)
            .toAuthDataError(retryAfterSeconds = null)

        assertEquals(AuthError.TokenReuse, reuse)
        assertTrue(reuse !== expired, "TokenReuse must not equal TokenExpired")
    }

    /**
     * UPG-001-057 — `INVALID_PASSWORD_CHANGE_TOKEN` maps to
     * [AuthError.InvalidPasswordChangeToken].
     */
    @Test
    fun `invalid password change token code maps to InvalidPasswordChangeToken`() {
        val dto = ApiErrorDto(code = ApiErrorCodes.INVALID_PASSWORD_CHANGE_TOKEN)
        assertEquals(
            AuthError.InvalidPasswordChangeToken,
            dto.toAuthDataError(retryAfterSeconds = null),
        )
    }

    /**
     * UPG-001-058 — `VALIDATION_ERROR` body details preserved verbatim in
     * [AuthError.ValidationError]. DEV-001 closure: per-field errors must reach
     * the UI so each input can render its own inline error.
     */
    @Test
    fun `validation error preserves field errors and message`() {
        val dto = ApiErrorDto(
            code = ApiErrorCodes.VALIDATION_ERROR,
            message = "One or more fields are invalid",
            details = mapOf(
                "email" to "must be a valid email",
                "password" to "must be at least 8 characters",
            ),
        )

        val mapped = dto.toAuthDataError(retryAfterSeconds = null)

        assertTrue(mapped is AuthError.ValidationError)
        assertEquals(2, mapped.fieldErrors.size)
        assertEquals("must be a valid email", mapped.fieldErrors["email"])
        assertEquals("must be at least 8 characters", mapped.fieldErrors["password"])
        assertEquals("One or more fields are invalid", mapped.message)
    }

    /**
     * UPG-001-058 — when `details` is missing the validation error still maps,
     * just with an empty field-errors map (the UI can fall back to the generic
     * message).
     */
    @Test
    fun `validation error with missing details surfaces empty map`() {
        val dto = ApiErrorDto(
            code = ApiErrorCodes.VALIDATION_ERROR,
            message = "Invalid",
            details = null,
        )

        val mapped = dto.toAuthDataError(retryAfterSeconds = null)

        assertTrue(mapped is AuthError.ValidationError)
        assertTrue(mapped.fieldErrors.isEmpty())
        assertEquals("Invalid", mapped.message)
    }

    /**
     * UPG-001-063 — 429 with `Retry-After: 30` parses to
     * `AuthError.RateLimited(retryAfterSeconds = 30)`.
     */
    @Test
    fun `rate limited with retry after carries the seconds`() {
        val dto = ApiErrorDto(code = ApiErrorCodes.RATE_LIMITED)

        val mapped = dto.toAuthDataError(retryAfterSeconds = 30)

        assertEquals(AuthError.RateLimited(retryAfterSeconds = 30), mapped)
    }

    /**
     * UPG-001-064 — 429 without `Retry-After` parses to
     * `AuthError.RateLimited(retryAfterSeconds = null)`.
     */
    @Test
    fun `rate limited without retry after carries null`() {
        val dto = ApiErrorDto(code = ApiErrorCodes.RATE_LIMITED)

        val mapped = dto.toAuthDataError(retryAfterSeconds = null)

        assertEquals(AuthError.RateLimited(retryAfterSeconds = null), mapped)
    }

    /**
     * Edge case — an unknown `code` returns `null` from [toAuthDataError]; callers
     * fall through to the status-code mapping in [Int.toRemoteError].
     */
    @Test
    fun `unknown code returns null for status code fallback`() {
        val dto = ApiErrorDto(code = "SOMETHING_THE_CLIENT_DOES_NOT_KNOW")
        assertNull(dto.toAuthDataError(retryAfterSeconds = null))
    }

    /**
     * Edge case — a missing `code` (older server, malformed body) also falls back.
     */
    @Test
    fun `missing code returns null for status code fallback`() {
        val dto = ApiErrorDto(code = null, message = "boom")
        assertNull(dto.toAuthDataError(retryAfterSeconds = null))
    }

    /**
     * UPG-001-058 / DEV-001 closure path through the full HTTP stack: a 400 with
     * the `VALIDATION_ERROR` envelope deserializes correctly via
     * [HttpResponse.tryParseApiErrorDto] + [toAuthDataError].
     */
    @Test
    fun `tryParseApiErrorDto deserializes validation error envelope`() = runTest {
        val client = HttpClient(
            MockEngine { _ ->
                respond(
                    content = """
                        {
                          "code": "VALIDATION_ERROR",
                          "message": "Invalid input",
                          "details": { "email": "invalid format" }
                        }
                    """.trimIndent(),
                    status = HttpStatusCode.BadRequest,
                    headers = headersOf(
                        HttpHeaders.ContentType,
                        ContentType.Application.Json.toString(),
                    ),
                )
            },
        ) {
            install(ContentNegotiation) {
                json(Json { ignoreUnknownKeys = true })
            }
        }

        val response: HttpResponse = client.get("https://example.com/auth/register")
        val dto = response.tryParseApiErrorDto()
        val mapped = dto?.toAuthDataError(retryAfterSeconds = response.retryAfterSeconds())

        assertTrue(mapped is AuthError.ValidationError)
        assertEquals("invalid format", mapped.fieldErrors["email"])
    }

    /**
     * UPG-001-063 path through the HTTP stack: `Retry-After` header is parsed by
     * [retryAfterSeconds] and threaded into `RateLimited`.
     */
    @Test
    fun `retry after header parses as integer seconds`() = runTest {
        val client = HttpClient(
            MockEngine { _ ->
                respond(
                    content = """{"code":"RATE_LIMITED","message":"slow down"}""",
                    status = HttpStatusCode.TooManyRequests,
                    headers = headersOf(
                        HttpHeaders.ContentType to listOf(
                            ContentType.Application.Json.toString(),
                        ),
                        HttpHeaders.RetryAfter to listOf("45"),
                    ),
                )
            },
        ) {
            install(ContentNegotiation) {
                json(Json { ignoreUnknownKeys = true })
            }
        }

        val response: HttpResponse = client.get("https://example.com/auth/login")
        val dto = response.tryParseApiErrorDto()
        val mapped = dto?.toAuthDataError(retryAfterSeconds = response.retryAfterSeconds())

        assertEquals(AuthError.RateLimited(retryAfterSeconds = 45), mapped)
    }

    /**
     * Malformed `Retry-After` (non-numeric, e.g. an HTTP-date — which the Foldio
     * backend is documented not to send) falls back to `null` rather than throwing.
     */
    @Test
    fun `retry after header with non-integer value parses as null`() = runTest {
        val client = HttpClient(
            MockEngine { _ ->
                respond(
                    content = """{"code":"RATE_LIMITED"}""",
                    status = HttpStatusCode.TooManyRequests,
                    headers = headersOf(
                        HttpHeaders.ContentType to listOf(
                            ContentType.Application.Json.toString(),
                        ),
                        HttpHeaders.RetryAfter to listOf("Wed, 21 Oct 2026 07:28:00 GMT"),
                    ),
                )
            },
        ) {
            install(ContentNegotiation) {
                json(Json { ignoreUnknownKeys = true })
            }
        }

        val response: HttpResponse = client.get("https://example.com/auth/login")
        val dto = response.tryParseApiErrorDto()
        val mapped = dto?.toAuthDataError(retryAfterSeconds = response.retryAfterSeconds())

        assertEquals(AuthError.RateLimited(retryAfterSeconds = null), mapped)
    }

    /**
     * Empty / non-JSON body returns null from [tryParseApiErrorDto] — callers fall
     * through to status-code mapping. We swallow because a missing/garbled error
     * body is not itself a fatal condition.
     */
    @Test
    fun `tryParseApiErrorDto returns null for empty body`() = runTest {
        val client = HttpClient(
            MockEngine { _ ->
                respond(
                    content = "",
                    status = HttpStatusCode.BadRequest,
                    headers = headersOf(
                        HttpHeaders.ContentType,
                        ContentType.Application.Json.toString(),
                    ),
                )
            },
        ) {
            install(ContentNegotiation) {
                json(Json { ignoreUnknownKeys = true })
            }
        }

        val response: HttpResponse = client.get("https://example.com/auth/login")
        assertNull(response.tryParseApiErrorDto())
    }
}
