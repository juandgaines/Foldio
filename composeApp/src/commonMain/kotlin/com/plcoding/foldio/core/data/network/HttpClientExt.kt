package com.plcoding.foldio.core.data.network

import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.Result
import io.ktor.client.HttpClient
import io.ktor.client.call.NoTransformationFoundException
import io.ktor.client.call.body
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.request.patch
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.request.url
import io.ktor.client.statement.HttpResponse

/**
 * Base URL for the Foldio backend API (all endpoints are prefixed with `/api/v1`).
 *
 * Exposed from here so [constructRoute] can turn relative paths like `/auth/login`
 * into a full URL without callers having to know the base URL.
 */
const val BASE_URL_HTTP: String = "https://foldio.pl-coding.com/api/v1"

/**
 * Platform-specific wrapper around an HTTP call that translates network exceptions into
 * [DataError.Remote] failures.
 *
 * Android/JVM handles [IOException] for `NO_INTERNET` and generic [Exception] for `UNKNOWN`,
 * while iOS distinguishes between Darwin-specific socket exceptions.
 */
expect suspend fun <T> platformSafeCall(
    execute: suspend () -> HttpResponse,
    handleResponse: suspend (HttpResponse) -> Result<T, DataError.Remote>,
): Result<T, DataError.Remote>

/**
 * Executes an HTTP call and converts the response (or any thrown network exception)
 * into a [Result] using [responseToResult] and [platformSafeCall].
 */
suspend inline fun <reified T> safeCall(
    noinline execute: suspend () -> HttpResponse,
): Result<T, DataError.Remote> {
    return platformSafeCall(execute = execute) { response ->
        responseToResult(response)
    }
}

/**
 * Maps an [HttpResponse] to a [Result] by inspecting its HTTP status code.
 *
 * 2xx -> attempts to deserialize the body as [T]; returns [DataError.Remote.SERIALIZATION]
 * if the transformation fails. All other status codes map to specific [DataError.Remote] variants.
 */
suspend inline fun <reified T> responseToResult(
    response: HttpResponse,
): Result<T, DataError.Remote> {
    return when (response.status.value) {
        in 200..299 -> {
            try {
                Result.Success(response.body<T>())
            } catch (_: NoTransformationFoundException) {
                Result.Failure(DataError.Remote.SERIALIZATION)
            }
        }
        400 -> Result.Failure(DataError.Remote.BAD_REQUEST)
        401 -> Result.Failure(DataError.Remote.UNAUTHORIZED)
        403 -> Result.Failure(DataError.Remote.FORBIDDEN)
        404 -> Result.Failure(DataError.Remote.NOT_FOUND)
        408 -> Result.Failure(DataError.Remote.REQUEST_TIMEOUT)
        409 -> Result.Failure(DataError.Remote.CONFLICT)
        413 -> Result.Failure(DataError.Remote.PAYLOAD_TOO_LARGE)
        429 -> Result.Failure(DataError.Remote.TOO_MANY_REQUESTS)
        500 -> Result.Failure(DataError.Remote.SERVER_ERROR)
        503 -> Result.Failure(DataError.Remote.SERVICE_UNAVAILABLE)
        else -> Result.Failure(DataError.Remote.UNKNOWN)
    }
}

/**
 * Turns a relative route (e.g. `/auth/login`) into an absolute URL based on [BASE_URL_HTTP].
 * If the caller already passed an absolute URL it is returned untouched.
 */
fun constructRoute(route: String): String {
    return when {
        route.contains(BASE_URL_HTTP) -> route
        route.startsWith("/") -> "$BASE_URL_HTTP$route"
        else -> "$BASE_URL_HTTP/$route"
    }
}

suspend inline fun <reified Request, reified Response : Any> HttpClient.post(
    route: String,
    body: Request,
    queryParams: Map<String, Any> = emptyMap(),
    crossinline builder: HttpRequestBuilder.() -> Unit = {},
): Result<Response, DataError.Remote> {
    return safeCall {
        post {
            url(constructRoute(route))
            queryParams.forEach { (key, value) -> parameter(key, value) }
            setBody(body)
            builder()
        }
    }
}

suspend inline fun <reified Response : Any> HttpClient.get(
    route: String,
    queryParams: Map<String, Any> = emptyMap(),
    crossinline builder: HttpRequestBuilder.() -> Unit = {},
): Result<Response, DataError.Remote> {
    return safeCall {
        get {
            url(constructRoute(route))
            queryParams.forEach { (key, value) -> parameter(key, value) }
            builder()
        }
    }
}

