# SSE Client Template Code (Subscription-Driven)

A complete subscription-driven SSE client built on Ktor 3.x. Consumers do not call `connect()` or `disconnect()` — collecting `events` opens the socket, and the last unsubscribe (after a 5s grace) closes it. Auth / network / Wi-Fi gates and `SESSION_REVOKED` teardown all flow through the same `combine` + `flatMapLatest` chain so cancellation is automatic.

> **Why no imperative API?** Earlier iterations had `suspend fun connect()` / `suspend fun disconnect()` guarded by a `Mutex` plus a `while (isActive) { try { ... } catch { backoff } }` reconnect loop. Reviews flagged it: every gate (Wi-Fi, logout, network) needed manual re-check branches, double-call races needed mutex protection, and tearing down on `SESSION_REVOKED` from inside the consumer had to imperatively call `disconnect()`. Replacing the lifecycle with `combine(...).flatMapLatest { callbackFlow {...} }.shareIn(WhileSubscribed(5_000))` eliminated all three concerns.

## Part A: HttpClient Configuration

```kotlin
// core/data/.../HttpClientFactory.kt
import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.plugins.sse.SSE

fun createHttpClient(engine: HttpClientEngine): HttpClient = HttpClient(engine) {
    install(SSE)
    // ... auth, content negotiation, etc.
}
```

`libs.versions.toml`:

```toml
[versions]
ktor = "3.0.0"

[libraries]
ktor-client-sse = { module = "io.ktor:ktor-client-sse", version.ref = "ktor" }
```

## Part B: Domain Interface — No `connect()` / `disconnect()`

```kotlin
// sync/domain/SyncRepository.kt
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/**
 * Lifecycle is subscription-driven. Subscribing to [events] opens the SSE
 * connection (gated by auth + network + Wi-Fi); the last unsubscribe closes
 * it after a brief grace period. There is no imperative connect/disconnect.
 */
interface SyncRepository {
    val events: Flow<SyncEvent>
    val status: StateFlow<SyncStatus>
    val lastEventId: Flow<String?>

    /** Resets backoff and the internal sessionRevoked flag, then re-evaluates the gate. */
    fun retry()
}
```

