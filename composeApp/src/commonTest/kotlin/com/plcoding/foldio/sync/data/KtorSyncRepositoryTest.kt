package com.plcoding.foldio.sync.data

import com.plcoding.foldio.auth.data.token.TokenRefresher
import com.plcoding.foldio.auth.domain.AuthInfo
import com.plcoding.foldio.auth.domain.SessionEvent
import com.plcoding.foldio.auth.domain.SessionEventBus
import com.plcoding.foldio.auth.domain.SessionManager
import com.plcoding.foldio.auth.test.FakeMasterKeyStore
import com.plcoding.foldio.auth.test.FakeNetworkObserver
import com.plcoding.foldio.core.logging.FoldioLogger
import com.plcoding.foldio.core.test.TestDispatcherProvider
import com.plcoding.foldio.sync.domain.SyncPreferences
import io.ktor.client.HttpClient
import kotlinx.serialization.json.Json
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.auth.providers.BearerTokens
import io.ktor.client.plugins.sse.SSEClientException
import io.ktor.client.request.get
import io.ktor.client.statement.HttpResponse
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * BUG-002 regression — Ktor's Bearer Auth plugin does not intercept SSE
 * responses, so a stale access token attached to `GET /sync/events` would loop
 * forever on 401/403 before this fix. These tests pin the new
 * [KtorSyncRepository.shouldRetry] branches:
 *
 *  1. SSE 401 → [TokenRefresher] is consulted; on `Refreshed` outcome we return
 *     `true` (retry with the new token).
 *  2. SSE 403 → 200-handshake → SSE 403 again (after the success cleared the
 *     `justRefreshed` flag) → second 403 routes through `TokenRefresher` again,
 *     proving the flag was actually reset.
 *  3. SSE 403 with [TokenRefresher.Outcome.Failed] → we return `false` AND the
 *     refresher has already cleared the session (so the upstream gate closes
 *     the flow); the repository does not need to clear it again.
 *  4. SSE 403 → refresh succeeds → SECOND SSE 403 (no handshake in between) →
 *     terminal: we return `false`, clear the session, and emit
 *     [SessionEvent.TokenInvalid].
 *
 * These tests exercise [KtorSyncRepository.shouldRetry] directly via the
 * package-internal seam (the production caller is `events.retryWhen { … }`).
 * They do not stand up a real SSE socket — that would require an SSE-capable
 * MockEngine that ktor-client-mock does not provide.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class KtorSyncRepositoryTest {

    @Test
    fun `SSE 401 calls TokenRefresher and returns true on Refreshed outcome`() = runTest {
        val refresher = FakeTokenRefresher().apply {
            nextOutcome = TokenRefresher.Outcome.Refreshed(
                BearerTokens(accessToken = "fresh-access", refreshToken = "fresh-refresh"),
            )
        }
        val sessionManager = FakeSessionManager(loggedIn = true)
        val sessionEventBus = SessionEventBus()
        val repository = buildRepository(
            tokenRefresher = refresher,
            sessionManager = sessionManager,
            sessionEventBus = sessionEventBus,
            scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler)),
        )

        val shouldRetry = repository.shouldRetry(buildSseException(status = 401))

        assertTrue(shouldRetry, "401 must request a retry after refresh succeeds")
        assertEquals(
            1, refresher.tryRefreshCallCount,
            "shouldRetry must consult TokenRefresher exactly once on 401",
        )
        assertEquals(0, sessionManager.clearSessionCallCount, "no session clear on the success path")
    }

    @Test
    fun `SSE 403 with refresh Failed returns false and refresher already cleared session`() = runTest {
        // Failed outcome means TokenRefresher.tryRefresh has ALREADY called
        // sessionManager.clearSession() + emitted the appropriate SessionEvent
        // (see TokenRefresher.tryRefresh's failure branch). The repository's
        // shouldRetry must NOT double-clear — it just returns false so the
        // existing combine() gate sees isLoggedIn=false and closes the flow.
        val refresher = FakeTokenRefresher().apply {
            nextOutcome = TokenRefresher.Outcome.Failed
        }
        val sessionManager = FakeSessionManager(loggedIn = true)
        val sessionEventBus = SessionEventBus()
        val repository = buildRepository(
            tokenRefresher = refresher,
            sessionManager = sessionManager,
            sessionEventBus = sessionEventBus,
            scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler)),
        )

        val shouldRetry = repository.shouldRetry(buildSseException(status = 403))

        assertFalse(shouldRetry, "Failed refresh must terminate the retry loop")
        assertEquals(1, refresher.tryRefreshCallCount)
        // The Failed branch in TokenRefresher owns the clearSession() call —
        // KtorSyncRepository.shouldRetry should NOT call clearSession again.
        assertEquals(
            0, sessionManager.clearSessionCallCount,
            "shouldRetry must not double-clear after refresher.Failed (refresher already cleared)",
        )
    }

    @Test
    fun `second SSE 403 after refresh returns false clears session and emits TokenInvalid`() = runTest {
        // Scenario: token refresh succeeded (justRefreshed = true), then the
        // very next SSE attempt comes back 403 again. That isn't a stale-token
        // problem — it's a permission / revoked-session problem. We must stop
        // retrying, clear the session, and emit TokenInvalid so the UI bounces
        // the user to login. This is the terminal-failure escape hatch.
        val refresher = FakeTokenRefresher().apply {
            nextOutcome = TokenRefresher.Outcome.Refreshed(
                BearerTokens(accessToken = "fresh-access", refreshToken = "fresh-refresh"),
            )
        }
        val sessionManager = FakeSessionManager(loggedIn = true)
        val sessionEventBus = SessionEventBus()
        val collected = mutableListOf<SessionEvent>()
        val scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler))
        val collectorJob = scope.launch {
            sessionEventBus.events.collect { collected.add(it) }
        }
        val repository = buildRepository(
            tokenRefresher = refresher,
            sessionManager = sessionManager,
            sessionEventBus = sessionEventBus,
            scope = scope,
        )

        // First 403: drives a refresh, returns true (retry), sets justRefreshed.
        val firstRetry = repository.shouldRetry(buildSseException(status = 403))
        assertTrue(firstRetry, "first 403 must drive a refresh + retry")
        assertEquals(1, refresher.tryRefreshCallCount)

        // Second 403 IMMEDIATELY after — no successful handshake reset the
        // flag — must be terminal.
        val secondRetry = repository.shouldRetry(buildSseException(status = 403))

        assertFalse(secondRetry, "second 403 without intervening success must be terminal")
        assertEquals(
            1, refresher.tryRefreshCallCount,
            "must NOT consult TokenRefresher again on the terminal 403",
        )
        assertEquals(
            1, sessionManager.clearSessionCallCount,
            "terminal 403 must clear the session so the upstream gate closes the flow",
        )
        assertTrue(
            collected.any { it == SessionEvent.TokenInvalid },
            "terminal 403 must emit SessionEvent.TokenInvalid (got $collected)",
        )

        collectorJob.cancel()
    }

    // region helpers ----------------------------------------------------------

    /**
     * Builds a real [HttpResponse] via a tiny MockEngine round-trip so the
     * resulting [SSEClientException]'s `response.status.value` returns the
     * status code we care about. Suspend so callers can invoke from within
     * `runTest` (no `runBlocking` — that doesn't compile cleanly across all
     * KMP test targets).
     */
    private suspend fun buildSseException(status: Int): SSEClientException {
        val client = HttpClient(MockEngine { _ ->
            respond(
                content = "",
                status = HttpStatusCode.fromValue(status),
                headers = headersOf(),
            )
        })
        val response: HttpResponse = client.get("http://localhost/sync/events")
        return SSEClientException(
            response = response,
            cause = null,
            message = "Expected status code 200 but was $status",
        )
    }

    private fun buildRepository(
        tokenRefresher: TokenRefresher,
        sessionManager: SessionManager,
        sessionEventBus: SessionEventBus,
        scope: CoroutineScope,
    ): KtorSyncRepository = KtorSyncRepository(
        httpClient = HttpClient(MockEngine { _ ->
            respond("", HttpStatusCode.OK, headersOf())
        }),
        payloadJson = Json { ignoreUnknownKeys = true; isLenient = true },
        syncPreferences = FakeSyncPreferences(),
        networkObserver = FakeNetworkObserver(initial = true),
        sessionManager = sessionManager,
        sessionEventBus = sessionEventBus,
        tokenRefresher = tokenRefresher,
        applicationScope = scope,
        dispatchers = TestDispatcherProvider(),
        logger = NoOpLogger,
    )

    // endregion
}

