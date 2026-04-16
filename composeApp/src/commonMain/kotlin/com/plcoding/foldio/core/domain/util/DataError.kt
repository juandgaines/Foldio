package com.plcoding.foldio.core.domain.util

/**
 * Top-level error taxonomy for repository results.
 *
 * Intentionally NOT `sealed`: Kotlin 2.x sealed hierarchies require all direct
 * subclasses to live in the same package, which conflicts with the per-feature
 * ownership of error types (see `feedback_error_layer_boundaries` in memory —
 * e.g. `FileManagementError` lives in the file-management feature's domain).
 * The [com.plcoding.foldio.core.presentation.util.toUiText] `when` keeps an
 * `else -> error_unknown` catch-all so feature sub-types that don't route
 * through their own mapping still render safely.
 */
interface DataError : Error {

    enum class Remote : DataError {
        BAD_REQUEST,
        UNAUTHORIZED,
        FORBIDDEN,
        NOT_FOUND,
        REQUEST_TIMEOUT,
        CONFLICT,
        TOO_MANY_REQUESTS,
        PAYLOAD_TOO_LARGE,
        SERVER_ERROR,
        SERVICE_UNAVAILABLE,
        NO_INTERNET,
        SERIALIZATION,
        UNKNOWN
    }

    enum class Local : DataError {
        DISK_FULL,
        NOT_FOUND,
        UNKNOWN
    }

    enum class Connection : DataError {
        NOT_CONNECTED,
        MESSAGE_SEND_FAILED
    }
}
