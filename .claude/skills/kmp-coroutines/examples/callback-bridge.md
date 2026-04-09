# Callback Bridge — suspendCancellableCoroutine & callbackFlow

Platform APIs (Android SDK, iOS Foundation, Swing) use callbacks. These patterns convert them into structured coroutine code.

## Two Patterns — Pick One

| Need | Pattern | Result type |
|---|---|---|
| One-shot result (open dialog, get location once) | `suspendCancellableCoroutine` | Single value (`T`) |
| Continuous stream (connectivity, sensor, notifications) | `callbackFlow` + `awaitClose` | `Flow<T>` |

---

## Pattern 1: suspendCancellableCoroutine — One-Shot Callbacks

Wraps a callback-based API into a single suspend call. The coroutine suspends until `resume()` is called.

### Desktop File Picker

```kotlin
private suspend fun pickImage(title: String): File? {
    return suspendCancellableCoroutine { continuation ->
        var fileDialog: FileDialog? = null

        // Cleanup if coroutine is cancelled while dialog is open
        continuation.invokeOnCancellation {
            SwingUtilities.invokeLater {
                fileDialog?.dispose()
            }
        }

        SwingUtilities.invokeLater {
            try {
                fileDialog = FileDialog(Frame(), title, FileDialog.LOAD)
                fileDialog!!.filenameFilter = FilenameFilter { _, name ->
                    name.endsWith(".png") || name.endsWith(".jpg")
                }
                fileDialog!!.isVisible = true  // Blocks Swing thread until user picks

                val selectedFile = fileDialog!!.file?.let {
                    File(fileDialog!!.directory, it)
                }
                continuation.resume(selectedFile)
            } catch (_: Exception) {
                continuation.resume(null)
            }
        }
    }
}

// Usage — reads like sequential code
suspend fun onPickImage() {
    val file = pickImage("Select Profile Picture")
    if (file != null) {
        val bytes = withContext(dispatchers.io) {
            Files.readAllBytes(file.toPath())
        }
        uploadImage(bytes)
    }
}
```

### Key Rules for suspendCancellableCoroutine

- ✓ Always use `suspendCancellableCoroutine` (not `suspendCoroutine`) — supports cancellation
- ✓ Call `continuation.resume(value)` exactly once
- ✓ Register `invokeOnCancellation { }` to clean up resources
- ✗ Do NOT call `resume()` twice — throws IllegalStateException
- ✗ Do NOT forget `invokeOnCancellation` — causes resource leaks

### Generic Pattern

```kotlin
suspend fun <T> awaitCallback(
    register: (callback: (T) -> Unit) -> Disposable
): T = suspendCancellableCoroutine { continuation ->
    val disposable = register { result ->
        continuation.resume(result)
    }

    continuation.invokeOnCancellation {
        disposable.dispose()
    }
}
```

---

## Pattern 2: callbackFlow — Continuous Callback Streams

Wraps a callback-based API that emits multiple values over time into a reactive `Flow<T>`.

### Android Connectivity Observer

```kotlin
actual val isConnected: Flow<Boolean> = callbackFlow {
    // Emit initial state
    val initiallyConnected = connectivityManager.activeNetwork?.let { network ->
        connectivityManager.getNetworkCapabilities(network)
            ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    } ?: false
    send(initiallyConnected)

    // Register callback for ongoing updates
    val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            trySend(true)
        }

        override fun onLost(network: Network) {
            trySend(false)
        }

        override fun onCapabilitiesChanged(
            network: Network,
            networkCapabilities: NetworkCapabilities
        ) {
            val connected = networkCapabilities.hasCapability(
                NetworkCapabilities.NET_CAPABILITY_VALIDATED
            )
            trySend(connected)
        }
    }

    connectivityManager.registerDefaultNetworkCallback(callback)

    // REQUIRED — cleanup when Flow collection stops
    awaitClose {
        connectivityManager.unregisterNetworkCallback(callback)
    }
}
```

### iOS Lifecycle Observer

