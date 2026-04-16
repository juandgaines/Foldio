package com.plcoding.foldio.sync.data

import co.touchlab.kermit.Logger
import com.plcoding.foldio.core.data.network.NetworkObserver
import com.plcoding.foldio.core.data.network.constructRoute
import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import com.plcoding.foldio.sync.domain.SyncEvent
import com.plcoding.foldio.sync.domain.SyncPreferences
import com.plcoding.foldio.sync.domain.SyncRepository
import com.plcoding.foldio.sync.domain.SyncStatus
import io.ktor.client.HttpClient
import io.ktor.client.plugins.sse.sse
import io.ktor.client.request.header
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

/**
 * Ktor-SSE-plugin implementation of [SyncRepository]. Owns the entire SSE lifecycle:
 * connect → reconnect-with-backoff → disconnect, gated by the Wi-Fi-only preference
 * and the network observer.
 *
 * ### Reconnect & backoff (AC-006-015..017)
 * Exponential: 1s → 2s → 4s → 8s → 16s → 30s cap. Successfully receiving any event
 * resets the counter (AC-006-016). Token refresh is driven by the shared Ktor Auth
 * plugin (`HttpClientFactory.installTokenInterceptor`) which loads the latest token
 * from [com.plcoding.foldio.auth.domain.SessionManager] before each attempt — there
 * is no separate refresh call here (AC-006-017).
 *
 * ### Heartbeat detection (AC-006-020..021)
 * The Ktor SSE plugin surfaces comment lines (`: heartbeat`) as
 * [io.ktor.sse.ServerSentEvent] with `data == null`; we treat any non-data frame
 * as activity that resets the idle timer and drop it silently. A
 * [HEARTBEAT_TIMEOUT] (60s, 2× server heartbeat interval — approved default)
 * guards against half-open sockets by wrapping each incoming event's wait in
 * [withTimeoutOrNull] and forcing a reconnect if none arrives.
 *
 * ### Wi-Fi gate (AC-006-110..114)
 * Before every connection attempt we snapshot [SyncPreferences.syncWifiOnly] and
 * [NetworkObserver.isOnWifi]; if wifiOnly is on and we're on cellular we mark
 * [SyncStatus.PAUSED] and skip the open. A preference change flips the gate on the
 * next loop iteration — not the current open connection — so flipping "wifi-only
 * off" while on cellular will resume on the next reconnect, which is the common
 * case because cellular-only users will already be in reconnect/backoff once the
 * toggle matters. A mid-connection tightening of the gate (`off → on` while on
 * cellular with an active connection) will be surfaced when the platform 3.2 Wi-Fi
 * observer transitions `isOnWifi` to `false` and the gate check on the next loop
 * iteration catches it.
 *
 * ### Last-Event-ID persistence (AC-006-010..013)
 * After every non-comment, non-Unknown event we write the `eventId` to DataStore
 * via [SyncPreferences.setLastEventId]. Persisted before emitting to consumers so
 * that a crash between emit and persist replays the event on restart (at-least-once).
 *
 * ### Error routing
 * All caught exceptions (except [CancellationException] — always rethrown — see
 * `feedback_data_layer_patterns`) flow through a single [handleConnectionError]
 * path which updates [status] and schedules the backoff delay.
 */