suspend inline fun <reified Request, reified Response : Any> HttpClient.put(
    route: String,
    body: Request,
    queryParams: Map<String, Any> = emptyMap(),
    crossinline builder: HttpRequestBuilder.() -> Unit = {},
): Result<Response, DataError.Remote> {
    return safeCall {
        put {
            url(constructRoute(route))
            queryParams.forEach { (key, value) -> parameter(key, value) }
            setBody(body)
            builder()
        }
    }
}

suspend inline fun <reified Response : Any> HttpClient.delete(
    route: String,
    queryParams: Map<String, Any> = emptyMap(),
    crossinline builder: HttpRequestBuilder.() -> Unit = {},
): Result<Response, DataError.Remote> {
    return safeCall {
        delete {
            url(constructRoute(route))
            queryParams.forEach { (key, value) -> parameter(key, value) }
            builder()
        }
    }
}

/**
 * Variant of [post] for endpoints that return `204 No Content` such as `/auth/logout`
 * and `/auth/password-reset/...`. Treats any 2xx as success without attempting to
 * deserialize a body.
 */
suspend inline fun <reified Request> HttpClient.postEmpty(
    route: String,
    body: Request,
    queryParams: Map<String, Any> = emptyMap(),
    crossinline builder: HttpRequestBuilder.() -> Unit = {},
): Result<Unit, DataError.Remote> {
    return platformSafeCall(
        execute = {
            post {
                url(constructRoute(route))
                queryParams.forEach { (key, value) -> parameter(key, value) }
                setBody(body)
                builder()
            }
        },
        handleResponse = { response ->
            when (response.status.value) {
                in 200..299 -> Result.Success(Unit)
                400 -> Result.Failure(DataError.Remote.BAD_REQUEST)
                401 -> Result.Failure(DataError.Remote.UNAUTHORIZED)
                403 -> Result.Failure(DataError.Remote.FORBIDDEN)
                404 -> Result.Failure(DataError.Remote.NOT_FOUND)
                408 -> Result.Failure(DataError.Remote.REQUEST_TIMEOUT)
                409 -> Result.Failure(DataError.Remote.CONFLICT)
                413 -> Result.Failure(DataError.Remote.PAYLOAD_TOO_LARGE)
                429 -> Result.Failure(DataError.Remote.TOO_MANY_REQUESTS)
                500 -> Result.Failure(DataError.Remote.SERVER_ERROR)
                503 -> Result.Failure(DataError.Remote.SERVICE_UNAVAILABLE)
                else -> Result.Failure(DataError.Remote.UNKNOWN)
            }
        },
    )
}

suspend inline fun <reified Request, reified Response : Any> HttpClient.patch(
    route: String,
    body: Request,
    queryParams: Map<String, Any> = emptyMap(),
    crossinline builder: HttpRequestBuilder.() -> Unit = {},
): Result<Response, DataError.Remote> {
    return safeCall {
        patch {
            url(constructRoute(route))
            queryParams.forEach { (key, value) -> parameter(key, value) }
            setBody(body)
            builder()
        }
    }
}

/**
 * Variant of [delete] for endpoints that return `204 No Content`.
 * Treats any 2xx as success without attempting to deserialize a body.
 */
suspend inline fun HttpClient.deleteEmpty(
    route: String,
    queryParams: Map<String, Any> = emptyMap(),
    crossinline builder: HttpRequestBuilder.() -> Unit = {},
): Result<Unit, DataError.Remote> {
    return platformSafeCall(
        execute = {
            delete {
                url(constructRoute(route))
                queryParams.forEach { (key, value) -> parameter(key, value) }
                builder()
            }
        },
        handleResponse = { response ->
            when (response.status.value) {
                in 200..299 -> Result.Success(Unit)
                400 -> Result.Failure(DataError.Remote.BAD_REQUEST)
                401 -> Result.Failure(DataError.Remote.UNAUTHORIZED)
                403 -> Result.Failure(DataError.Remote.FORBIDDEN)
                404 -> Result.Failure(DataError.Remote.NOT_FOUND)
                408 -> Result.Failure(DataError.Remote.REQUEST_TIMEOUT)
                409 -> Result.Failure(DataError.Remote.CONFLICT)
                413 -> Result.Failure(DataError.Remote.PAYLOAD_TOO_LARGE)
                429 -> Result.Failure(DataError.Remote.TOO_MANY_REQUESTS)
                500 -> Result.Failure(DataError.Remote.SERVER_ERROR)
                503 -> Result.Failure(DataError.Remote.SERVICE_UNAVAILABLE)
                else -> Result.Failure(DataError.Remote.UNKNOWN)
            }
        },
    )
}