```kotlin
actual val isInForeground: Flow<Boolean> = callbackFlow {
    // Emit initial state
    val currentState = UIApplication.sharedApplication.applicationState
    val isCurrentlyInForeground = when (currentState) {
        UIApplicationState.UIApplicationStateActive -> true
        UIApplicationState.UIApplicationStateInactive -> true
        else -> false
    }
    send(isCurrentlyInForeground)

    // Register observers
    val notificationCenter = NSNotificationCenter.defaultCenter

    val foregroundObserver = notificationCenter.addObserverForName(
        name = UIApplicationDidBecomeActiveNotification,
        `object` = null,
        queue = NSOperationQueue.mainQueue
    ) {
        trySend(true)
    }

    val backgroundObserver = notificationCenter.addObserverForName(
        name = UIApplicationDidEnterBackgroundNotification,
        `object` = null,
        queue = NSOperationQueue.mainQueue
    ) {
        trySend(false)
    }

    // REQUIRED — cleanup both observers
    awaitClose {
        notificationCenter.removeObserver(foregroundObserver)
        notificationCenter.removeObserver(backgroundObserver)
    }
}
```

### Desktop Polling as callbackFlow

When there's no callback API, use polling inside callbackFlow:

```kotlin
actual val isConnected: Flow<Boolean> = callbackFlow {
    while (currentCoroutineContext().isActive) {
        val connected = withContext(dispatchers.io) {
            connectivityTargets.any { target ->
                try {
                    Socket().use {
                        it.soTimeout = 3000
                        it.connect(target)
                        true
                    }
                } catch (_: Exception) {
                    coroutineContext.ensureActive()
                    false
                }
            }
        }
        send(connected)
        delay(5.seconds)
    }

    awaitClose { }  // Still required even if empty
}
```

### Key Rules for callbackFlow

- ✓ Always end with `awaitClose { }` — even if cleanup is empty
- ✓ Use `send()` for initial values (suspends if buffer full)
- ✓ Use `trySend()` inside callbacks (non-suspending, drops if buffer full)
- ✓ Unregister all callbacks/observers in `awaitClose`
- ✓ Use `launch(NonCancellable)` inside `awaitClose` for async cleanup
- ✗ Do NOT forget `awaitClose` — the flow will complete immediately
- ✗ Do NOT use `send()` inside callbacks — it's a suspend function, callbacks aren't suspend

### send() vs trySend()

| Method | Suspends? | Use in |
|---|---|---|
| `send(value)` | Yes (waits for buffer space) | Coroutine context (initial value, loops) |
| `trySend(value)` | No (drops if full) | Callbacks (non-suspend context) |

---

## Pattern 3: WebSocket with callbackFlow + NonCancellable Cleanup

Combining callbackFlow with proper WebSocket lifecycle:

```kotlin
private fun createWebSocketFlow(token: String): Flow<IncomingMessage> = callbackFlow {
    val session = httpClient.webSocketSession {
        url(constructWsRoute("/messages"))
        header("Authorization", "Bearer $token")
    }
    currentSession = session

    _connectionState.value = ConnectionState.CONNECTED

    try {
        session.incoming.consumeEach { frame ->
            when (frame) {
                is Frame.Text -> {
                    val message = json.decodeFromString<IncomingMessage>(frame.readText())
                    send(message)
                }
                else -> Unit
            }
        }
    } catch (e: Exception) {
        coroutineContext.ensureActive()
        logger.error("WebSocket error", e)
    }

    // Critical cleanup — must run even on cancellation
    awaitClose {
        launch(NonCancellable) {
            logger.info("Disconnecting from WebSocket...")
            _connectionState.value = ConnectionState.DISCONNECTED
            currentSession?.close()
            currentSession = null
        }
    }
}
```

---

## Summary

| API Pattern | Bridge To | Key Method |
|---|---|---|
| Callback with single result | `suspend fun` | `suspendCancellableCoroutine { continuation -> }` |
| Callback with multiple results | `Flow<T>` | `callbackFlow { send(); awaitClose { } }` |
| No callback, need polling | `Flow<T>` | `callbackFlow { while(isActive) { send(); delay() }; awaitClose { } }` |
| Cleanup on cancellation (one-shot) | — | `continuation.invokeOnCancellation { }` |
| Cleanup on flow disposal | — | `awaitClose { unregister() }` |
| Async cleanup that must complete | — | `launch(NonCancellable) { }` inside `awaitClose` |
