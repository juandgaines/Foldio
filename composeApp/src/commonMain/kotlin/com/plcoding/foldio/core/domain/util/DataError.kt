package com.plcoding.foldio.core.domain.util

sealed interface DataError : Error {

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

    sealed interface ItemConflict : DataError {
        data object DuplicateName : ItemConflict
        data object CircularMove : ItemConflict
        data class VersionConflict(val currentVersionId: String) : ItemConflict
        data object ActiveUpload : ItemConflict
    }
}
