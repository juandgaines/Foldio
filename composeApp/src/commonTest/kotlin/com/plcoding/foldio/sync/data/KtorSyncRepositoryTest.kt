package com.plcoding.foldio.sync.data

import com.plcoding.foldio.auth.data.token.ForcedSessionTeardown
import com.plcoding.foldio.auth.data.token.ThrowingClearMasterKeyStore
import com.plcoding.foldio.auth.data.token.TokenRefresher
import com.plcoding.foldio.auth.data.token.testForcedSessionTeardown
import com.plcoding.foldio.core.data.crypto.LocalDekSessionCleanup
import com.plcoding.foldio.core.database.ExternalEditKeyEntity
import com.plcoding.foldio.core.domain.crypto.FakeLocalDekSealer
import com.plcoding.foldio.externaledit.data.FakeExternalEditKeyDao
import com.plcoding.foldio.auth.domain.SessionEvent
import com.plcoding.foldio.auth.domain.SessionEventBus
import com.plcoding.foldio.auth.domain.SessionManager
import com.plcoding.foldio.auth.test.FakeAppLifecycleObserver
import com.plcoding.foldio.auth.test.FakeNetworkObserver
import com.plcoding.foldio.core.data.lifecycle.AppLifecycleObserver
import com.plcoding.foldio.core.test.TestDispatcherProvider
import com.plcoding.foldio.sync.data.fakes.FakeSessionManager
import com.plcoding.foldio.sync.data.fakes.FakeSyncPreferences
import com.plcoding.foldio.sync.data.fakes.FakeTokenRefresher
import com.plcoding.foldio.sync.data.fakes.NoOpLogger
import com.plcoding.foldio.sync.domain.SyncStatus
import app.cash.turbine.test
import io.ktor.client.HttpClient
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
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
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
    fun `SSE 401 passes the session's current access token to TokenRefresher not null`() = runTest {
        // #144 regression. The SSE call site previously called tryRefresh() with
        // no argument → failedAccessToken=null → the real TokenRefresher's
        // "already rotated?" guard short-circuited to AlreadyRotated for ANY
        // present session, so POST /auth/refresh NEVER fired and the user was
        // force-logged-out on the first post-expiry SSE 401. The fix passes the
        // session's current access token; this pins that contract.
        val refresher = FakeTokenRefresher().apply {
            nextOutcome = TokenRefresher.Outcome.Refreshed(
                BearerTokens(accessToken = "fresh-access", refreshToken = "fresh-refresh"),
            )
        }
        val sessionManager = FakeSessionManager(loggedIn = true)
        val repository = buildRepository(
            tokenRefresher = refresher,
            sessionManager = sessionManager,
            sessionEventBus = SessionEventBus(),
            scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler)),
        )

        repository.shouldRetry(buildSseException(status = 401))

        assertEquals(
            sessionManager.getAccessToken(),
            refresher.lastFailedAccessToken,
            "SSE refresh must pass the session's current access token, not null (#144)",
        )
        assertTrue(
            refresher.lastFailedAccessToken != null,
            "failedAccessToken must be non-null while a session is present (#144)",
        )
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

    @Test
    fun `terminal SSE 403 invalidates localDeks and clears the session even if an earlier step throws`() =
        runTest {
            val refresher = FakeTokenRefresher().apply {
                nextOutcome = TokenRefresher.Outcome.Refreshed(
                    BearerTokens(accessToken = "fresh-access", refreshToken = "fresh-refresh"),
                )
            }
            val sealer = FakeLocalDekSealer()
            val localDek = sealer.seal(ByteArray(32) { 5 })
            val keyDao = FakeExternalEditKeyDao().apply {
                upsert(ExternalEditKeyEntity("doc-1", "wrapped", localDek, createdAt = 0L))
            }
            val sessionManager = FakeSessionManager(loggedIn = true)
            val scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler))
            val repository = buildRepository(
                tokenRefresher = refresher,
                sessionManager = sessionManager,
                sessionEventBus = SessionEventBus(),
                scope = scope,
                // Biometric-blob clear and upload cancel both throw; neither may skip the rest.
                forcedSessionTeardown = testForcedSessionTeardown(
                    sessionManager = sessionManager,
                    masterKeyStore = ThrowingClearMasterKeyStore(),
                    localDekCleanup = LocalDekSessionCleanup(sealer, keyDao, NoOpLogger),
                ),
            )

            assertTrue(repository.shouldRetry(buildSseException(status = 403)))
            assertFalse(repository.shouldRetry(buildSseException(status = 403)))

            assertNull(sealer.open(localDek), "terminal SSE auth failure must kill the sealing key")
            assertTrue(keyDao.rows.isEmpty(), "terminal SSE auth failure must drop the key rows")
            assertEquals(1, sessionManager.clearSessionCallCount)

            scope.cancel()
        }

    @Test
    fun `backgrounding pauses the gate and foregrounding resumes connecting`() = runTest {
        // #193 upgrade: app lifecycle gates the SSE socket. When authed + online, the always-on
        // status driver reports CONNECTING (the gate wants to open) in the foreground and PAUSED
        // once backgrounded (socket intentionally closed). Driven entirely by the gate's
        // idleStatus() mapping — no real SSE socket needed.
        val lifecycle = FakeAppLifecycleObserver(initial = true)
        val scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler))
        val repository = buildRepository(
            tokenRefresher = FakeTokenRefresher(),
            sessionManager = FakeSessionManager(loggedIn = true),
            sessionEventBus = SessionEventBus(),
            scope = scope,
            appLifecycleObserver = lifecycle,
        )

        repository.status.test {
            assertEquals(SyncStatus.CONNECTING, awaitItem(), "foreground + authed + online → CONNECTING")

            lifecycle.setInForeground(false)
            assertEquals(SyncStatus.PAUSED, awaitItem(), "backgrounded → gate closed → PAUSED")

            lifecycle.setInForeground(true)
            assertEquals(SyncStatus.CONNECTING, awaitItem(), "foregrounded → gate re-opens → CONNECTING")

            cancelAndIgnoreRemainingEvents()
        }

        scope.cancel()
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
        appLifecycleObserver: AppLifecycleObserver = FakeAppLifecycleObserver(initial = true),
        forcedSessionTeardown: ForcedSessionTeardown = testForcedSessionTeardown(sessionManager),
    ): KtorSyncRepository = KtorSyncRepository(
        httpClient = HttpClient(MockEngine { _ ->
            respond("", HttpStatusCode.OK, headersOf())
        }),
        payloadJson = Json { ignoreUnknownKeys = true; isLenient = true },
        syncPreferences = FakeSyncPreferences(),
        networkObserver = FakeNetworkObserver(initial = true),
        appLifecycleObserver = appLifecycleObserver,
        sessionManager = sessionManager,
        sessionEventBus = sessionEventBus,
        tokenRefresher = tokenRefresher,
        forcedSessionTeardown = forcedSessionTeardown,
        applicationScope = scope,
        dispatchers = TestDispatcherProvider(),
        logger = NoOpLogger,
    )

    // endregion
}

// Fakes live in `fakes/` — one file per class.
