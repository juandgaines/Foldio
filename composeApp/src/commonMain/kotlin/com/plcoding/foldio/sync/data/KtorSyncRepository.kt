package com.plcoding.foldio.sync.data

import com.plcoding.foldio.auth.domain.SessionManager
import com.plcoding.foldio.core.data.network.NetworkObserver
import com.plcoding.foldio.core.data.network.constructRoute
import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import com.plcoding.foldio.core.logging.FoldioLogger
import com.plcoding.foldio.sync.domain.SyncEvent
import com.plcoding.foldio.sync.domain.SyncPreferences
import com.plcoding.foldio.sync.domain.SyncRepository
import com.plcoding.foldio.sync.domain.SyncStatus
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeoutConfig
import io.ktor.client.plugins.sse.sse
import io.ktor.client.plugins.timeout
import io.ktor.client.request.header
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/**
 * Subscription-driven Ktor-SSE implementation of [SyncRepository].
 *
 * ### Lifecycle
 * The connection lifecycle is purely a function of [events]'s subscriber count and the
 * upstream gate state. No imperative `connect()` / `disconnect()` calls — the SSE
 * coroutine starts when the first subscriber appears and is cancelled when the gate
 * blocks (logout, offline, Wi-Fi gate) or the last subscriber leaves. The
 * `WhileSubscribed(stopTimeoutMillis = 5_000)` policy bridges brief subscriber gaps
 * (e.g. Compose recomposition) without churning the socket.
 *
 * ### Gate (`combine`)
 * The connection is allowed to open when **all** of these hold:
 *   - `SessionManager.isLoggedIn == true`
 *   - The internal `sessionRevoked` flag is `false` (cleared by [retry] or fresh login).
 *   - `NetworkObserver.isConnected == true`
 *   - Wi-Fi gate passes (`!syncWifiOnly || isOnWifi`).
 * The `retryTrigger` flow is included so [retry] can force-evaluate the gate even
 * when none of the inputs change.
 *
 * ### Reconnect & backoff (AC-006-015..017)
 * Exponential: 1s → 2s → 4s → 8s → 16s → 30s cap, implemented inside `retryWhen`.
 * Successfully receiving any event resets the counter. Token refresh is driven by the
 * shared Ktor Auth plugin (`HttpClientFactory.installTokenInterceptor`) which loads
 * the latest token before each attempt — no separate refresh call here (AC-006-017).
 *
 * ### Heartbeat detection (AC-006-020..021)
 * Each incoming frame's wait is wrapped in [withTimeoutOrNull]. A timeout throws
 * [HeartbeatTimeoutException], which `retryWhen` treats as a normal reconnect cause.
 *
 * ### Last-Event-ID persistence (AC-006-010..014)
 * After every non-comment, non-Unknown event we persist the `eventId` to DataStore
 * via [SyncPreferences.setLastEventId] **before** emitting downstream so a crash
 * between persist and emit replays the event on restart (at-least-once). On a fresh
 * install the cursor is null and the request omits `Last-Event-ID` (AC-006-014).
 *
 * ### `SESSION_REVOKED`
 * Setting `sessionRevoked = true` makes the upstream `combine` emit a non-allowed
 * decision; `flatMapLatest` cancels the in-flight `callbackFlow`, which closes the
 * SSE through `awaitClose`. A fresh login (or [retry]) resets the flag.
 */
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

    private val payloadJson = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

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
                if (resumeFromId != null) {
                    header("Last-Event-ID", resumeFromId)
                }
                // SSE is a long-lived stream: idle detection is owned by the app-level
                // [HEARTBEAT_TIMEOUT] watchdog in [consumeSession], not by the socket.
                // Override the client-wide HttpTimeout defaults (30s) so OkHttp/Darwin
                // don't close the socket between the backend's 30s heartbeats.
                timeout {
                    socketTimeoutMillis = HttpTimeoutConfig.INFINITE_TIMEOUT_MS
                    requestTimeoutMillis = HttpTimeoutConfig.INFINITE_TIMEOUT_MS
                }
            },
        ) {
            _status.value = SyncStatus.SYNCED
            attempt = 0
            consumeSession(this@callbackFlow.channel)
        }

        awaitClose { /* Ktor closes its session when the coroutine cancels. */ }
    }

    /**
     * Bridges the Ktor `incoming: Flow<ServerSentEvent>` into the producer channel,
     * applying a per-message heartbeat watchdog. Pulled out of [openSseFlow] so the
     * `incoming.collect` runs in a child coroutine we can cancel cleanly when the
     * outer producer is closed.
     */
    private suspend fun io.ktor.client.plugins.sse.ClientSSESession.consumeSession(
        sink: kotlinx.coroutines.channels.SendChannel<SyncEvent>,
    ) = coroutineScope {
        val frames = Channel<io.ktor.sse.ServerSentEvent>(capacity = 0)
        val collectorJob: Job = launch {
            try {
                incoming.collect { frames.send(it) }
            } finally {
                frames.close()
            }
        }
        try {
            while (currentCoroutineContext()[Job]?.isActive == true) {
                // Two outcomes from this receive:
                //   1. `withTimeoutOrNull` returns `null` ⇒ no frame within HEARTBEAT_TIMEOUT
                //      ⇒ throw HeartbeatTimeoutException so retryWhen reconnects.
                //   2. The wrapped `receiveCatching` returns a closed result ⇒ upstream Ktor
                //      flow ended (server hung up or socket dropped). Throw the upstream
                //      cause if present, or a sentinel SseStreamClosedException so retryWhen
                //      can still reconnect — but NEVER mislabel a stream-close as a
                //      heartbeat timeout (that hid a Ktor `LogLevel.BODY` regression for days).
                val result = withTimeoutOrNull(HEARTBEAT_TIMEOUT) {
                    frames.receiveCatching()
                } ?: throw HeartbeatTimeoutException()

                if (result.isClosed) {
                    val cause = result.exceptionOrNull()
                    throw cause ?: SseStreamClosedException()
                }

                val frame = result.getOrThrow()
                val raw = frame.data ?: continue // comment/heartbeat
                val domainEvent = parseToDomain(raw) ?: continue

                // Persist BEFORE emit so a crash between the two replays the event on
                // restart (at-least-once, matches server semantics).
                syncPreferences.setLastEventId(domainEvent.eventId)

                if (domainEvent is SyncEvent.SessionRevoked) {
                    sink.trySend(domainEvent)
                    sessionRevoked.value = true // upstream combine cancels this flow
                    return@coroutineScope
                }

                sink.trySend(domainEvent)
            }
        } finally {
            collectorJob.cancel()
        }
    }

    private suspend fun shouldRetry(cause: Throwable): Boolean {
        if (cause is CancellationException) return false
        attempt = (attempt + 1).coerceAtMost(MAX_BACKOFF_STEPS)
        val backoff = backoffDelay(attempt - 1)
        logger.warn(
            TAG,
            "SSE failure (attempt=$attempt, retry in $backoff)",
            cause,
        )
        _status.value = if (attempt >= MAX_BACKOFF_STEPS) SyncStatus.ERROR else SyncStatus.CONNECTING
        delay(backoff)
        return true
    }

    private fun parseToDomain(raw: String): SyncEvent? {
        return try {
            payloadJson.decodeFromString(SyncEventDto.serializer(), raw).toDomain()
        } catch (e: CancellationException) {
            throw e
        } catch (_: SerializationException) {
            // ERR-001: malformed DTO → silently discard, keep the stream open.
            logger.debug(TAG, "Malformed SSE payload discarded: ${raw.take(MAX_LOG_LEN)}")
            null
        } catch (_: IllegalArgumentException) {
            logger.debug(TAG, "Invalid SSE payload discarded: ${raw.take(MAX_LOG_LEN)}")
            null
        }
    }

    /** 1s, 2s, 4s, 8s, 16s, 30s cap. */
    private fun backoffDelay(attempt: Int): Duration {
        val millis = (1_000L shl attempt.coerceAtMost(MAX_BACKOFF_STEPS))
            .coerceAtMost(MAX_BACKOFF_DELAY.inWholeMilliseconds)
        return millis.milliseconds
    }

    private companion object {
        const val TAG = "SyncRepo"
        const val SYNC_EVENTS_ROUTE = "/sync/events"
        /** 60s = 2× server heartbeat (approved default per task spec). */
        val HEARTBEAT_TIMEOUT: Duration = 60.seconds
        val MAX_BACKOFF_DELAY: Duration = 30.seconds
        const val MAX_BACKOFF_STEPS = 5 // 1, 2, 4, 8, 16, 30(capped)
        const val MAX_LOG_LEN = 200
    }
}

private data class GateDecision(
    val authedAndAllowed: Boolean,
    val online: Boolean,
    val wifiOk: Boolean,
) {
    val shouldConnect: Boolean = authedAndAllowed && online && wifiOk

    /** Status to surface while the gate blocks (i.e. before we open). */
    fun idleStatus(): SyncStatus = when {
        !authedAndAllowed -> SyncStatus.PAUSED
        !online -> SyncStatus.OFFLINE
        !wifiOk -> SyncStatus.PAUSED
        else -> SyncStatus.CONNECTING
    }
}

/** Sentinel exception used to trigger a reconnect when no activity arrives within the heartbeat window. */
private class HeartbeatTimeoutException : Exception("No SSE activity within heartbeat window")

/** Sentinel exception used when the upstream Ktor SSE flow ends without an upstream cause. */
private class SseStreamClosedException : Exception("SSE stream closed by upstream")
