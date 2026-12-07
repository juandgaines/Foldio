package com.plcoding.foldio.sync.data

import com.plcoding.foldio.auth.data.token.ForcedSessionTeardown
import com.plcoding.foldio.auth.data.token.TokenRefresher
import com.plcoding.foldio.auth.data.token.invalidateBearerCache
import com.plcoding.foldio.auth.domain.SessionEvent
import com.plcoding.foldio.auth.domain.SessionEventBus
import com.plcoding.foldio.auth.domain.SessionManager
import com.plcoding.foldio.core.data.lifecycle.AppLifecycleObserver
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
import io.ktor.client.plugins.sse.SSEClientException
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
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.retryWhen
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.stateIn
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
 *   - `AppLifecycleObserver.isInForeground == true` — backgrounding proactively closes the
 *     socket; foregrounding re-opens it, resuming from `Last-Event-ID` (issue #193).
 * The `retryTrigger` flow is included so [retry] can force-evaluate the gate even
 * when none of the inputs change.
 *
 * ### Reconnect & backoff (AC-006-015..017)
 * Exponential: 1s → 2s → 4s → 8s → 16s → 30s cap, implemented inside `retryWhen`.
 * Successfully receiving any event resets the counter. Token refresh on SSE 401/403 is
 * delegated to [TokenRefresher.tryRefresh] from inside [shouldRetry] — Ktor's Bearer
 * Auth plugin does NOT intercept SSE responses (the plugin only triggers `refreshTokens`
 * on REST 401s), so we explicitly route auth failures through the shared refresh
 * pipeline. A second 401/403 after a successful refresh is treated as terminal (BUG-002,
 * AC-006-017).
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
    private val payloadJson: Json,
    private val syncPreferences: SyncPreferences,
    private val networkObserver: NetworkObserver,
    private val appLifecycleObserver: AppLifecycleObserver,
    private val sessionManager: SessionManager,
    private val sessionEventBus: SessionEventBus,
    private val tokenRefresher: TokenRefresher,
    private val forcedSessionTeardown: ForcedSessionTeardown,
    private val applicationScope: CoroutineScope,
    private val dispatchers: DispatcherProvider,
    private val logger: FoldioLogger,
) : SyncRepository {

    private val retryTrigger = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    private val sessionRevoked = MutableStateFlow(false)
    private var attempt: Int = 0

    /**
     * Set in [shouldRetry] when an SSE 401/403 successfully drives a token
     * refresh; cleared in [consumeSession] once the next reconnect produces a
     * frame (proving the new token works) and in [retry]. If a second SSE
     * 401/403 hits while this is still `true`, the failure is treated as
     * terminal — it isn't a stale-token problem, it's a permission / revoked-
     * session problem, and retrying would just loop forever.
     */
    private var justRefreshed: Boolean = false

    private val _status = MutableStateFlow(SyncStatus.CONNECTING)
    override val status = _status.asStateFlow()

    override val lastEventId: Flow<String?> = syncPreferences.lastEventId

    private val wifiGate: Flow<Boolean> = combine(
        syncPreferences.syncWifiOnly,
        networkObserver.isOnWifi,
    ) { wifiOnly, onWifi -> !wifiOnly || onWifi }

    /** Authed AND not revoked — pre-combined to keep the main gate within combine's 5-arg arity. */
    private val authGate: Flow<Boolean> = combine(
        sessionManager.isLoggedIn,
        sessionRevoked,
    ) { loggedIn, revoked -> loggedIn && !revoked }

    /**
     * App foreground signal, shared as a [StateFlow] so the cold platform observer
     * (ProcessLifecycleOwner / UIApplication notifications) is registered ONCE for the process
     * rather than re-registered per gate collector. Eagerly so it tracks from construction.
     *
     * Seeds `true`: the common case is a foreground launch, where seeding `true` avoids a
     * one-frame PAUSED flash before the platform observer fires. The rare opposite — the graph
     * being eagerly built in an already-backgrounded process — produces at most a brief
     * CONNECTING→PAUSED pulse (the observer pushes the real `false` within a frame and the socket
     * never actually opens, since `flatMapLatest` sees `shouldConnect=false` first).
     */
    private val inForeground: StateFlow<Boolean> = appLifecycleObserver.isInForeground
        .stateIn(applicationScope, SharingStarted.Eagerly, true)

    /**
     * Shared connectivity / auth / lifecycle gate. Collected by BOTH the always-on status
     * driver ([init]) and the [events] SSE flow.
     *
     * CRITICAL: dedup identical gate decisions. Without this, every emission
     * from any combine input (e.g. `networkObserver.isConnected` re-emitting
     * `true` on Android's periodic ConnectivityManager callbacks) re-fires
     * combine, and the [flatMapLatest] in [events] cancels the active SSE
     * stream + opens a new one even though the gate state didn't change —
     * killing every socket ~3s after open and losing ~70% of broadcast events
     * (issue #111 root cause).
     *
     * `inForeground` gates the socket on app lifecycle: backgrounding closes the SSE stream
     * (proactively — the always-on [SyncEventDispatcher] subscriber would otherwise hold it open
     * forever), and foregrounding re-opens it, resuming from `Last-Event-ID` (issue #193 upgrade).
     */
    private val gate: Flow<GateDecision> = combine(
        authGate,
        networkObserver.isConnected,
        wifiGate,
        inForeground,
        retryTrigger.onStart { emit(Unit) },
    ) { authedAndAllowed, online, wifiOk, foreground, _ ->
        GateDecision(
            authedAndAllowed = authedAndAllowed,
            online = online,
            wifiOk = wifiOk,
            inForeground = foreground,
        )
    }.distinctUntilChanged()

    init {
        // BUG-1 fix: drive idle/connectivity status from an ALWAYS-ON collector,
        // independent of who (if anyone) is subscribed to [events]. The status
        // side-effect used to live inside the [events] flow (WhileSubscribed), so
        // if its sole subscriber (SyncEventDispatcher) ever dropped, the gate
        // combine tore down after the 5s grace and `_status` FROZE — e.g. stuck
        // on OFFLINE after connectivity recovered (no input re-fired it). The SSE
        // flow still owns CONNECTING→SYNCED/ERROR while connected; this owns the
        // OFFLINE/PAUSED/idle-CONNECTING states. The single `shouldConnect`
        // decision is the only one that maps to CONNECTING here, and you can't
        // transition between two distinct shouldConnect decisions, so this never
        // flickers a live SYNCED back to CONNECTING.
        gate
            .onEach { decision ->
                // One line per distinct gate transition (the flow is
                // distinctUntilChanged'd). Makes the #193 foreground gate
                // observable in logcat: shouldConnect flips false when the app
                // backgrounds / goes offline / loses Wi-Fi and the socket is
                // torn down, true when it foregrounds and the socket re-opens
                // (resuming from Last-Event-ID). Grep `SyncRepo` to watch it.
                logger.info(
                    TAG,
                    "SSE gate -> shouldConnect=${decision.shouldConnect} " +
                        "(authed=${decision.authedAndAllowed} online=${decision.online} " +
                        "wifiOk=${decision.wifiOk} foreground=${decision.inForeground})",
                )
                _status.value = decision.idleStatus()
            }
            .launchIn(applicationScope)
    }

    override val events: SharedFlow<SyncEvent> = gate
        .flatMapLatest { decision ->
            if (!decision.shouldConnect) {
                emptyFlow()
            } else {
                // A new gate decision opened the socket (login / network recovery / foreground).
                // Reset the backoff counter so this fresh reconnect is immediate rather than
                // inheriting a stale delay from the previous connection's failures. Retries WITHIN
                // this activation still accumulate via shouldRetry — this runs once per transition.
                attempt = 0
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
        justRefreshed = false
        sessionRevoked.value = false
        _status.value = SyncStatus.CONNECTING
        retryTrigger.tryEmit(Unit)
    }

    private fun openSseFlow(): Flow<SyncEvent> = callbackFlow {
        _status.value = SyncStatus.CONNECTING
        val resumeFromId = syncPreferences.lastEventId.firstOrNull()

        // Diagnostic log for #111 triage. Each line = one SSE socket open.
        // Before the distinctUntilChanged fix this fired every ~3s under
        // load on Android (network-callback re-emissions cascading through
        // the combine + flatMapLatest). After the fix it should fire only
        // on real gate transitions: login, logout, network on/off, wifi
        // policy change, manual retry, explicit revocation.
        logger.info(TAG, "SSE openSseFlow resumeFromId=${resumeFromId ?: "-"}")

        httpClient.sse(
            urlString = constructRoute(SYNC_EVENTS_ROUTE),
            request = {
                if (resumeFromId != null) {
                    header("Last-Event-ID", resumeFromId)
                }
                // SSE is a long-lived stream: idle detection is owned by the
                // app-level [HEARTBEAT_TIMEOUT] watchdog in [consumeSession], not
                // by the socket. Override the engine's read timeout so the socket
                // doesn't close between the backend's 30s heartbeats.
                timeout {
                    socketTimeoutMillis = HttpTimeoutConfig.INFINITE_TIMEOUT_MS
                    requestTimeoutMillis = HttpTimeoutConfig.INFINITE_TIMEOUT_MS
                }
            },
            // Surface the server's 30s heartbeat *comments* to `incoming`. Ktor
            // drops comment-only frames by default, so without this the
            // [HEARTBEAT_TIMEOUT] watchdog in [consumeSession] never sees the
            // keepalive and tears the idle stream down every 60s — churning
            // reconnects, preventing reliable FULL_SYNC_REQUIRED delivery (T6),
            // and (because no real event survives to be persisted) leaving the
            // resume cursor empty (`resumeFromId=-`). consumeSession already
            // no-ops these frames via `frame.data ?: continue`, so they only
            // reset the watchdog. (#199 device triage 2026-06-10.)
            showCommentEvents = true,
        ) {
            // Reaching this block means the SSE handshake completed (200 OK + the
            // server is willing to stream). The token the Ktor Auth plugin
            // attached this attempt is therefore good — clear the "we just
            // refreshed and are waiting to confirm" gate so a future 401/403 is
            // treated as a fresh stale-token event, not a terminal one.
            _status.value = SyncStatus.SYNCED
            attempt = 0
            justRefreshed = false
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
                //   1. `withTimeoutOrNull` returns `null` ⇒ no frame within
                //      HEARTBEAT_TIMEOUT ⇒ throw HeartbeatTimeoutException so
                //      retryWhen reconnects.
                //   2. `receiveCatching` returns a closed result ⇒ upstream Ktor
                //      flow ended (server hung up or socket dropped). Throw the
                //      upstream cause if present, or [SseStreamClosedException]
                //      so retryWhen can still reconnect — never mislabel a
                //      stream-close as a heartbeat timeout (that hid a Ktor
                //      LogLevel.BODY regression for days).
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
                // restart (at-least-once, matches server semantics). EXCEPTION:
                // FULL_SYNC_REQUIRED carries a sentinel eventId ("0"), not a real
                // cursor — persisting it would regress the resume cursor to 0 and, if
                // the subsequent /sync/status re-anchor fails, wedge the client in a
                // FULL_SYNC reconnect loop. The cursor is re-anchored by
                // SyncEventDispatcher.handleFullSync's getStatus instead (#199).
                if (domainEvent !is SyncEvent.FullSyncRequired) {
                    syncPreferences.setLastEventId(domainEvent.eventId)
                }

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

    /**
     * Visible to commonTest so the BUG-002 regression test can exercise the
     * SSE 401/403 → refresh → retry path and the second-401/403 → terminal
     * path without spinning up a real SSE socket. Production code paths only
     * invoke this through `events`'s `retryWhen { cause, _ -> shouldRetry(cause) }`.
     */
    internal suspend fun shouldRetry(cause: Throwable): Boolean {
        if (cause is CancellationException) return false

        // SSE auth failures: 401 (expired access token) or 403 (forbidden /
        // revoked session). Ktor's Bearer Auth plugin only intercepts REST
        // 401s — it cannot wrap SSE responses because SSE is a streaming
        // protocol — so this is the ONLY place an expired token attached to
        // a `/sync/events` request gets refreshed. Without this branch the
        // SSE flow loops forever on the stale token (BUG-002).
        val sseStatus = (cause as? SSEClientException)?.response?.status?.value
        if (sseStatus == 401 || sseStatus == 403) {
            if (justRefreshed) {
                // We just refreshed and the server STILL says 401/403 — this
                // isn't a stale-token problem, it's a permission / revoked-
                // session problem. Stop retrying and let the gate close the
                // flow via clearSession's effect on isLoggedIn. A revoked
                // session must also kill every localDek (ADR-038).
                logger.warn(
                    TAG,
                    "SSE auth failure after refresh — terminal",
                    cause,
                )
                forcedSessionTeardown.tearDown()
                sessionEventBus.tryEmit(SessionEvent.TokenInvalid)
                justRefreshed = false
                return false
            }
            logger.warn(
                TAG,
                "SSE auth failure (status=$sseStatus) — refreshing token",
                cause,
            )
            // Pass the access token that the failing socket carried so
            // TokenRefresher's "already rotated?" guard evaluates correctly.
            // Passing null (the old behaviour) made the guard short-circuit to
            // AlreadyRotated for ANY present session — so the real
            // POST /auth/refresh never fired, the reconnect re-used the same
            // expired token, the 2nd 401 tripped the terminal branch above, and
            // the user was force-logged-out on the first post-expiry SSE 401
            // (#144). The Auth plugin reads the bearer from this same
            // SessionManager, so this is the token that was attached.
            val failedAccessToken = sessionManager.getAccessToken()
            return when (tokenRefresher.tryRefresh(failedAccessToken)) {
                is TokenRefresher.Outcome.Refreshed,
                is TokenRefresher.Outcome.AlreadyRotated -> {
                    // tryRefresh persists the new pair to SessionManager but —
                    // unlike the REST refreshTokens path — does NOT update the
                    // BearerAuthProvider cache (it only re-reads loadTokens after
                    // clearToken). Without this the reconnect re-attaches the
                    // stale cached token → 401 → terminal → logout (#144).
                    httpClient.invalidateBearerCache()
                    justRefreshed = true
                    attempt = 0
                    _status.value = SyncStatus.CONNECTING
                    // Tiny delay so the next reconnect is visible as a state change
                    // and we don't hammer the server back-to-back.
                    delay(BACKOFF_AFTER_REFRESH)
                    true
                }
                TokenRefresher.Outcome.Failed -> {
                    // tryRefresh already cleared the session + emitted the
                    // appropriate SessionEvent; the upstream `combine` gate
                    // sees isLoggedIn = false and closes the flow.
                    false
                }
            }
        }

        // Existing back-off path for non-auth failures.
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

        /**
         * Tiny delay between a successful SSE-driven token refresh and the
         * follow-up reconnect attempt. Short enough that the new token is
         * used promptly, long enough that the status pill flicker is
         * perceptible and we don't hammer the server.
         */
        val BACKOFF_AFTER_REFRESH: Duration = 250.milliseconds
    }
}

private data class GateDecision(
    val authedAndAllowed: Boolean,
    val online: Boolean,
    val wifiOk: Boolean,
    val inForeground: Boolean,
) {
    val shouldConnect: Boolean = authedAndAllowed && online && wifiOk && inForeground

    /** Status to surface while the gate blocks (i.e. before we open). */
    fun idleStatus(): SyncStatus = when {
        !authedAndAllowed -> SyncStatus.PAUSED
        !online -> SyncStatus.OFFLINE
        // Backgrounded: socket intentionally closed; surface PAUSED (UI isn't visible anyway).
        !inForeground -> SyncStatus.PAUSED
        !wifiOk -> SyncStatus.PAUSED
        else -> SyncStatus.CONNECTING
    }
}

/** Sentinel exception used to trigger a reconnect when no activity arrives within the heartbeat window. */
private class HeartbeatTimeoutException : Exception("No SSE activity within heartbeat window")

/** Sentinel exception used when the upstream Ktor SSE flow ends without an upstream cause. */
private class SseStreamClosedException : Exception("SSE stream closed by upstream")