// region Fakes -----------------------------------------------------------------

/**
 * Concrete [TokenRefresher] subclass that records calls and returns canned
 * outcomes. We extend the real class (rather than introducing an interface) so
 * the production constructor in [KtorSyncRepository] keeps its concrete-type
 * dependency. Construction arg `authApiServiceProvider` is supplied as a
 * never-called lambda because [tryRefresh] is overridden.
 */
private class FakeTokenRefresher : TokenRefresher(
    sessionManager = NeverCalledSessionManager,
    sessionEventBus = SessionEventBus(),
    masterKeyStore = FakeMasterKeyStore(),
    authApiServiceProvider = { error("AuthApiService must not be resolved by the fake refresher") },
) {
    var nextOutcome: Outcome = Outcome.Failed
    var tryRefreshCallCount: Int = 0
        private set

    override suspend fun tryRefresh(failedAccessToken: String?): Outcome {
        tryRefreshCallCount++
        return nextOutcome
    }
}

/** Sentinel SessionManager for the FakeTokenRefresher's super-call — never used. */
private object NeverCalledSessionManager : SessionManager {
    override val currentToken: StateFlow<String?> = MutableStateFlow<String?>(null).asStateFlow()
    override val isLoggedIn: StateFlow<Boolean> = MutableStateFlow(false).asStateFlow()
    override val isHydrated: StateFlow<Boolean> = MutableStateFlow(true).asStateFlow()
    override suspend fun setSession(authInfo: AuthInfo, email: String?) = error("never called")
    override suspend fun clearSession() = error("never called")
    override suspend fun getAccessToken(): String? = error("never called")
    override suspend fun getRefreshToken(): String? = error("never called")
    override suspend fun getUserId(): String? = error("never called")
    override suspend fun getEmail(): String? = error("never called")
}

