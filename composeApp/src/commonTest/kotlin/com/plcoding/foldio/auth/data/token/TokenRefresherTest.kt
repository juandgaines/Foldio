package com.plcoding.foldio.auth.data.token

import com.plcoding.foldio.auth.data.AuthApiService
import com.plcoding.foldio.auth.data.dto.TokenResponseDto
import com.plcoding.foldio.auth.domain.AuthError
import com.plcoding.foldio.auth.domain.SessionEventBus
import com.plcoding.foldio.core.data.crypto.LocalDekSessionCleanup
import com.plcoding.foldio.core.data.crypto.ThrowingClearSealer
import com.plcoding.foldio.core.database.ExternalEditKeyEntity
import com.plcoding.foldio.auth.test.FakeMasterKeyStore
import com.plcoding.foldio.core.domain.crypto.FakeLocalDekSealer
import com.plcoding.foldio.core.domain.crypto.MasterKeyStore
import com.plcoding.foldio.core.domain.session.SessionCleanupParticipant
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.core.test.TestDispatcherProvider
import com.plcoding.foldio.externaledit.data.FakeExternalEditKeyDao
import com.plcoding.foldio.sync.data.fakes.FakeSessionManager
import com.plcoding.foldio.sync.data.fakes.NoOpLogger
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * #144 regression — pins the `failedAccessToken` contract of [TokenRefresher.tryRefresh]
 * that the SSE call site ([com.plcoding.foldio.sync.data.KtorSyncRepository.shouldRetry])
 * depends on.
 *
 * The bug: the SSE path called `tryRefresh()` with **no argument** →
 * `failedAccessToken = null`. The "another waiter already rotated?" guard
 * (`currentAccessToken != failedAccessToken`) then read as `currentToken != null`,
 * which is true for ANY present session — so the refresher short-circuited to
 * [TokenRefresher.Outcome.AlreadyRotated] **without ever calling
 * `POST /auth/refresh`**, the SSE reconnect re-used the expired token, and the
 * second 401 force-logged-out the user.
 *
 * These tests exercise the REAL [TokenRefresher] (not the test-only
 * `FakeTokenRefresher`, whose override hid this entirely).
 */
class TokenRefresherTest {

    @Test
    fun `tryRefresh with null and a present session short-circuits to AlreadyRotated WITHOUT refreshing`() =
        runTest {
            // Documents the trap: passing null while a session is present never
            // hits the network. This is exactly what the old SSE call site did.
            val authService = FakeRefreshService(
                nextResult = Result.Success(
                    TokenResponseDto(userId = "u", accessToken = "new", refreshToken = "new-r"),
                ),
            )
            val refresher = buildRefresher(authService)

            val outcome = refresher.tryRefresh(failedAccessToken = null)

            assertIs<TokenRefresher.Outcome.AlreadyRotated>(outcome)
            assertEquals(
                0, authService.callCount,
                "null failedAccessToken must NOT trigger a real refresh (this was the #144 bug)",
            )
        }

    @Test
    fun `tryRefresh with currentToken performs a real refresh exactly once`() = runTest {
        // The fixed SSE call site passes the session's current access token.
        // current == failed → the AlreadyRotated guard is skipped → real refresh.
        val authService = FakeRefreshService(
            nextResult = Result.Success(
                TokenResponseDto(userId = "u", accessToken = "new", refreshToken = "new-r"),
            ),
        )
        val sessionManager = FakeSessionManager(loggedIn = true)
        val refresher = buildRefresher(authService, sessionManager)

        val current = sessionManager.getAccessToken()
        val outcome = refresher.tryRefresh(failedAccessToken = current)

        assertIs<TokenRefresher.Outcome.Refreshed>(outcome)
        assertEquals(1, authService.callCount, "must call POST /auth/refresh exactly once")
        assertEquals("test-refresh", authService.lastRefreshToken)
        assertEquals("new", sessionManager.getAccessToken(), "new pair must be persisted")
    }

    @Test
    fun `tryRefresh with staleToken when another waiter already rotated returns AlreadyRotated without refreshing`() =
        runTest {
            // Race path stays intact: the failing token differs from the current
            // (someone refreshed while we were queued) → reuse, no double refresh
            // (a double POST /auth/refresh would trip server reuse-detection).
            val authService = FakeRefreshService(
                nextResult = Result.Success(
                    TokenResponseDto(userId = "u", accessToken = "new", refreshToken = "new-r"),
                ),
            )
            val sessionManager = FakeSessionManager(loggedIn = true) // current = "test-access"
            val refresher = buildRefresher(authService, sessionManager)

            val outcome = refresher.tryRefresh(failedAccessToken = "stale-old-token")

            assertIs<TokenRefresher.Outcome.AlreadyRotated>(outcome)
            assertEquals(
                0, authService.callCount,
                "already-rotated race must reuse the current token, not refresh again",
            )
        }

