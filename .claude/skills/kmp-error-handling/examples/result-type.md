# KMP Result Type & DataError Definition

Complete implementation of the Result sealed interface and DataError type.

## Result Sealed Interface

File: `core/domain/src/commonMain/kotlin/com/yourcompany/core/domain/util/Result.kt`

```kotlin
package com.yourcompany.core.domain.util

sealed interface Result<out D, out E: Error> {
    data class Success<out D>(val data: D): Result<D, Nothing>
    data class Failure<out E: Error>(val error: E): Result<Nothing, E>
}

typealias EmptyResult<E> = Result<Unit, E>
```

## Result Extensions

File: `core/domain/src/commonMain/kotlin/com/yourcompany/core/domain/util/ResultExtensions.kt`

```kotlin
package com.yourcompany.core.domain.util

// Transform the success value, maintain failure
inline fun <T, U, E: Error> Result<T, E>.map(transform: (T) -> U): Result<U, E> {
    return when(this) {
        is Result.Success -> Result.Success(transform(this.data))
        is Result.Failure -> Result.Failure(this.error)
    }
}

// React to success, pass through failure unchanged
inline fun <T, E: Error> Result<T, E>.onSuccess(block: (T) -> Unit): Result<T, E> {
    if (this is Result.Success) block(this.data)
    return this
}

// React to failure, pass through success unchanged
inline fun <T, E: Error> Result<T, E>.onFailure(block: (E) -> Unit): Result<T, E> {
    if (this is Result.Failure) block(this.error)
    return this
}

// Drop success data, keep error
fun <T, E: Error> Result<T, E>.asEmptyResult(): Result<Unit, E> {
    return when(this) {
        is Result.Success -> Result.Success(Unit)
        is Result.Failure -> Result.Failure(this.error)
    }
}

// Get or null pattern
fun <T, E: Error> Result<T, E>.getOrNull(): T? {
    return when(this) {
        is Result.Success -> this.data
        is Result.Failure -> null
    }
}

// Get or throw pattern
fun <T, E: Error> Result<T, E>.getOrThrow(): T {
    return when(this) {
        is Result.Success -> this.data
        is Result.Failure -> throw DataErrorException(this.error as? DataError ?: throw IllegalStateException())
    }
}
```

## Error Base Interface

File: `core/domain/src/commonMain/kotlin/com/yourcompany/core/domain/util/Error.kt`

```kotlin
package com.yourcompany.core.domain.util

interface Error
```

## DataError Sealed Interface

File: `core/domain/src/commonMain/kotlin/com/yourcompany/core/domain/util/DataError.kt`

```kotlin
package com.yourcompany.core.domain.util

sealed interface DataError: Error {
    enum class Remote: DataError {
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

    enum class Local: DataError {
        DISK_FULL,
        NOT_FOUND,
        UNKNOWN
    }

    enum class Connection: DataError {
        NOT_CONNECTED,
        MESSAGE_SEND_FAILED
    }
}
```

## DataError to UiText Mapping

File: `core/presentation/src/commonMain/kotlin/com/yourcompany/core/presentation/util/DataErrorToUiText.kt`

