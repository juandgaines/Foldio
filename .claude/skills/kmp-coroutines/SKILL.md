---
name: kmp-coroutines
description: Coroutine patterns for KMP — cancellation checks, main-safety with withContext, converting blocking/callback code to suspend functions, supervisorScope vs coroutineScope for parallel tasks, async/Deferred, callbackFlow, and NonCancellable cleanup. Use when writing suspend functions, launching parallel coroutines, wrapping blocking I/O, handling cancellation, bridging callbacks to coroutines, or structuring concurrent work in a KMP project.
---

# KMP Coroutine Patterns

Practical patterns for writing correct, cancellable, main-safe coroutine code in Kotlin Multiplatform.

## Quick Reference — Which Pattern Do I Need?

| Situation | Pattern | Example file to load |
|---|---|---|
| Blocking I/O needs to run off main thread | `withContext(dispatchers.io)` | `examples/main-safety.md` |
| CPU-intensive work (crypto, parsing) | `withContext(dispatchers.default)` | `examples/main-safety.md` |
| Catch block might swallow CancellationException | `coroutineContext.ensureActive()` | `examples/cancellation.md` |
| Long loop should check for cancellation | `ensureActive()` or `yield()` | `examples/cancellation.md` |
| Cleanup must run even if cancelled | `withContext(NonCancellable)` | `examples/cancellation.md` |
| Multiple independent tasks in parallel | `supervisorScope { async { } }` + `awaitAll()` | `examples/parallel-tasks.md` |
| Multiple dependent tasks — fail all if one fails | `coroutineScope { async { } }` + `awaitAll()` | `examples/parallel-tasks.md` |
| Callback-based API → single suspend result | `suspendCancellableCoroutine` | `examples/callback-bridge.md` |
| Callback-based API → continuous stream of values | `callbackFlow { }` + `awaitClose` | `examples/callback-bridge.md` |

## Core Principles

### 1. Structured Concurrency
Every coroutine has a parent scope. When the parent is cancelled, all children are cancelled. Never use `GlobalScope` — use `viewModelScope`, `lifecycleScope`, or a Koin-provided `CoroutineScope(SupervisorJob())`.

### 2. Cancellation is Cooperative
Cancellation only works if your code checks for it. `suspend` functions from kotlinx.coroutines (delay, yield, withContext, Flow operators) check automatically. Your own loops and catch blocks must check manually.

### 3. Main-Safety
A function is "main-safe" if it can be called from the main thread without blocking. Achieve this by wrapping blocking work in `withContext(dispatchers.io)` or `withContext(dispatchers.default)`. Always inject dispatchers via `DispatcherProvider` for testability.

### 4. One Exception Shouldn't Kill Everything (Usually)
Use `supervisorScope` when child failures should be isolated. Use `coroutineScope` when any failure should cancel all siblings (all-or-nothing).

## supervisorScope vs coroutineScope

```
coroutineScope {          supervisorScope {
  async { taskA() }         async { taskA() }
  async { taskB() }         async { taskB() }
}                          }
```

| | `coroutineScope` | `supervisorScope` |
|---|---|---|
| Child fails | **All siblings cancelled** | **Other siblings continue** |
| Use case | All-or-nothing (transaction) | Best-effort (parallel transforms) |
| Error handling | Parent catches the exception | Each `async` must handle its own errors or `await()` throws |
| Example | Fetch user + preferences together (both needed) | Transform N items in parallel (partial results OK) |

## Key Design Rules

- ✓ Inject dispatchers via `DispatcherProvider` — never hardcode `Dispatchers.IO`
- ✓ Call `ensureActive()` in every generic `catch(e: Exception)` block before handling
- ✓ Use `withContext(NonCancellable)` for resource cleanup (close connections, flush)
- ✓ Use `supervisorScope` + `async` when parallel tasks are independent
- ✓ Use `callbackFlow` + `awaitClose` to bridge platform callbacks to Flow
- ✓ Use `suspendCancellableCoroutine` + `invokeOnCancellation` for one-shot callbacks
- ✗ Do NOT catch `CancellationException` — it breaks structured concurrency
- ✗ Do NOT use `GlobalScope` — use scoped coroutine contexts
- ✗ Do NOT call blocking functions on `Dispatchers.Main` without `withContext`
- ✗ Do NOT forget `awaitClose` in `callbackFlow` — it causes resource leaks

## See Also

- **examples/main-safety.md** — withContext patterns, wrapping blocking code, dispatcher selection
- **examples/cancellation.md** — ensureActive, yield, NonCancellable, CancellationException handling
- **examples/parallel-tasks.md** — supervisorScope, coroutineScope, async/Deferred, awaitAll
- **examples/callback-bridge.md** — suspendCancellableCoroutine, callbackFlow, awaitClose
- **kmp-dispatcher-provider** skill — DispatcherProvider interface for testable dispatcher injection
- **kmp-observe-events** skill — Lifecycle-aware Flow collection with ObserveAsEvents
- **kmp-error-handling** skill — Result type used alongside coroutine patterns