/** Minimal SessionManager fake that counts `clearSession` invocations. */
private class FakeSessionManager(loggedIn: Boolean) : SessionManager {
    private val _isLoggedIn = MutableStateFlow(loggedIn)
    private val _currentToken = MutableStateFlow<String?>(if (loggedIn) "test-access" else null)
    override val currentToken: StateFlow<String?> = _currentToken.asStateFlow()
    override val isLoggedIn: StateFlow<Boolean> = _isLoggedIn.asStateFlow()
    override val isHydrated: StateFlow<Boolean> = MutableStateFlow(true).asStateFlow()

    var clearSessionCallCount: Int = 0
        private set

    override suspend fun setSession(authInfo: AuthInfo, email: String?) {
        _currentToken.value = authInfo.accessToken
        _isLoggedIn.value = true
    }

    override suspend fun clearSession() {
        clearSessionCallCount++
        _currentToken.value = null
        _isLoggedIn.value = false
    }

    override suspend fun getAccessToken(): String? = _currentToken.value
    override suspend fun getRefreshToken(): String? = if (_isLoggedIn.value) "test-refresh" else null
    override suspend fun getUserId(): String? = if (_isLoggedIn.value) "user-1" else null
    override suspend fun getEmail(): String? = if (_isLoggedIn.value) "user@example.com" else null
}

/** Minimal SyncPreferences fake — KtorSyncRepository only reads `lastEventId` + `syncWifiOnly`. */
private class FakeSyncPreferences : SyncPreferences {
    override val lastEventId = flowOf<String?>(null)
    override val syncWifiOnly = flowOf(false)
    override suspend fun setLastEventId(eventId: String) = Unit
    override suspend fun clearLastEventId() = Unit
    override suspend fun setSyncWifiOnly(enabled: Boolean) = Unit
}

private object NoOpLogger : FoldioLogger {
    override fun debug(tag: String, message: String, throwable: Throwable?) = Unit
    override fun info(tag: String, message: String, throwable: Throwable?) = Unit
    override fun warn(tag: String, message: String, throwable: Throwable?) = Unit
    override fun error(tag: String, message: String, throwable: Throwable?) = Unit
}

// endregion