```kotlin
package com.yourcompany.core.presentation.util

import com.yourcompany.core.domain.util.DataError
import com.yourcompany.core.presentation.R.string as StringRes
import com.yourcompany.core.presentation.UiText

fun DataError.toUiText(): UiText {
    return when(this) {
        DataError.Remote.BAD_REQUEST -> UiText.Resource(StringRes.error_bad_request)
        DataError.Remote.UNAUTHORIZED -> UiText.Resource(StringRes.error_unauthorized)
        DataError.Remote.FORBIDDEN -> UiText.Resource(StringRes.error_forbidden)
        DataError.Remote.NOT_FOUND -> UiText.Resource(StringRes.error_not_found)
        DataError.Remote.REQUEST_TIMEOUT -> UiText.Resource(StringRes.error_request_timeout)
        DataError.Remote.CONFLICT -> UiText.Resource(StringRes.error_conflict)
        DataError.Remote.TOO_MANY_REQUESTS -> UiText.Resource(StringRes.error_too_many_requests)
        DataError.Remote.PAYLOAD_TOO_LARGE -> UiText.Resource(StringRes.error_payload_too_large)
        DataError.Remote.SERVER_ERROR -> UiText.Resource(StringRes.error_server)
        DataError.Remote.SERVICE_UNAVAILABLE -> UiText.Resource(StringRes.error_service_unavailable)
        DataError.Remote.NO_INTERNET -> UiText.Resource(StringRes.error_no_internet)
        DataError.Remote.SERIALIZATION -> UiText.Resource(StringRes.error_serialization)
        DataError.Remote.UNKNOWN -> UiText.Resource(StringRes.error_unknown)
        DataError.Local.DISK_FULL -> UiText.Resource(StringRes.error_disk_full)
        DataError.Local.NOT_FOUND -> UiText.Resource(StringRes.error_not_found)
        DataError.Local.UNKNOWN -> UiText.Resource(StringRes.error_unknown)
        DataError.Connection.NOT_CONNECTED -> UiText.Resource(StringRes.error_no_internet)
        DataError.Connection.MESSAGE_SEND_FAILED -> UiText.Resource(StringRes.error_unable_to_send_message)
    }
}
```

## Safe Database Update Wrapper

File: `core/data/src/commonMain/kotlin/com/yourcompany/core/data/util/SafeDatabaseUpdate.kt`

```kotlin
package com.yourcompany.core.data.util

import com.yourcompany.core.domain.util.DataError
import com.yourcompany.core.domain.util.Result
import androidx.room.withTransaction
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

suspend inline fun <T> safeDatabaseUpdate(
    dispatcher: CoroutineDispatcher,
    update: suspend () -> T
): Result<T, DataError.Local> {
    return withContext(dispatcher) {
        try {
            Result.Success(update())
        } catch (_: android.database.sqlite.SQLiteException) {
            Result.Failure(DataError.Local.DISK_FULL)
        } catch (_: Exception) {
            Result.Failure(DataError.Local.UNKNOWN)
        }
    }
}

// For Room @Transaction blocks
suspend inline fun <T> safeDatabaseTransaction(
    database: androidx.room.RoomDatabase,
    noinline block: suspend () -> T
): Result<T, DataError.Local> {
    return try {
        Result.Success(database.withTransaction(block))
    } catch (_: android.database.sqlite.SQLiteException) {
        Result.Failure(DataError.Local.DISK_FULL)
    } catch (_: Exception) {
        Result.Failure(DataError.Local.UNKNOWN)
    }
}
```

## DataErrorException Bridge

File: `core/domain/src/commonMain/kotlin/com/yourcompany/core/domain/util/DataErrorException.kt`

```kotlin
package com.yourcompany.core.domain.util

class DataErrorException(val error: DataError) : Exception(
    when(error) {
        DataError.Remote.NO_INTERNET -> "No internet connection"
        DataError.Remote.SERVER_ERROR -> "Server error"
        DataError.Remote.UNAUTHORIZED -> "Unauthorized"
        DataError.Local.DISK_FULL -> "Disk full"
        else -> error.toString()
    }
)
```

## Usage Examples

### Simple onSuccess/onFailure Chain

```kotlin
service.getItems()
    .onSuccess { items ->
        _state.update { it.copy(items = items) }
    }
    .onFailure { error ->
        _state.update { it.copy(errorMessage = error.toUiText()) }
    }
```

### Map and Chain

```kotlin
service.getUser(id)
    .map { it.toUiModel() }
    .onSuccess { uiUser ->
        _state.update { it.copy(user = uiUser) }
    }
    .onFailure { error ->
        sendEvent(MyEvent.ShowError(error.toUiText()))
    }
```

### Convert to EmptyResult (Drop Data)

```kotlin
service.deleteItem(id)
    .asEmptyResult()
    .onSuccess {
        eventChannel.send(MyEvent.ItemDeleted)
    }
    .onFailure { error ->
        _state.update { it.copy(error = error.toUiText()) }
    }
```