```kotlin
// sync/domain/SyncEvent.kt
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

## Part C: Subscription-Driven Repository

```kotlin
// sync/data/KtorSyncRepository.kt
@OptIn(ExperimentalCoroutinesApi::class)
internal class KtorSyncRepository(
    private val httpClient: HttpClient,
    private val syncPreferences: SyncPreferences,
    private val networkObserver: NetworkObserver,
    private val sessionManager: SessionManager,
    private val applicationScope: CoroutineScope,
    private val dispatchers: DispatcherProvider,
    private val logger: FoldioLogger,
) : SyncRepository {

    private val payloadJson = Json { ignoreUnknownKeys = true; isLenient = true }

    private val retryTrigger = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    private val sessionRevoked = MutableStateFlow(false)
    private var attempt: Int = 0

    private val _status = MutableStateFlow(SyncStatus.CONNECTING)
    override val status = _status.asStateFlow()

    override val lastEventId: Flow<String?> = syncPreferences.lastEventId

    private val wifiGate: Flow<Boolean> = combine(
        syncPreferences.syncWifiOnly,
        networkObserver.isOnWifi,
    ) { wifiOnly, onWifi -> !wifiOnly || onWifi }

    /**
     * Hot SharedFlow. WhileSubscribed(5_000) opens the SSE on first subscriber and
     * closes it 5 seconds after the last unsubscribe — bridging Compose recomposition
     * gaps without churning the socket.
     */
    override val events: SharedFlow<SyncEvent> = combine(
        sessionManager.isLoggedIn,
        networkObserver.isConnected,
        wifiGate,
        sessionRevoked,
        retryTrigger.onStart { emit(Unit) },
    ) { loggedIn, online, wifiOk, revoked, _ ->
        GateDecision(
            authedAndAllowed = loggedIn && !revoked,
            online = online,
            wifiOk = wifiOk,
        )
    }
        .onEach { decision -> _status.value = decision.idleStatus() }
        .flatMapLatest { decision ->
            if (!decision.shouldConnect) {
                emptyFlow()
            } else {
                openSseFlow()
                    .retryWhen { cause, _ -> shouldRetry(cause) }
                    .catch { e ->
                        if (e is CancellationException) throw e
                        logger.error(TAG, "Unhandled SSE error", e)
                        _status.value = SyncStatus.ERROR
                    }
            }
        }
        .shareIn(
            scope = applicationScope,
            started = SharingStarted.WhileSubscribed(stopTimeoutMillis = 5_000L),
            replay = 0,
        )

    override fun retry() {
        attempt = 0
        sessionRevoked.value = false
        _status.value = SyncStatus.CONNECTING
        retryTrigger.tryEmit(Unit)
    }

    private fun openSseFlow(): Flow<SyncEvent> = callbackFlow {
        _status.value = SyncStatus.CONNECTING
        val resumeFromId = syncPreferences.lastEventId.firstOrNull()

        httpClient.sse(
            urlString = constructRoute(SYNC_EVENTS_ROUTE),
            request = {
                if (resumeFromId != null) header("Last-Event-ID", resumeFromId)
            },
        ) {
            _status.value = SyncStatus.SYNCED
            attempt = 0
            consumeSession(this@callbackFlow.channel)
        }

        awaitClose { /* Ktor closes its session when the coroutine cancels. */ }
    }

    /**
     * Bridges Ktor's `incoming: Flow<ServerSentEvent>` into the producer channel and
     * applies a per-frame heartbeat watchdog. `withTimeoutOrNull` throws our sentinel
     * if the server stops sending anything (heartbeat included), and retryWhen treats
     * it as a normal reconnect cause.
     */
    private suspend fun ClientSSESession.consumeSession(
        sink: SendChannel<SyncEvent>,
    ) = coroutineScope {
        val frames = Channel<ServerSentEvent>(capacity = 0)
        val collector = launch {
            try { incoming.collect { frames.send(it) } }
            finally { frames.close() }
        }
        try {
            while (currentCoroutineContext()[Job]?.isActive == true) {
                val frame = withTimeoutOrNull(HEARTBEAT_TIMEOUT) { frames.receiveOrNull() }
                    ?: throw HeartbeatTimeoutException()

                val raw = frame.data ?: continue // comment / heartbeat
                val domainEvent = parseToDomain(raw) ?: continue

                // Persist BEFORE emit — at-least-once if the process crashes between.
                syncPreferences.setLastEventId(domainEvent.eventId)

                if (domainEvent is SyncEvent.SessionRevoked) {
                    sink.trySend(domainEvent)
                    sessionRevoked.value = true   // upstream combine cancels this flow
                    return@coroutineScope
                }
                sink.trySend(domainEvent)
            }
        } finally {
            collector.cancel()
        }
    }

    private suspend fun shouldRetry(cause: Throwable): Boolean {
        if (cause is CancellationException) return false
        attempt = (attempt + 1).coerceAtMost(MAX_BACKOFF_STEPS)
        val backoff = backoffDelay(attempt - 1)
        _status.value = if (attempt >= MAX_BACKOFF_STEPS) SyncStatus.ERROR else SyncStatus.CONNECTING
        delay(backoff)
        return true
    }

    /** 1s, 2s, 4s, 8s, 16s, 30s cap. */
    private fun backoffDelay(attempt: Int): Duration {
        val millis = (1_000L shl attempt.coerceAtMost(MAX_BACKOFF_STEPS))
            .coerceAtMost(MAX_BACKOFF_DELAY.inWholeMilliseconds)
        return millis.milliseconds
    }

    private fun parseToDomain(raw: String): SyncEvent? = try {
        payloadJson.decodeFromString(SyncEventDto.serializer(), raw).toDomain()
    } catch (e: CancellationException) { throw e }
      catch (_: SerializationException) { null } // ERR-001
      catch (_: IllegalArgumentException) { null }

    private companion object {
        const val TAG = "SyncRepo"
        const val SYNC_EVENTS_ROUTE = "/sync/events"
        val HEARTBEAT_TIMEOUT: Duration = 60.seconds   // 2× server heartbeat
        val MAX_BACKOFF_DELAY: Duration = 30.seconds
        const val MAX_BACKOFF_STEPS = 5
    }
}

