---
name: kmp-error-handling
description: Implement error handling with sealed Result types, DataError categories, and UiText conversion. Use when handling errors, creating Result types, validating input, or converting errors to UI messages.
---

# KMP Error Handling Pattern

This KMP/CMP architecture uses a custom `Result<D, E>` sealed interface instead of throwing exceptions. This approach makes error paths explicit and type-safe across all layers.

## Result Type Overview

The `Result` type has two variants: `Success<D>` (holds data) and `Failure<E>` (holds error).

```kotlin
sealed interface Result<out D, out E: Error> {
    data class Success<D>(val data: D): Result<D, Nothing>
    data class Failure<E: Error>(val error: E): Result<Nothing, E>
}
typealias EmptyResult<E> = Result<Unit, E>
```

### Key Extensions

| Extension | Purpose |
|-----------|---------|
| `.map { }` | Transform success value (returns new Result) |
| `.onSuccess { }` | React to success (returns same Result for chaining) |
| `.onFailure { }` | React to failure (returns same Result for chaining) |
| `.asEmptyResult()` | Convert `Result<T, E>` to `EmptyResult<E>` |

## DataError Categories

`DataError` is a sealed interface with three distinct categories:

### Remote (HTTP/Network)
- BAD_REQUEST (400), UNAUTHORIZED (401), FORBIDDEN (403), NOT_FOUND (404)
- REQUEST_TIMEOUT (408), CONFLICT (409), TOO_MANY_REQUESTS (429), PAYLOAD_TOO_LARGE (413)
- SERVER_ERROR (500), SERVICE_UNAVAILABLE (503)
- NO_INTERNET, SERIALIZATION, UNKNOWN

### Local (Database)
- DISK_FULL, NOT_FOUND, UNKNOWN

### Connection (WebSocket)
- NOT_CONNECTED, MESSAGE_SEND_FAILED

## Custom Validation Errors

For domain-level validation beyond network/database errors, create a sealed interface extending `Error` in your feature's domain module:

```kotlin
sealed interface FeatureValidationError : Error {
    enum class EmailError : FeatureValidationError {
        EMPTY, INVALID_FORMAT, TOO_LONG
    }
    enum class PasswordError : FeatureValidationError {
        EMPTY, TOO_SHORT, MISSING_UPPERCASE, MISSING_DIGIT
    }
}
```

Then use in validators:

```kotlin
fun validate(email: String): Result<Unit, EmailError> {
    if (email.isBlank()) return Result.Failure(EmailError.EMPTY)
    return Result.Success(Unit)
}
```

## Error-to-UiText Conversion

Every `DataError` variant maps to a localized string resource via `DataError.toUiText()`:

```kotlin
fun DataError.toUiText(): UiText = when(this) {
    DataError.Remote.UNAUTHORIZED -> UiText.Resource(Res.string.error_unauthorized)
    DataError.Remote.NO_INTERNET -> UiText.Resource(Res.string.error_no_internet)
    DataError.Local.DISK_FULL -> UiText.Resource(Res.string.error_disk_full)
    // ... all variants
}
```

For custom validation errors, create a similar extension mapping to string resources.

## Safe Database Operations

Wrap Room database calls with `safeDatabaseUpdate`:

```kotlin
suspend inline fun <T> safeDatabaseUpdate(
    update: suspend () -> T
): Result<T, DataError.Local> = try {
    Result.Success(update())
} catch(_: SQLiteException) {
    Result.Failure(DataError.Local.DISK_FULL)
}
```

## Full Code Examples

See **examples/result-type.md** for:
- Complete Result sealed interface and extensions
- Full DataError definition with all variants
- DataError.toUiText() mapping function
- safeDatabaseUpdate implementation
- DataErrorException class

See **examples/validation-pattern.md** for:
- Feature-specific validation error sealed interface
- Validator class implementation
- Custom error-to-UiText mapping
- ViewModel integration with validation + API chaining

## See Also

- **kmp-api-service** — Making safe API calls that return `Result<T, DataError.Remote>`
- **kmp-dispatcher-provider** — Managing coroutine context in error-handling operations
- Full code examples in examples/ directory for complete patterns
