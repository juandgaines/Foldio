# DispatcherProvider Interface & Implementations

## Interface Definition

**File:** `core/domain/src/commonMain/kotlin/com/plcoding/core/domain/coroutines/DispatcherProvider.kt`

```kotlin
package com.plcoding.core.domain.coroutines

import kotlinx.coroutines.CoroutineDispatcher

/**
 * Interface for injecting coroutine dispatchers. Enables main-safe code and testability.
 *
 * In production, use [StandardDispatcherProvider] with real Dispatchers.
 * In tests, use [TestDispatcherProvider] with TestDispatcher for synchronous execution.
 *
 * Example usage:
 * ```
 * class MyService(private val dispatchers: DispatcherProvider) {
 *     suspend fun doWork(): Result<Data, Error> {
 *         return withContext(dispatchers.io) {
 *             // I/O work here
 *         }
 *     }
 * }
 * ```
 */
interface DispatcherProvider {

    /**
     * Main UI thread dispatcher.
     *
     * Use for:
     * - UI state updates
     * - Non-blocking UI operations
     *
     * In production: [Dispatchers.Main]
     * In tests: [UnconfinedTestDispatcher]
     */
    val main: CoroutineDispatcher

    /**
     * I/O dispatcher for non-blocking I/O operations.
     *
     * Use for:
     * - Network calls (HTTP, WebSocket)
     * - Database queries
     * - File I/O
     * - Reading from DataStore
     *
     * In production: [Dispatchers.IO]
     * In tests: [UnconfinedTestDispatcher]
     */
    val io: CoroutineDispatcher

    /**
     * Default dispatcher for CPU-intensive work.
     *
     * Use for:
     * - Cryptography (encryption, decryption)
     * - Compression/decompression
     * - JSON serialization
     * - Heavy calculations
     *
     * In production: [Dispatchers.Default]
     * In tests: [UnconfinedTestDispatcher]
     */
    val default: CoroutineDispatcher
}
```

## Production Implementation

**File:** `core/data/src/commonMain/kotlin/com/plcoding/core/data/coroutines/StandardDispatcherProvider.kt`

```kotlin
package com.plcoding.core.data.coroutines

import com.plcoding.core.domain.coroutines.DispatcherProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CoroutineDispatcher

/**
 * Production implementation of [DispatcherProvider].
 * Uses actual Kotlin coroutine dispatchers for real application execution.
 *
 * Registered in Koin as singleton to be injected throughout the app.
 */
object StandardDispatcherProvider : DispatcherProvider {

    override val main: CoroutineDispatcher
        get() = Dispatchers.Main

    override val io: CoroutineDispatcher
        get() = Dispatchers.IO

    override val default: CoroutineDispatcher
        get() = Dispatchers.Default
}
```

## Test Implementation

**File:** `core/test/src/commonMain/kotlin/com/plcoding/core/test/coroutines/TestDispatcherProvider.kt`

```kotlin
package com.plcoding.core.test.coroutines

import com.plcoding.core.domain.coroutines.DispatcherProvider
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher

/**
 * Test implementation of [DispatcherProvider].
 *
 * All dispatchers are the same [TestDispatcher], allowing synchronous and
 * deterministic test execution.
 *
 * Default uses [UnconfinedTestDispatcher] which executes work immediately.
 */
class TestDispatcherProvider(
    val testDispatcher: TestDispatcher = UnconfinedTestDispatcher()
) : DispatcherProvider {

    override val main: CoroutineDispatcher
        get() = testDispatcher

    override val io: CoroutineDispatcher
        get() = testDispatcher

    override val default: CoroutineDispatcher
        get() = testDispatcher
}
```

## Koin Registration

**File:** `core/data/src/commonMain/kotlin/com/plcoding/core/data/di/DispatcherModule.kt`

```kotlin
package com.plcoding.core.data.di

import com.plcoding.core.data.coroutines.StandardDispatcherProvider
import com.plcoding.core.domain.coroutines.DispatcherProvider
import org.koin.core.module.dsl.singleOf
import org.koin.dsl.bind
import org.koin.dsl.module

val dispatcherModule = module {
    singleOf(::StandardDispatcherProvider).bind<DispatcherProvider>()
}
```

**Wire into** `composeApp/.../di/InitKoin.kt`:

```kotlin
fun initKoin(config: KoinAppDeclaration = {}) {
    startKoin {
        config()
        modules(
            dispatcherModule,
            // ... other modules
        )
    }
}
```