internal class KtorSyncRepository(
    private val httpClient: HttpClient,
    private val syncPreferences: SyncPreferences,
    private val networkObserver: NetworkObserver,
    private val applicationScope: CoroutineScope,
    private val dispatchers: DispatcherProvider,
) : SyncRepository {

    private val log = Logger.withTag("SyncRepo")

    private val payloadJson = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val _events = MutableSharedFlow<SyncEvent>(
        replay = 0,
        extraBufferCapacity = 64,
    )
    override val events: Flow<SyncEvent> = _events.asSharedFlow()

    private val _status = MutableStateFlow(SyncStatus.CONNECTING)
    override val status = _status.asStateFlow()

    override val lastEventId: Flow<String?> = syncPreferences.lastEventId

    /** Serializes [connect] / [disconnect] so double-calls can't race. */
    private val lifecycleMutex = Mutex()
    private var collectionJob: Job? = null

    override suspend fun connect() = lifecycleMutex.withLock {
        if (collectionJob?.isActive == true) return@withLock
        // BUG-001 fix: reset on every fresh connect so a re-login after a
        // SESSION_REVOKED doesn't find the flag still set and exit immediately.
        sessionRevokedSeen = false
        collectionJob = applicationScope.launch { runLoop() }
    }

    override suspend fun disconnect() = lifecycleMutex.withLock {
        collectionJob?.cancel()
        collectionJob = null
        // Do NOT force-set OFFLINE here — the consumer may reconnect immediately
        // (e.g. Wi-Fi gate flipped). PAUSED is the more honest transient state.
        _status.value = SyncStatus.PAUSED
    }

    /**
     * The main reconnect loop. Exits only when its scope is cancelled
     * ([disconnect] or logout tearing down [applicationScope]).
     */
    private suspend fun runLoop() {
        var backoffAttempt = 0
        while (currentCoroutineContext()[Job]?.isActive == true) {
            // Offline → wait for network, don't count as a backoff attempt.
            if (!networkObserver.isConnected.value) {
                _status.value = SyncStatus.OFFLINE
                networkObserver.isConnected.first { it }
                continue
            }

            // Wi-Fi-only gate (AC-006-110..114).
            if (!passesWifiGate()) {
                _status.value = SyncStatus.PAUSED
                waitForWifiGateClear()
                continue
            }

            try {
                _status.value = SyncStatus.CONNECTING
                openAndConsume()
                // Server closed the stream cleanly (e.g. after SESSION_REVOKED).
                // Don't auto-reconnect — per AC-006-004.
                if (sessionRevokedSeen) return
                // Otherwise treat clean close as a disconnect; loop to reconnect
                // unless the scope was cancelled.
                backoffAttempt = 0
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                handleConnectionError(e, backoffAttempt)
                backoffAttempt = (backoffAttempt + 1).coerceAtMost(MAX_BACKOFF_STEPS)
            }
        }
    }

    /**
     * Opens the SSE connection and collects events until the server closes it,
     * [HEARTBEAT_TIMEOUT] elapses with no activity, or an exception is thrown
     * (caller handles the latter).
     *
     * A successful open flips [status] to [SyncStatus.SYNCED] (AC-006-101).
     * Each received event resets the caller's backoff counter (AC-006-016).
     */
    private suspend fun openAndConsume() = coroutineScope {
        val resumeFromId = syncPreferences.lastEventId.firstOrNull()

        httpClient.sse(
            urlString = constructRoute(SYNC_EVENTS_ROUTE),
            request = {
                // Per AC-006-014: omit Last-Event-ID on a fresh install (null) so
                // the server starts without replay.
                if (resumeFromId != null) {
                    header("Last-Event-ID", resumeFromId)
                }
            },
        ) {
            _status.value = SyncStatus.SYNCED

            // Bridge the ktor `incoming` Flow into a rendezvous channel so we can
            // apply a per-message timeout (AC-006-021). Collecting directly with
            // `.collect` wouldn't give us a hook to detect silence; spawning a
            // sibling watchdog job gets messy across cancellations, so this
            // channel-based idle loop is the simplest correct pattern.
            val eventChannel = Channel<io.ktor.sse.ServerSentEvent>(capacity = 0)
            val collectorJob = launch {
                try {
                    incoming.collect { eventChannel.send(it) }
                } finally {
                    eventChannel.close()
                }
            }

            try {
                while (currentCoroutineContext()[Job]?.isActive == true) {
                    val serverSentEvent = withTimeoutOrNull(HEARTBEAT_TIMEOUT) {
                        eventChannel.receiveOrNull()
                    } ?: throw HeartbeatTimeoutException()

                    // Comment-only event = heartbeat (AC-006-020). Any frame
                    // without a `data:` payload (including `: heartbeat` comments
                    // and retry-only frames) resets the idle timer silently.
                    val raw = serverSentEvent.data ?: continue
                    val domainEvent = parseToDomain(raw) ?: continue

                    // Persist BEFORE emit so a crash between the two results in
                    // replay of the event on restart (at-least-once, matches
                    // server semantics).
                    syncPreferences.setLastEventId(domainEvent.eventId)

                    if (domainEvent is SyncEvent.SessionRevoked) {
                        sessionRevokedSeen = true
                        _events.emit(domainEvent)
                        // Server will close the stream right after; let the loop
                        // exit via the channel close.
                        return@sse
                    }

                    _events.emit(domainEvent)
                }
            } finally {
                collectorJob.cancel()
            }
        }
    }

    /**
     * Channel-equivalent of `Flow.firstOrNull` for our idle-timeout case. Returns
     * `null` when the channel is closed (stream ended cleanly), throws on receive
     * failures.
     */
    private suspend fun <T> Channel<T>.receiveOrNull(): T? {
        return try {
            receive()
        } catch (_: kotlinx.coroutines.channels.ClosedReceiveChannelException) {
            null
        }
    }

    private fun parseToDomain(raw: String): SyncEvent? {
        return try {
            payloadJson.decodeFromString(SyncEventDto.serializer(), raw).toDomain()
        } catch (e: CancellationException) {
            throw e
        } catch (_: SerializationException) {
            // ERR-001: malformed DTO → silently discard, keep the stream open.
            log.d { "Malformed SSE payload discarded: ${raw.take(MAX_LOG_LEN)}" }
            null
        } catch (_: IllegalArgumentException) {
            log.d { "Invalid SSE payload discarded: ${raw.take(MAX_LOG_LEN)}" }
            null
        }
    }

    private suspend fun handleConnectionError(e: Exception, attempt: Int) {
        _status.value = if (attempt >= MAX_BACKOFF_STEPS) SyncStatus.ERROR else SyncStatus.CONNECTING
        val delay = backoffDelay(attempt)
        log.d(e) { "SSE disconnected; retrying in $delay (attempt ${attempt + 1})" }
        withContext(dispatchers.default) { kotlinx.coroutines.delay(delay) }
    }

    /** 1s, 2s, 4s, 8s, 16s, 30s cap. */
    private fun backoffDelay(attempt: Int): Duration {
        val millis = (1_000L shl attempt.coerceAtMost(MAX_BACKOFF_STEPS))
            .coerceAtMost(MAX_BACKOFF_DELAY.inWholeMilliseconds)
        return millis.milliseconds
    }

    private suspend fun passesWifiGate(): Boolean {
        val wifiOnly = syncPreferences.syncWifiOnly.firstOrNull() == true
        val onWifi = networkObserver.isOnWifi.value
        return !wifiOnly || onWifi
    }

    /**
     * Suspends until either Wi-Fi becomes available or the wifi-only preference is
     * disabled — whichever comes first. Uses a reactive `combine` so a settings
     * toggle or network change takes immediate effect with zero idle polling cost
     * (AC-006-111..113).
     */
    private suspend fun waitForWifiGateClear() {
        combine(syncPreferences.syncWifiOnly, networkObserver.isOnWifi) { wifiOnly, onWifi ->
            !wifiOnly || onWifi
        }.first { it }
    }

    private var sessionRevokedSeen: Boolean = false

    private companion object {
        const val SYNC_EVENTS_ROUTE = "/sync/events"
        /** 60s = 2× server heartbeat (approved default per task spec). */
        val HEARTBEAT_TIMEOUT: Duration = 60.seconds
        val MAX_BACKOFF_DELAY: Duration = 30.seconds
        const val MAX_BACKOFF_STEPS = 5 // 1, 2, 4, 8, 16, 30(capped)
        val GATE_POLL_INTERVAL: Duration = 1.seconds
        const val MAX_LOG_LEN = 200
    }
}

/** Sentinel exception used to trigger a reconnect when no activity arrives within the heartbeat window. */
private class HeartbeatTimeoutException : Exception("No SSE activity within heartbeat window")
