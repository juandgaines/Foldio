# Cancellation — ensureActive, yield, NonCancellable

Coroutine cancellation is **cooperative** — your code must check for it. Kotlinx suspend functions (delay, withContext, yield) check automatically, but your own loops and catch blocks do not.

## Why Cancellation Matters

When a ViewModel is cleared (screen closed), `viewModelScope` is cancelled. If your coroutine doesn't check, it continues running — wasting resources, writing stale data, or crashing on a dead reference.

---

## Pattern 1: ensureActive() in Catch Blocks

**The most critical pattern.** A generic `catch(e: Exception)` will catch `CancellationException`, silently breaking structured concurrency. Always call `ensureActive()` first:

```kotlin
// ❌ WRONG — catches CancellationException, coroutine stays "alive"
try {
    val response = httpClient.get<ItemDto>(route = "/items/$id")
} catch (e: Exception) {
    // This catches CancellationException too!
    Result.Failure(DataError.Remote.UNKNOWN)
}

// ✅ CORRECT — re-throws CancellationException, handles only real errors
try {
    val response = httpClient.get<ItemDto>(route = "/items/$id")
} catch (e: Exception) {
    coroutineContext.ensureActive()  // Throws if cancelled
    Result.Failure(DataError.Remote.UNKNOWN)
}
```

This is exactly how `platformSafeCall` works in our networking layer:

```kotlin
actual suspend fun <T> platformSafeCall(
    execute: suspend () -> HttpResponse,
    handleResponse: suspend (HttpResponse) -> Result<T, DataError.Remote>
): Result<T, DataError.Remote> {
    return try {
        val response = execute()
        handleResponse(response)
    } catch (e: UnknownHostException) {
        Result.Failure(DataError.Remote.NO_INTERNET)
    } catch (e: SocketTimeoutException) {
        Result.Failure(DataError.Remote.REQUEST_TIMEOUT)
    } catch (e: Exception) {
        coroutineContext.ensureActive()  // ← Critical
        Result.Failure(DataError.Remote.UNKNOWN)
    }
}
```

---

## Pattern 2: ensureActive() in Long Loops

For loops that process many items without calling other suspend functions:

```kotlin
suspend fun processChunks(chunks: List<Chunk>) {
    for (chunk in chunks) {
        ensureActive()  // Check before each iteration
        // Non-suspend processing work
        val compressed = compressChunk(chunk)
        uploadedChunks.add(compressed)
    }
}
```

---

## Pattern 3: yield() for Cooperative Cancellation

`yield()` both checks for cancellation AND gives other coroutines a chance to run:

```kotlin
suspend fun indexFiles(files: List<File>) {
    for (file in files) {
        yield()  // Check cancellation + let other coroutines run
        val metadata = extractMetadata(file)
        index.add(metadata)
    }
}
```

**ensureActive() vs yield():**
- `ensureActive()` — only checks cancellation, does not suspend
- `yield()` — checks cancellation AND suspends to let other coroutines run (fairer scheduling)
- Use `yield()` in tight CPU loops; use `ensureActive()` in I/O loops or catch blocks

---

## Pattern 4: NonCancellable for Cleanup

Cleanup code (closing connections, flushing buffers) must run even if the coroutine is cancelled:

```kotlin
// WebSocket cleanup — MUST run even on cancellation
awaitClose {
    launch(NonCancellable) {
        logger.info("Disconnecting from WebSocket session...")
        _connectionState.value = ConnectionState.DISCONNECTED
        currentSession?.close()
        currentSession = null
    }
}
```

Also useful for database writes that must complete:

```kotlin
suspend fun saveAndCleanup(data: Data) {
    try {
        repository.save(data)
    } finally {
        // Runs even if save() was cancelled
        withContext(NonCancellable) {
            tempFileManager.cleanupTempFiles()
            logger.flush()
        }
    }
}
```

---

## Pattern 5: Never Catch CancellationException

```kotlin
// ❌ NEVER DO THIS
try {
    someWork()
} catch (e: CancellationException) {
    // Swallowing this breaks structured concurrency
    log("Was cancelled, ignoring")
}

// ✅ If you must catch it, always re-throw
try {
    someWork()
} catch (e: CancellationException) {
    log("Was cancelled, cleaning up")
    throw e  // Must re-throw
}

// ✅ Better — use ensureActive() pattern
try {
    someWork()
} catch (e: Exception) {
    coroutineContext.ensureActive()
    handleError(e)
}
```

---

## Pattern 6: isActive Check in While Loops

For long-running workers that loop continuously:

```kotlin
class SyncWorker(
    private val repository: SyncRepository
) {
    suspend fun startSync(scope: CoroutineScope) {
        while (scope.isActive) {  // Exits when scope is cancelled
            val pendingItems = repository.getPendingSync()
            if (pendingItems.isEmpty()) {
                delay(30.seconds)  // Suspends — automatically checks cancellation
                continue
            }

            for (item in pendingItems) {
                ensureActive()
                repository.sync(item)
            }
        }
    }
}
```

---

## Pattern 7: Cancellation in Paginator

From the actual Chirp Paginator — handles cancellation cleanly in pagination logic:

```kotlin
suspend fun loadNextItems() {
    if (isMakingRequest) return
    isMakingRequest = true

    try {
        onRequest(currentKey)
            .onSuccess { items ->
                val newKey = getNextKey(items)
                onSuccess(items, newKey)
                lastRequestKey = currentKey
                currentKey = newKey
            }
            .onFailure { error ->
                onError(DataErrorException(error))
            }
    } catch (e: Exception) {
        coroutineContext.ensureActive()  // Not cancelled? Handle error
        onError(e)
    } finally {
        isMakingRequest = false
    }
}
```

---

## Decision Table

| Situation | Use |
|---|---|
| Generic `catch(e: Exception)` block | `coroutineContext.ensureActive()` first line |
| Processing a large list without other suspend calls | `ensureActive()` per iteration |
| Tight CPU loop where fairness matters | `yield()` per iteration |
| Cleanup that must run (close, flush, delete temp) | `withContext(NonCancellable) { }` |
| Long-running loop (worker, polling) | `while (isActive) { }` |
| Checking if you should start new work | `if (!isActive) return` |