private data class GateDecision(
    val authedAndAllowed: Boolean,
    val online: Boolean,
    val wifiOk: Boolean,
) {
    val shouldConnect: Boolean = authedAndAllowed && online && wifiOk
    fun idleStatus(): SyncStatus = when {
        !authedAndAllowed -> SyncStatus.PAUSED
        !online -> SyncStatus.OFFLINE
        !wifiOk -> SyncStatus.PAUSED
        else -> SyncStatus.CONNECTING
    }
}

private class HeartbeatTimeoutException : Exception("No SSE activity within heartbeat window")
```

### Key shape of the chain

```
combine(isLoggedIn, isConnected, wifiGate, sessionRevoked, retryTrigger)
  .onEach { decision -> _status.value = decision.idleStatus() }   // surface gated state
  .flatMapLatest { decision ->                                    // cancel-and-restart
      if (!decision.shouldConnect) emptyFlow()
      else openSseFlow()                                          // callbackFlow { ktor.sse(...) }
          .retryWhen { cause, _ -> shouldRetry(cause) }           // 1s→30s exponential
          .catch { /* terminal-error fallthrough */ }
  }
  .shareIn(scope, WhileSubscribed(5_000), replay = 0)             // ref-counted lifecycle
```

## Part D: Always-On Subscriber (Long-Lived Dispatcher)

`WhileSubscribed` only opens the socket while something collects. The always-on subscriber is a long-lived dispatcher constructed at Koin start — its `init {}` collector is what keeps the SSE socket open for the app's lifetime.

```kotlin
// sync/data/SyncEventDispatcher.kt
internal class SyncEventDispatcher(
    private val syncRepository: SyncRepository,
    private val syncApiService: SyncApiService,
    private val syncPreferences: SyncPreferences,
    private val fileRepository: FileRepository,
    private val sessionManager: SessionManager,
    private val applicationScope: CoroutineScope,
    private val dispatchers: DispatcherProvider,
    private val logger: FoldioLogger,
) : SyncDispatcher {

    private val _dispatcherEvents = Channel<SyncDispatcherEvent>(
        capacity = Channel.BUFFERED,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    override val dispatcherEvents: Flow<SyncDispatcherEvent> = _dispatcherEvents.receiveAsFlow()

    init {
        applicationScope.launch {
            syncRepository.events.collect { event ->
                try { handle(event) }
                catch (e: CancellationException) { throw e }
                catch (e: Exception) { logger.debug(TAG, "Handler failed for ${event::class.simpleName}", e) }
            }
        }
    }

    private suspend fun handle(event: SyncEvent) {
        when (event) {
            is SyncEvent.ItemCreated -> invalidate(event.itemId)
            is SyncEvent.ItemUpdated -> invalidate(event.itemId)
            is SyncEvent.ItemDeleted -> invalidate(event.itemId)
            is SyncEvent.FullSyncRequired -> handleFullSync()
            is SyncEvent.SessionRevoked -> handleSessionRevoked()
            is SyncEvent.Unknown -> logger.debug(TAG, "Unknown SSE event ${event.raw}")
        }
    }

    private suspend fun invalidate(itemId: String) =
        withContext(dispatchers.io) { fileRepository.invalidateItem(itemId) }

    private suspend fun handleSessionRevoked() {
        // The repository tears the SSE socket down itself — its consumer flips
        // `sessionRevoked = true`, which cancels the upstream combine. We just
        // clean up local state and emit a one-shot UI signal.
        withContext(dispatchers.io) {
            sessionManager.clearSession()
            syncPreferences.clearLastEventId()
        }
        _dispatcherEvents.trySend(SyncDispatcherEvent.SessionRevoked)
    }

    private companion object { const val TAG = "SyncDispatcher" }
}
```

## Part E: Koin Wiring

```kotlin
// sync/di/SyncModule.kt
val syncModule = module {
    singleOf(::DataStoreSyncPreferences) bind SyncPreferences::class
    singleOf(::SyncApiService)

    // Subscription-driven — `events` is a SharedFlow; nothing here imperatively connects.
    single<SyncRepository> {
        KtorSyncRepository(
            httpClient = get(),
            syncPreferences = get(),
            networkObserver = get(),
            sessionManager = get(),
            applicationScope = get(qualifier = ApplicationScopeQualifier),
            dispatchers = get(),
            logger = get(),
        )
    }

    // The always-on subscriber. createdAtStart = true so the dispatcher is built
    // (and its init {} collector started) at module-load time — replacing the
    // previous "explicit start() from initKoin" without an imperative call.
    single<SyncEventDispatcher>(createdAtStart = true) {
        SyncEventDispatcher(
            syncRepository = get(),
            syncApiService = get(),
            syncPreferences = get(),
            fileRepository = get(),
            sessionManager = get(),
            applicationScope = get(qualifier = ApplicationScopeQualifier),
            dispatchers = get(),
            logger = get(),
        )
    } bind SyncDispatcher::class
}
```

## Part F: Presentation

ViewModels just collect what they need. Subscribing pulls the ref-count of `events` up; unsubscribing drops it. Combined with the always-on dispatcher, the socket stays open as long as the app is logged in and online.

```kotlin
class SyncStatusViewModel(repo: SyncRepository) : ViewModel() {
    val status: StateFlow<SyncStatus> = repo.status

    fun onRetryClicked() = repo.retry()
}
```

```kotlin
@Composable
fun SyncStatusBadge(viewModel: SyncStatusViewModel) {
    val status by viewModel.status.collectAsStateWithLifecycle()
    when (status) {
        SyncStatus.CONNECTING -> ConnectingPill()
        SyncStatus.SYNCED -> SyncedPill()
        SyncStatus.PAUSED -> PausedPill()
        SyncStatus.OFFLINE -> OfflinePill()
        SyncStatus.ERROR -> ErrorPill(onRetry = viewModel::onRetryClicked)
    }
}
```

## Recap: What changed vs. an imperative SSE client

| Concern | Old (imperative) | New (subscription-driven) |
|---|---|---|
| Lifecycle | `suspend fun connect()` / `disconnect()` + `lifecycleMutex` + `collectionJob: Job?` | `shareIn(WhileSubscribed(5_000))` — first subscriber opens, last closes |
| Reconnect | `while (isActive) { try { ... } catch { backoff } }` | `retryWhen { cause, _ -> shouldRetry(cause) }` |
| Wi-Fi gate flip mid-connection | Manual snapshot on each loop iteration | `combine(wifiGate, ...)` re-emits, `flatMapLatest` cancels-and-restarts |
| Logout teardown | `disconnect()` from auth observer | `sessionManager.isLoggedIn` is part of `combine` — flipping it cancels the chain |
| `SESSION_REVOKED` teardown | Imperative `disconnect()` from inside the SSE consumer | `sessionRevoked.value = true` flips the gate; `flatMapLatest` cancels the `callbackFlow`; `awaitClose` fires |
| User retry | `disconnect()`; `connect()` | `retryTrigger.tryEmit(Unit)` resets attempt + flips a state |
| Compose recomposition gaps | Custom debounce | `WhileSubscribed(stopTimeoutMillis = 5_000)` |
