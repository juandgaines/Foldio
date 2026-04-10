package com.plcoding.foldio.core.data.util

import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.Result
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import kotlin.coroutines.cancellation.CancellationException

/**
 * Wraps a database operation in a try/catch, mapping exceptions to [DataError.Local].
 * Executes the [update] block on the provided [dispatcher] (typically IO).
 *
 * Usage:
 * ```
 * suspend fun saveItem(item: Item): Result<Unit, DataError.Local> {
 *     return safeDatabaseUpdate(dispatchers.io) {
 *         dao.insert(item.toEntity())
 *     }
 * }
 * ```
 *
 * @param dispatcher The coroutine dispatcher to run the database operation on.
 * @param update The suspend block performing the database operation.
 * @return [Result.Success] with the operation result, or [Result.Failure] with a [DataError.Local].
 */
suspend inline fun <T> safeDatabaseUpdate(
    dispatcher: CoroutineDispatcher,
    crossinline update: suspend () -> T
): Result<T, DataError.Local> {
    return try {
        withContext(dispatcher) {
            Result.Success(update())
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        val isDiskFull = e.message?.contains("disk", ignoreCase = true) == true ||
            e.message?.contains("no space", ignoreCase = true) == true ||
            e.message?.contains("SQLITE_FULL", ignoreCase = true) == true
        Result.Failure(if (isDiskFull) DataError.Local.DISK_FULL else DataError.Local.UNKNOWN)
    }
}
