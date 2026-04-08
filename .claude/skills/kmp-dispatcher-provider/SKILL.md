---
name: kmp-dispatcher-provider
description: Inject coroutine dispatchers via DispatcherProvider for testability. Use when adding withContext, main-safety, background coroutines, or writing tests that control dispatchers in Android or KMP.
---

# KMP Dispatcher Provider

Injecting coroutine dispatchers via a `DispatcherProvider` interface enables testability and main-safety. Instead of hardcoding `Dispatchers.IO` / `Dispatchers.Main` / `Dispatchers.Default`, inject a `DispatcherProvider` that can be swapped between production (`StandardDispatcherProvider`) and test (`TestDispatcherProvider`) implementations.

## Quick Start

Load only the file relevant to your current task:

| Task | File |
|---|---|
| Set up DispatcherProvider from scratch | `examples/interface-and-impls.md` |
| Add dispatcher injection to a service/repository | `examples/usage-patterns.md` |
| Write tests with TestDispatcherProvider | `examples/testing.md` |

## Core Interface

```kotlin
interface DispatcherProvider {
    val main: CoroutineDispatcher
    val io: CoroutineDispatcher
    val default: CoroutineDispatcher
}
```

## Which Dispatcher to Use

| Dispatcher | Use For | Examples |
|---|---|---|
| `dispatchers.io` | I/O operations | Network calls, database, file I/O, DataStore |
| `dispatchers.default` | CPU-intensive work | Encryption, compression, JSON parsing |
| `dispatchers.main` | UI updates | Updating StateFlow, navigation |

## Key Rules

- Always inject `DispatcherProvider` — never hardcode `Dispatchers.*`
- Use `withContext(dispatchers.io)` for I/O, `.default` for CPU, `.main` for UI
- Register once in Koin via `dispatcherModule`
- Test with `TestDispatcherProvider(UnconfinedTestDispatcher())` for synchronous execution
- Wrap all blocking operations to keep the main thread responsive

## Directory Structure

```
core/
  domain/src/commonMain/.../coroutines/
    DispatcherProvider.kt                 # Interface
  data/src/commonMain/.../coroutines/
    StandardDispatcherProvider.kt         # Production impl
  data/src/commonMain/.../di/
    DispatcherModule.kt                   # Koin registration
  test/src/commonMain/.../coroutines/
    TestDispatcherProvider.kt             # Test impl
```

## Related Skills

- **kmp-encryption** — CPU-intensive crypto with `withContext(dispatchers.default)`
- **kmp-api-service** — Ktor calls with `withContext(dispatchers.io)`
- **kmp-chunked-upload** — Large file I/O with `withContext(dispatchers.io)`
