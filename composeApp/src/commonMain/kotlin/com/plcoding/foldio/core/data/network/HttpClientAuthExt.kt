package com.plcoding.foldio.core.data.network

import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.Result
import io.ktor.client.HttpClient
import io.ktor.client.call.NoTransformationFoundException
import io.ktor.client.call.body
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.request.url
import io.ktor.client.statement.HttpResponse

/**
 * Auth-aware variants of [HttpClient.post] / [HttpClient.get] / [postEmpty] that
 * parse 4xx response bodies as [ApiErrorDto] and map known server `code`s to typed
 * [com.plcoding.foldio.auth.domain.AuthError] variants.
 *
 * The return type widens from `Result<T, DataError.Remote>` to `Result<T, DataError>`
 * because the typed auth errors live alongside the core `DataError.Remote` enum
 * rather than inside it (see `feedback_error_layer_boundaries`). Callers handle the
 * wider `DataError` and branch on `is AuthError -> ...` for inline rendering.
 *
 * For non-auth endpoints, keep using the original [post] / [get] / [postEmpty] —
 * those don't pay the cost of an extra body deserialization on every 4xx.
 *
 * Implementation note: [platformSafeCall] is statically typed to `DataError.Remote`,
 * so we capture any typed error in a local var inside `handleResponse` and return
 * a placeholder Remote.UNKNOWN — then post-process the result to substitute the
 * typed value when present. Avoids a wider expect/actual signature change.
 */

/**
 * Runs [execute] and maps the [HttpResponse] (or thrown network exception) to a
 * `Result<T, DataError>`. On 4xx it tries to parse [ApiErrorDto]; if a known `code`
 * is present, returns the typed [com.plcoding.foldio.auth.domain.AuthError] variant.
 * Otherwise falls back to the same status-code mapping as [responseToResult].
 */
suspend inline fun <reified T> safeAuthCall(
    noinline execute: suspend () -> HttpResponse,
): Result<T, DataError> {
    var typedError: DataError? = null
    val raw = platformSafeCall(execute = execute) { response ->
        val status = response.status.value
        when {
            status in 200..299 -> try {
                Result.Success(response.body<T>())
            } catch (_: NoTransformationFoundException) {
                Result.Failure(DataError.Remote.SERIALIZATION)
            }
            status in 400..499 -> {
                val parsed = response.tryParseApiErrorDto()
                val typed = parsed?.toAuthDataError(retryAfterSeconds = response.retryAfterSeconds())
                if (typed != null) {
                    typedError = typed
                    // Stand-in failure that's overwritten below. Never observed by callers.
                    Result.Failure(DataError.Remote.UNKNOWN)
                } else {
                    Result.Failure(status.toRemoteError())
                }
            }
            else -> Result.Failure(status.toRemoteError())
        }
    }
    val captured = typedError
    if (captured != null && raw is Result.Failure) return Result.Failure(captured)
    return when (raw) {
        is Result.Success -> Result.Success(raw.data)
        is Result.Failure -> Result.Failure(raw.error)
    }
}

/**
 * Variant of [safeAuthCall] for `204 No Content` endpoints — no body deserialization
 * on success.
 */
suspend fun safeAuthCallEmpty(
    execute: suspend () -> HttpResponse,
): Result<Unit, DataError> {
    var typedError: DataError? = null
    val raw = platformSafeCall(execute = execute) { response ->
        val status = response.status.value
        when {
            status in 200..299 -> Result.Success(Unit)
            status in 400..499 -> {
                val parsed = response.tryParseApiErrorDto()
                val typed = parsed?.toAuthDataError(retryAfterSeconds = response.retryAfterSeconds())
                if (typed != null) {
                    typedError = typed
                    Result.Failure(DataError.Remote.UNKNOWN)
                } else {
                    Result.Failure(status.toRemoteError())
                }
            }
            else -> Result.Failure(status.toRemoteError())
        }
    }
    val captured = typedError
    if (captured != null && raw is Result.Failure) return Result.Failure(captured)
    return when (raw) {
        is Result.Success -> Result.Success(Unit)
        is Result.Failure -> Result.Failure(raw.error)
    }
}

/**
 * HTTP status -> `DataError.Remote` mapping shared between the auth and non-auth
 * paths. Identical to [responseToResult]'s table; extracted so future status-code
 * additions don't drift between them.
 */
fun Int.toRemoteError(): DataError.Remote = when (this) {
    400 -> DataError.Remote.BAD_REQUEST
    401 -> DataError.Remote.UNAUTHORIZED
    403 -> DataError.Remote.FORBIDDEN
    404 -> DataError.Remote.NOT_FOUND
    408 -> DataError.Remote.REQUEST_TIMEOUT
    409 -> DataError.Remote.CONFLICT
    413 -> DataError.Remote.PAYLOAD_TOO_LARGE
    429 -> DataError.Remote.TOO_MANY_REQUESTS
    500 -> DataError.Remote.SERVER_ERROR
    503 -> DataError.Remote.SERVICE_UNAVAILABLE
    else -> DataError.Remote.UNKNOWN
}

suspend inline fun <reified Request, reified Response : Any> HttpClient.postAuth(
    route: String,
    body: Request,
    queryParams: Map<String, Any> = emptyMap(),
    crossinline builder: HttpRequestBuilder.() -> Unit = {},
): Result<Response, DataError> {
    return safeAuthCall {
        post {
            url(constructRoute(route))
            queryParams.forEach { (key, value) -> parameter(key, value) }
            setBody(body)
            builder()
        }
    }
}

suspend inline fun <reified Response : Any> HttpClient.getAuth(
    route: String,
    queryParams: Map<String, Any> = emptyMap(),
    crossinline builder: HttpRequestBuilder.() -> Unit = {},
): Result<Response, DataError> {
    return safeAuthCall {
        get {
            url(constructRoute(route))
            queryParams.forEach { (key, value) -> parameter(key, value) }
            builder()
        }
    }
}

suspend inline fun <reified Request> HttpClient.postEmptyAuth(
    route: String,
    body: Request,
    queryParams: Map<String, Any> = emptyMap(),
    crossinline builder: HttpRequestBuilder.() -> Unit = {},
): Result<Unit, DataError> {
    return safeAuthCallEmpty {
        post {
            url(constructRoute(route))
            queryParams.forEach { (key, value) -> parameter(key, value) }
            setBody(body)
            builder()
        }
    }
}

/**
 * GET variant for 204-returning endpoints. Used by `GET /auth/verify?token=...`
 * which returns `204` on success or `400 AUTH_VERIFICATION_TOKEN_INVALID` on
 * failure.
 */
suspend fun HttpClient.getEmptyAuth(
    route: String,
    queryParams: Map<String, Any> = emptyMap(),
    builder: HttpRequestBuilder.() -> Unit = {},
): Result<Unit, DataError> {
    return safeAuthCallEmpty {
        get {
            url(constructRoute(route))
            queryParams.forEach { (key, value) -> parameter(key, value) }
            builder()
        }
    }
}