    @Test
    fun `forced logout on refresh failure invalidates localDeks and drops the key rows`() = runTest {
        val sealer = FakeLocalDekSealer()
        val localDek = sealer.seal(ByteArray(32) { 9 })
        val dao = FakeExternalEditKeyDao().apply {
            upsert(ExternalEditKeyEntity("doc-1", "wrapped", localDek, createdAt = 0L))
        }
        val sessionManager = FakeSessionManager(loggedIn = true)
        val refresher = buildRefresher(
            FakeRefreshService(nextResult = Result.Failure(AuthError.TokenReuse)),
            sessionManager,
            localDekCleanup = LocalDekSessionCleanup(sealer, dao, NoOpLogger),
        )

        val outcome = refresher.tryRefresh(failedAccessToken = sessionManager.getAccessToken())

        assertIs<TokenRefresher.Outcome.Failed>(outcome)
        assertNull(sealer.open(localDek))
        assertTrue(dao.rows.isEmpty())
        assertEquals(1, sessionManager.clearSessionCallCount)
    }

    @Test
    fun `forced logout with no refresh token also invalidates localDeks`() = runTest {
        val sealer = FakeLocalDekSealer()
        val localDek = sealer.seal(ByteArray(32) { 9 })
        val refresher = buildRefresher(
            FakeRefreshService(nextResult = Result.Failure(AuthError.TokenReuse)),
            FakeSessionManager(loggedIn = false),
            localDekCleanup = LocalDekSessionCleanup(sealer, FakeExternalEditKeyDao(), NoOpLogger),
        )

        val outcome = refresher.tryRefresh(failedAccessToken = null)

        assertIs<TokenRefresher.Outcome.Failed>(outcome)
        assertNull(sealer.open(localDek))
    }

    @Test
    fun `a throwing sealer clear does not abort the forced logout`() = runTest {
        val sealer = ThrowingClearSealer()
        val sessionManager = FakeSessionManager(loggedIn = true)
        val refresher = buildRefresher(
            FakeRefreshService(nextResult = Result.Failure(AuthError.TokenReuse)),
            sessionManager,
            localDekCleanup = LocalDekSessionCleanup(sealer, FakeExternalEditKeyDao(), NoOpLogger),
        )

        val outcome = refresher.tryRefresh(failedAccessToken = sessionManager.getAccessToken())

        assertIs<TokenRefresher.Outcome.Failed>(outcome)
        assertEquals(1, sealer.clearCallCount)
        assertEquals(1, sessionManager.clearSessionCallCount)
    }

    @Test
    fun `a throwing biometric-blob clear still invalidates localDeks and clears the session`() = runTest {
        val sealer = FakeLocalDekSealer()
        val localDek = sealer.seal(ByteArray(32) { 9 })
        val sessionManager = FakeSessionManager(loggedIn = true)
        val refresher = buildRefresher(
            FakeRefreshService(nextResult = Result.Failure(AuthError.TokenReuse)),
            sessionManager,
            localDekCleanup = LocalDekSessionCleanup(sealer, FakeExternalEditKeyDao(), NoOpLogger),
            masterKeyStore = ThrowingClearMasterKeyStore(),
        )

        val outcome = refresher.tryRefresh(failedAccessToken = sessionManager.getAccessToken())

        assertIs<TokenRefresher.Outcome.Failed>(outcome)
        assertNull(sealer.open(localDek))
        assertEquals(1, sessionManager.clearSessionCallCount)
    }

    // region helpers ----------------------------------------------------------

    private fun buildRefresher(
        authService: AuthApiService,
        sessionManager: FakeSessionManager = FakeSessionManager(loggedIn = true),
        localDekCleanup: SessionCleanupParticipant = SessionCleanupParticipant {},
        masterKeyStore: MasterKeyStore = FakeMasterKeyStore(),
    ): TokenRefresher = TokenRefresher(
        sessionManager = sessionManager,
        sessionEventBus = SessionEventBus(),
        authApiServiceProvider = { authService },
        forcedSessionTeardown = testForcedSessionTeardown(
            sessionManager = sessionManager,
            masterKeyStore = masterKeyStore,
            localDekCleanup = localDekCleanup,
        ),
    )

    /**
     * Subclass of [AuthApiService] that overrides only [refreshToken]. Mirrors the
     * fake in `TokenInterceptorTest`; the unused HttpClient/dispatchers are dummies.
     */
    private class FakeRefreshService(
        private val nextResult: Result<TokenResponseDto, DataError>,
    ) : AuthApiService(
        httpClient = HttpClient(MockEngine { _ ->
            respond("", HttpStatusCode.OK, headersOf())
        }),
        dispatchers = TestDispatcherProvider(),
    ) {
        var callCount: Int = 0
            private set
        var lastRefreshToken: String? = null
            private set

        override suspend fun refreshToken(
            refreshToken: String,
        ): Result<TokenResponseDto, DataError> {
            callCount++
            lastRefreshToken = refreshToken
            return nextResult
        }
    }

    // endregion
}
