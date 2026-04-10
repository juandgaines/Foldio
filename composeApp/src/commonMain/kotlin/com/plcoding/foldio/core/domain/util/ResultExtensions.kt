package com.plcoding.foldio.core.domain.util

inline fun <D, E : Error, R> Result<D, E>.map(transform: (D) -> R): Result<R, E> {
    return when (this) {
        is Result.Success -> Result.Success(transform(data))
        is Result.Failure -> Result.Failure(error)
    }
}

inline fun <D, E : Error> Result<D, E>.onSuccess(block: (D) -> Unit): Result<D, E> {
    if (this is Result.Success) block(data)
    return this
}

inline fun <D, E : Error> Result<D, E>.onFailure(block: (E) -> Unit): Result<D, E> {
    if (this is Result.Failure) block(error)
    return this
}

fun <E : Error> Result<*, E>.asEmptyResult(): EmptyResult<E> {
    return when (this) {
        is Result.Success -> Result.Success(Unit)
        is Result.Failure -> Result.Failure(error)
    }
}
