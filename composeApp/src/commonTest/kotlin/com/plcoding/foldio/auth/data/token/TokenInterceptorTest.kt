package com.plcoding.foldio.auth.data.token

import com.plcoding.foldio.auth.data.AuthApiService
import com.plcoding.foldio.auth.data.SessionManagerImpl
import com.plcoding.foldio.auth.data.dto.TokenResponseDto
import com.plcoding.foldio.auth.domain.AuthError
import com.plcoding.foldio.auth.domain.AuthInfo
import com.plcoding.foldio.auth.domain.SessionEvent
import com.plcoding.foldio.auth.domain.SessionEventBus
import com.plcoding.foldio.auth.test.FakeMasterKeyStore
import com.plcoding.foldio.auth.test.FakeMasterKeyVault
import com.plcoding.foldio.auth.test.FakeSecureTokenStorage
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.core.test.TestDispatcherProvider
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.statement.HttpResponse
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import io.ktor.utils.io.ByteReadChannel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Unit tests for [installTokenInterceptor] — the highest-risk component in the auth
 * flow. Pins:
 *   - Happy path (no refresh when request succeeds)
 *   - Single-401 refresh + retry
 *   - Concurrent-401 coalescing (N requests, 1 refresh)
 *   - Refresh failure -> session cleared + original 401 propagates
 *   - Auth routes skip the Bearer header
 *   - The interceptor never recurses on /auth/refresh
 */
@OptIn(ExperimentalCoroutinesApi::class)
class TokenInterceptorTest {

