---
name: kmp-sse-client
description: Connect to Server-Sent Events (SSE) endpoints with automatic reconnection. Use when implementing real-time streaming, SSE clients, or live event feeds in Android or KMP.
---

# KMP Server-Sent Events (SSE) Client

Patterns for building SSE clients in Kotlin Multiplatform for server-initiated push notifications and real-time data synchronization using Ktor's built-in SSE plugin.

The repository's connection lifecycle is **subscription-driven**: there is no imperative `connect()` / `disconnect()` API. The SSE socket opens automatically when the first subscriber appears on the `events` flow and tears down when the last subscriber leaves (after a short grace period). Auth, network, and Wi-Fi gates are part of the same upstream flow chain so the connection pauses and resumes without consumers calling anything.

## SSE vs WebSocket

| Aspect | SSE | WebSocket |
|--------|-----|-----------|
| **Direction** | Server → Client only | Bidirectional |
| **Reconnection** | Native HTTP fallback | Manual implementation |
| **Protocol** | HTTP/1.1 long-polling | RFC 6455 upgrade |
| **Overhead** | Lower (plain text) | Higher (frame headers) |
| **Use case** | Notifications, sync | Real-time messaging |

**Choose SSE when:** Server pushes notifications/updates, client sends data via separate API calls.

## Quick Start

Ktor 3.0+ provides a built-in SSE plugin that handles event parsing, reconnection with `Last-Event-ID` headers, and keepalive. Install it on the shared `HttpClient`:

```kotlin
install(SSE)
```

Then expose a hot `SharedFlow<Event>` from the repository so subscribing opens the connection:

```kotlin
override val events: SharedFlow<SyncEvent> = combine(
    sessionManager.isLoggedIn,
    networkObserver.isConnected,
    wifiGate,
    sessionRevoked,
    retryTrigger.onStart { emit(Unit) },
) { loggedIn, online, wifiOk, revoked, _ ->
    GateDecision(authedAndAllowed = loggedIn && !revoked, online = online, wifiOk = wifiOk)
}
    .onEach { decision -> _status.value = decision.idleStatus() }
    .flatMapLatest { decision ->
        if (!decision.shouldConnect) emptyFlow()
        else openSseFlow()
            .retryWhen { cause, _ -> shouldRetry(cause) }
            .catch { e -> if (e is CancellationException) throw e else _status.value = SyncStatus.ERROR }
    }
    .shareIn(applicationScope, SharingStarted.WhileSubscribed(stopTimeoutMillis = 5_000L), replay = 0)
```

## Architecture: Subscription-Driven Lifecycle

The lifecycle is composed entirely from flow operators — no `Mutex`, no `Job` field, no `runLoop()`:

| Concern | Flow operator |
|---|---|
| **Lifecycle (open/close)** | `shareIn(scope, WhileSubscribed(5_000))` — first subscriber opens, last unsubscribe (after 5s grace) closes |
| **Multi-input gate** | `combine(isLoggedIn, isConnected, wifiGate, sessionRevoked, retryTrigger)` — any input flip re-evaluates |
| **Cancel on gate flip** | `flatMapLatest { decision -> if (!shouldConnect) emptyFlow() else openSseFlow() }` — switches cancel the in-flight `callbackFlow` |
| **Backoff / retry** | `retryWhen { cause, _ -> attempt++; delay(backoff); true }` — 1s → 2s → 4s → 8s → 16s → 30s cap |
| **Connection itself** | `callbackFlow { httpClient.sse(...) { ... }; awaitClose { } }` — Ktor closes the session when the coroutine cancels |
| **User retry** | `retryTrigger.tryEmit(Unit)` resets attempt counter + flips a `MutableStateFlow` so `combine` re-emits |
| **Server-initiated teardown** | Setting an internal `sessionRevoked = true` makes `combine` emit a non-allowed decision; `flatMapLatest` cancels the SSE flow naturally |

### Why this beats imperative `connect()` / `disconnect()`

- **No leaked jobs.** When the last consumer unsubscribes, the entire chain is cancelled by `WhileSubscribed`. No `lifecycleMutex`, no `collectionJob: Job?`, no double-call races.
- **No double-call races.** Subscribing and unsubscribing on a `SharedFlow` is reference-counted; concurrent subscribes don't open two sockets.
- **No "re-evaluate after preference change" branch.** Wi-Fi-only flips? `wifiGate` re-emits, `combine` re-evaluates, `flatMapLatest` cancels-and-restarts. No code path to forget.
- **`SESSION_REVOKED` cleans itself up.** Setting `sessionRevoked.value = true` from inside the SSE consumer flips the gate, which cancels the in-flight `callbackFlow`, which fires `awaitClose`. No `disconnect()` from a worker.
- **Compose-friendly.** `WhileSubscribed(5_000)` bridges recomposition gaps without churning the socket.

### What stays imperative

