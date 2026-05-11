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

/**
 * Unwraps a [Result.Success] or hands the [Result.Failure]'s error to the caller
 * via [onFailure], which MUST diverge (`return` / `throw`) — Kotlin's `Nothing`
 * return type enforces this at the type level.
 *
 * Lets call sites flatten the common "early-return on failure, continue with the
 * unwrapped value" pattern from a `when (result) { Success -> ...; Failure -> return ... }`
 * ladder to a single line:
 *
 *     val params = paramsResult.getOrElse { return Result.Failure(it) }
 *
 * EXT-005 from the Phase 6c external review.
 */
inline fun <D, E : Error> Result<D, E>.getOrElse(onFailure: (E) -> Nothing): D =
    when (this) {
        is Result.Success -> data
        is Result.Failure -> onFailure(error)
    }