    @Test
    fun `happy path - request succeeds without refresh`() = runTest {
        val (storage, sessionManager) = buildSessionManager(
            initialAccess = "valid-access",
            initialRefresh = "valid-refresh",
            scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler)),
        )
        val fakeApi = FakeRefreshService(
            nextResult = Result.Failure(DataError.Remote.UNKNOWN), // should never be called
        )
        val tracker = RequestTracker()

        val client = clientWithInterceptor(
            sessionManager = sessionManager,
            apiProvider = { fakeApi },
            engine = MockEngine { request ->
                tracker.record(request)
                respond(
                    content = """{"ok":true}""",
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                )
            },
        )

        val response: HttpResponse = client.get("https://example.com/api/v1/files")

        assertEquals(HttpStatusCode.OK, response.status)
        assertEquals(0, fakeApi.callCount)
        assertEquals(1, tracker.requestsTo("https://example.com/api/v1/files"))
        assertEquals("valid-access", tracker.lastAuthTokenFor("https://example.com/api/v1/files"))
        assertEquals("valid-access", storage.accessToken) // unchanged
    }

    @Test
    fun `401 triggers single refresh and request retry succeeds`() = runTest {
        val (storage, sessionManager) = buildSessionManager(
            initialAccess = "stale-access",
            initialRefresh = "valid-refresh",
            scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler)),
        )
        val fakeApi = FakeRefreshService(
            nextResult = Result.Success(
                TokenResponseDto(
                    userId = "user-1",
                    accessToken = "new-access",
                    refreshToken = "new-refresh",
                ),
            ),
        )
        val tracker = RequestTracker()

        val client = clientWithInterceptor(
            sessionManager = sessionManager,
            apiProvider = { fakeApi },
            engine = MockEngine { request ->
                tracker.record(request)
                val requestsToFiles =
                    tracker.requestsTo("https://example.com/api/v1/files")
                if (requestsToFiles == 1) {
                    respond(
                        content = """{"error":"expired"}""",
                        status = HttpStatusCode.Unauthorized,
                        headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                    )
                } else {
                    respond(
                        content = """{"ok":true}""",
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                    )
                }
            },
        )

        val response: HttpResponse = client.get("https://example.com/api/v1/files")

        assertEquals(HttpStatusCode.OK, response.status)
        // Exactly one refresh.
        assertEquals(1, fakeApi.callCount)
        assertEquals("valid-refresh", fakeApi.lastRefreshToken)
        // Two hits to the target endpoint: initial 401 + retry.
        assertEquals(2, tracker.requestsTo("https://example.com/api/v1/files"))
        // Session was updated with the refreshed tokens.
        assertEquals("new-access", storage.accessToken)
        assertEquals("new-refresh", storage.refreshToken)
    }

    @Test
    fun `concurrent 401s trigger only one refresh call`() = runTest {
        val scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler))
        val (_, sessionManager) = buildSessionManager(
            initialAccess = "stale-access",
            initialRefresh = "valid-refresh",
            scope = scope,
        )
        val fakeApi = FakeRefreshService(
            nextResult = Result.Success(
                TokenResponseDto(
                    userId = "user-1",
                    accessToken = "new-access",
                    refreshToken = "new-refresh",
                ),
            ),
        )
        val tracker = RequestTracker()

        val client = clientWithInterceptor(
            sessionManager = sessionManager,
            apiProvider = { fakeApi },
            engine = MockEngine { request ->
                tracker.record(request)
                // Every request with the stale access token returns 401; any other
                // request (i.e. after refresh) returns 200.
                val auth = request.headers[HttpHeaders.Authorization]
                if (auth == "Bearer stale-access") {
                    respond(
                        content = """{"error":"expired"}""",
                        status = HttpStatusCode.Unauthorized,
                        headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                    )
                } else {
                    respond(
                        content = """{"ok":true}""",
                        status = HttpStatusCode.OK,
                        headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                    )
                }
            },
        )

        val deferred = listOf(
            async { client.get("https://example.com/api/v1/files") },
            async { client.get("https://example.com/api/v1/folders") },
        )
        val responses = deferred.awaitAll()

        // Both eventually succeed.
        responses.forEach { assertEquals(HttpStatusCode.OK, it.status) }
        // Only a SINGLE refresh happened — the second waiter sees the refreshed token
        // via the mutex + "current token differs" check.
        assertEquals(1, fakeApi.callCount)
    }

    @Test
    fun `refresh failure clears session and propagates original 401`() = runTest {
        val (storage, sessionManager) = buildSessionManager(
            initialAccess = "stale-access",
            initialRefresh = "dead-refresh",
            scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler)),
        )
        val fakeApi = FakeRefreshService(
            nextResult = Result.Failure(DataError.Remote.UNAUTHORIZED),
        )

        val client = clientWithInterceptor(
            sessionManager = sessionManager,
            apiProvider = { fakeApi },
            engine = MockEngine { _ ->
                respond(
                    content = """{"error":"expired"}""",
                    status = HttpStatusCode.Unauthorized,
                    headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                )
            },
        )

        val response: HttpResponse = client.get("https://example.com/api/v1/files")

        assertEquals(HttpStatusCode.Unauthorized, response.status)
        assertEquals(1, fakeApi.callCount)
        // Session must be cleared on refresh failure so the UI can route to login.
        assertNull(storage.accessToken)
        assertNull(storage.refreshToken)
    }

    @Test
    fun `auth routes do not carry a Bearer header`() = runTest {
        val (_, sessionManager) = buildSessionManager(
            initialAccess = "valid-access",
            initialRefresh = "valid-refresh",
            scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler)),
        )
        val fakeApi = FakeRefreshService(
            nextResult = Result.Failure(DataError.Remote.UNKNOWN),
        )
        val tracker = RequestTracker()

        val client = clientWithInterceptor(
            sessionManager = sessionManager,
            apiProvider = { fakeApi },
            engine = MockEngine { request ->
                tracker.record(request)
                respond(
                    content = "{}",
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                )
            },
        )

        // Rule-11 carve-out (CRIT-002 in the UPG-001 review). The previous
        // endpoint set referenced /auth/password-reset/{request,confirm},
        // both deleted by commit 0078806 — the test was passing only because
        // the URLs no longer existed. The current public/sessionless endpoint
        // set per docs/backend-api/01-authentication.md is:
        //   - /auth/params           (KDF lookup)
        //   - /auth/register         (registration)
        //   - /auth/verify           (email verification)
        //   - /auth/verify/resend    (resend verification)
        //   - /auth/login            (ZK login)
        //   - /auth/refresh          (token refresh)
        //   - /auth/password-change/confirm  (sessionless — token-gated, no Bearer)
        //
        // The interceptor's sendWithoutRequest filter excludes the entire
        // `/auth/` prefix, so none of these carry an interceptor-attached
        // Bearer header.
        client.post("https://example.com/api/v1/auth/params")
        client.post("https://example.com/api/v1/auth/register")
        client.post("https://example.com/api/v1/auth/verify")
        client.post("https://example.com/api/v1/auth/verify/resend")
        client.post("https://example.com/api/v1/auth/login")
        client.post("https://example.com/api/v1/auth/refresh")
        client.post("https://example.com/api/v1/auth/password-change/confirm")

        assertNull(tracker.lastAuthTokenFor("https://example.com/api/v1/auth/params"))
        assertNull(tracker.lastAuthTokenFor("https://example.com/api/v1/auth/register"))
        assertNull(tracker.lastAuthTokenFor("https://example.com/api/v1/auth/verify"))
        assertNull(tracker.lastAuthTokenFor("https://example.com/api/v1/auth/verify/resend"))
        assertNull(tracker.lastAuthTokenFor("https://example.com/api/v1/auth/login"))
        assertNull(tracker.lastAuthTokenFor("https://example.com/api/v1/auth/refresh"))
        assertNull(tracker.lastAuthTokenFor("https://example.com/api/v1/auth/password-change/confirm"))
    }

    /**
     * UPG-001 — `/auth/password-change` (phase 1) requires an authenticated
     * session even though it sits under `/auth/`. The TokenInterceptor's
     * `sendWithoutRequest` filter excludes the whole `/auth/` prefix, so the
     * interceptor itself does NOT attach the Bearer header — but
     * `AuthApiService.changePassword(...)` sets `Authorization: Bearer
     * <accessToken>` explicitly via the request `builder`. This test pins that
     * explicit header reaches the server when the caller supplies it.
     *
     * Companion to CRIT-002: the previous endpoint set covered only routes
     * that don't carry a Bearer header at all. The new authenticated `/auth/`
     * carve-out needs its own positive assertion.
     */
    @Test
    fun `password-change phase 1 carries explicitly-attached Bearer header`() = runTest {
        val (_, sessionManager) = buildSessionManager(
            initialAccess = "valid-access",
            initialRefresh = "valid-refresh",
            scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler)),
        )
        val fakeApi = FakeRefreshService(
            nextResult = Result.Failure(DataError.Remote.UNKNOWN),
        )
        val tracker = RequestTracker()

        val client = clientWithInterceptor(
            sessionManager = sessionManager,
            apiProvider = { fakeApi },
            engine = MockEngine { request ->
                tracker.record(request)
                respond(
                    content = "{}",
                    status = HttpStatusCode.Accepted,
                    headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                )
            },
        )

        client.post("https://example.com/api/v1/auth/password-change") {
            // Mirrors AuthApiService.changePassword(): caller attaches Bearer
            // explicitly because the interceptor skips /auth/ routes.
            header(HttpHeaders.Authorization, "Bearer caller-supplied-access")
        }

        // The explicitly-set header must reach the server intact, NOT be
        // overwritten by the interceptor's loadTokens value ("valid-access").
        assertEquals(
            "caller-supplied-access",
            tracker.lastAuthTokenFor("https://example.com/api/v1/auth/password-change"),
        )
        // No refresh attempt — the response is 202, not 401.
        assertEquals(0, fakeApi.callCount)
    }

    @Test
    fun `refresh endpoint 401 does not trigger recursive refresh`() = runTest {
        val (_, sessionManager) = buildSessionManager(
            initialAccess = "valid-access",
            initialRefresh = "valid-refresh",
            scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler)),
        )
        val fakeApi = FakeRefreshService(
            nextResult = Result.Failure(DataError.Remote.UNKNOWN),
        )
        val tracker = RequestTracker()

        val client = clientWithInterceptor(
            sessionManager = sessionManager,
            apiProvider = { fakeApi },
            engine = MockEngine { request ->
                tracker.record(request)
                respond(
                    content = """{"error":"expired"}""",
                    status = HttpStatusCode.Unauthorized,
                    headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                )
            },
        )

        val response: HttpResponse = client.post("https://example.com/api/v1/auth/refresh")

        // 401 from /auth/refresh must propagate as-is. The interceptor returns null
        // from refreshTokens for /auth/ paths — the critical invariant is that NO
        // recursive refresh attempt is made (fakeApi.callCount stays at 0). Ktor's
        // Auth plugin may still issue one extra retry of the original request when
        // refreshTokens returns null; that is an implementation detail we don't
        // pin here. What matters is the absence of recursion.
        assertEquals(HttpStatusCode.Unauthorized, response.status)
        assertEquals(0, fakeApi.callCount)
    }

    /**
     * UPG-001-048 — On 401 `AUTH_TOKEN_REUSE` returned from `/auth/refresh`, the
     * interceptor must clear the session, the master-key store, and emit
     * [SessionEvent.TokenReuse] so the UI can render the security-specific
     * banner before routing the user to login. DEV-002 closure.
     */
    @Test
    fun `refresh failure with token reuse clears state and emits TokenReuse`() = runTest {
        val scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler))
        runRefreshFailureScenario(
            scope = scope,
            error = AuthError.TokenReuse,
            expected = SessionEvent.TokenReuse,
        )
    }

    /**
     * UPG-001-049 — On 401 `AUTH_INACTIVITY_EXPIRED`, same clear path + emits
     * [SessionEvent.InactivityExpired] (gentle "session expired due to
     * inactivity" copy).
     */
    @Test
    fun `refresh failure with inactivity expired clears state and emits InactivityExpired`() = runTest {
        val scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler))
        runRefreshFailureScenario(
            scope = scope,
            error = AuthError.InactivityExpired,
            expected = SessionEvent.InactivityExpired,
        )
    }

    /**
     * UPG-001-050 — On 401 `AUTH_TOKEN_EXPIRED`, same clear path + emits
     * [SessionEvent.TokenExpired] (neutral "please sign in again" copy).
     */
    @Test
    fun `refresh failure with token expired clears state and emits TokenExpired`() = runTest {
        val scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler))
        runRefreshFailureScenario(
            scope = scope,
            error = AuthError.TokenExpired,
            expected = SessionEvent.TokenExpired,
        )
    }

    /**
     * Drives the interceptor's `/auth/refresh` failure path with a typed
     * [AuthError] and asserts the resulting [SessionEvent] + the side-effects on
     * SecureTokenStorage + MasterKeyStore. Subscribes to the bus BEFORE the
     * request so the (replay = 0, buffer = 1) emission is observed.
     */
    private suspend fun runRefreshFailureScenario(
        scope: CoroutineScope,
        error: DataError,
        expected: SessionEvent,
    ) {
        val (storage, sessionManager) = buildSessionManager(
            initialAccess = "stale-access",
            initialRefresh = "stale-refresh",
            scope = scope,
        )
        val fakeApi = FakeRefreshService(nextResult = Result.Failure(error))
        val sessionEventBus = SessionEventBus()
        val masterKeyStore = FakeMasterKeyStore()

        // Subscribe before triggering the refresh — extraBufferCapacity = 1
        // means a not-yet-subscribed collector misses the emission entirely.
        val received = mutableListOf<SessionEvent>()
        val collectorJob = scope.launch {
            sessionEventBus.events.collect { received.add(it) }
        }

        val client = clientWithInterceptor(
            sessionManager = sessionManager,
            apiProvider = { fakeApi },
            engine = MockEngine { _ ->
                respond(
                    content = """{"error":"expired"}""",
                    status = HttpStatusCode.Unauthorized,
                    headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                )
            },
            sessionEventBus = sessionEventBus,
            masterKeyStore = masterKeyStore,
        )

        val response: HttpResponse = client.get("https://example.com/api/v1/files")

        assertEquals(HttpStatusCode.Unauthorized, response.status)
        assertEquals(1, fakeApi.callCount)
        // Session tokens cleared on refresh failure → UI routes to login.
        assertNull(storage.accessToken)
        assertNull(storage.refreshToken)
        // Master-key store cleared so the biometric-wrapped key cannot be used
        // to silently continue the session under the new token. UPG-001-024..026.
        assertEquals(1, masterKeyStore.clearCallCount)
        // R5.2b / ADR-011 — Worker slot also wiped synchronously so background
        // uploads cannot continue under a now-orphaned master key.
        assertEquals(1, masterKeyStore.clearWorkerKeyCallCount)
        // Exactly one event emitted, of the expected variant.
        assertEquals(1, received.size, "expected one SessionEvent, got $received")
        assertEquals(expected, received.first())

        collectorJob.cancel()
    }

    // region test helpers

    private fun buildSessionManager(
        initialAccess: String?,
        initialRefresh: String?,
        scope: CoroutineScope,
    ): Pair<FakeSecureTokenStorage, SessionManagerImpl> {
        val storage = FakeSecureTokenStorage().apply {
            if (initialAccess != null && initialRefresh != null) {
                seed(initialAccess, initialRefresh, "user-1")
            }
        }
        val sessionManager = SessionManagerImpl(
            secureTokenStorage = storage,
            masterKeyVault = FakeMasterKeyVault(),
            applicationScope = scope,
        )
        return storage to sessionManager
    }

    private fun clientWithInterceptor(
        sessionManager: SessionManagerImpl,
        apiProvider: () -> AuthApiService,
        engine: MockEngine,
        sessionEventBus: SessionEventBus = SessionEventBus(),
        masterKeyStore: FakeMasterKeyStore = FakeMasterKeyStore(),
    ): HttpClient = HttpClient(engine) {
        install(ContentNegotiation) {
            json(Json { ignoreUnknownKeys = true })
        }
        installTokenInterceptor(
            sessionManager = sessionManager,
            sessionEventBus = sessionEventBus,
            masterKeyStore = masterKeyStore,
            authApiServiceProvider = apiProvider,
            // R5.2c: tests in this file never trigger the clear-paths that
            // call cancelAllUploads(); fail loudly if a future change does.
            uploadRepositoryProvider = {
                error("UploadRepository must not be resolved by TokenInterceptorTest")
            },
        )
    }

    /**
     * Subclass of [AuthApiService] that overrides only [refreshToken]. The unused
     * constructor args (HttpClient, dispatchers) are supplied as dummies.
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

    /** Tracks every request that the MockEngine handler processes. */
    private class RequestTracker {
        private val requests = mutableListOf<RecordedRequest>()

        fun record(request: HttpRequestData) {
            requests.add(
                RecordedRequest(
                    url = request.url.toString(),
                    authorization = request.headers[HttpHeaders.Authorization],
                ),
            )
        }

        fun requestsTo(url: String): Int = requests.count { it.url == url }

        fun lastAuthTokenFor(url: String): String? {
            val entry = requests.lastOrNull { it.url == url } ?: return null
            val auth = entry.authorization ?: return null
            return if (auth.startsWith("Bearer ")) auth.removePrefix("Bearer ") else null
        }
    }

    private data class RecordedRequest(
        val url: String,
        val authorization: String?,
    )

    // endregion test helpers
}