Only one user-driven action remains: `retry()` on the repository interface. It does three things and returns:

```kotlin
override fun retry() {
    attempt = 0
    sessionRevoked.value = false       // re-allow the gate
    _status.value = SyncStatus.CONNECTING
    retryTrigger.tryEmit(Unit)         // pump combine so it re-evaluates immediately
}
```

It does **not** open or close the connection — `combine` and `flatMapLatest` do that when the trigger fires.

## Key Design Rules

- ✓ Expose `events: SharedFlow<Event>`, `status: StateFlow<Status>`, `lastEventId: Flow<String?>`. No `connect()` / `disconnect()` on the interface.
- ✓ Drive lifecycle from `shareIn(WhileSubscribed)` + a `combine` of every gate (auth, network, Wi-Fi, revoke flag, retry trigger).
- ✓ Use `flatMapLatest` so a gate flip cancels the in-flight `callbackFlow`.
- ✓ Use `retryWhen` for exponential backoff (1s → 30s cap). Reset the counter on a successful open.
- ✓ Persist `Last-Event-ID` **before** emitting downstream (at-least-once on crash between persist and emit).
- ✓ Wrap each frame's wait in `withTimeoutOrNull(heartbeatTimeout)` and throw a sentinel exception so `retryWhen` reconnects.
- ✓ Always rethrow `CancellationException` from `catch` blocks.
- ✓ Bind a long-lived dispatcher with `createdAtStart = true` so it's the always-on subscriber that keeps the socket open.
- ✗ Do not add a `Mutex` around `connect()` / `disconnect()` — there is no `connect()` / `disconnect()`.
- ✗ Do not block the event collection flow on slow database writes — hop to `dispatchers.io` in the dispatcher's `handle`.
- ✗ Never ignore `Last-Event-ID` on reconnect (skip the header only on first-ever launch).

## Event Types

```kotlin
sealed interface SyncEvent {
    val eventId: String
    data class ItemCreated(override val eventId: String, val itemId: String) : SyncEvent
    data class ItemUpdated(override val eventId: String, val itemId: String) : SyncEvent
    data class ItemDeleted(override val eventId: String, val itemId: String) : SyncEvent
    data class FullSyncRequired(override val eventId: String) : SyncEvent
    data class SessionRevoked(override val eventId: String) : SyncEvent
    data class Unknown(override val eventId: String, val raw: String) : SyncEvent
}

enum class SyncStatus { CONNECTING, SYNCED, PAUSED, ERROR, OFFLINE }
```

## Directory Structure

```
sync/                           # Feature module
  domain/
    SyncRepository.kt           # interface — exposes events/status/retry; NO connect/disconnect
    SyncEvent.kt
    SyncStatus.kt
    SyncDispatcher.kt           # interface for the long-lived consumer
  data/
    KtorSyncRepository.kt       # combine + flatMapLatest + shareIn(WhileSubscribed)
    SyncEventDispatcher.kt      # always-on subscriber, launched in init {} on app scope
    SyncEventDto.kt / Mapper.kt
    SyncApiService.kt           # GET /sync/status for FULL_SYNC_REQUIRED
  di/SyncModule.kt              # createdAtStart = true on the dispatcher
```

## Always-On Subscriber Pattern

`WhileSubscribed` only opens the socket while someone collects. To keep the connection alive across the app's lifetime, bind a long-lived dispatcher with `createdAtStart = true`:

```kotlin
single<SyncEventDispatcher>(createdAtStart = true) { SyncEventDispatcher(...) } bind SyncDispatcher::class
```

Inside the dispatcher, launch the collector in `init {}` on the application scope:

```kotlin
init {
    applicationScope.launch {
        syncRepository.events.collect { event -> handle(event) }
    }
}
```

That subscription is what keeps the SSE socket open — there is no other call site that "starts" sync.

## Common Use Case: Upload Progress

SSE is commonly used to report server-side processing progress after a file upload. The client uploads a file via chunked upload (`kmp-chunked-upload`), then any consumer that wants to observe progress simply collects `events` (filtered for `UploadProgress`). See `kmp-background-task/examples/sse-progress-observation.md` for the integration pattern.

## Related Skills

- **kmp-api-service** — HTTP client setup, Ktor configuration
- **kmp-error-handling** — DataError types, Result pattern for network operations
- **kmp-room-database** — Atomic writes, transaction patterns for event persistence
- **kmp-background-task** — Schedule uploads/sync that report progress via SSE
- **kmp-chunked-upload** — Upload files whose server-side processing status is reported via SSE
- **kmp-coroutines** — `flatMapLatest`, `shareIn`, `WhileSubscribed`, `retryWhen` semantics

## See Also

- **examples/sse-template.md** — Complete subscription-driven implementation
- Ktor SSE client docs: https://ktor.io/docs/client-sse.html
- SSE spec: https://html.spec.whatwg.org/multipage/server-sent-events.html
