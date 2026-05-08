package com.plcoding.foldio.auth.data

import com.plcoding.foldio.auth.domain.AuthInfo
import com.plcoding.foldio.auth.test.FakeMasterKeyVault
import com.plcoding.foldio.auth.test.FakeSecureTokenStorage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Unit tests for [SessionManagerImpl].
 *
 * The class is a thin wrapper that:
 *   - Hydrates `currentToken` from storage on init
 *   - Serializes `setSession` / `clearSession` writes with a mutex
 *   - Caches the in-memory access token so the interceptor doesn't hit disk on every
 *     request
 *
 * These tests pin those behaviors.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SessionManagerImplTest {

    @Test
    fun `init hydrates currentToken from storage when storage has tokens`() = runTest {
        val storage = FakeSecureTokenStorage().apply {
            seed(
                accessToken = "stored-access",
                refreshToken = "stored-refresh",
                userId = "stored-user",
            )
        }
        val scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler))

        val sessionManager = SessionManagerImpl(
            secureTokenStorage = storage,
            masterKeyVault = FakeMasterKeyVault(),
            applicationScope = scope,
        )

        // Under UnconfinedTestDispatcher the init-block launch runs to completion
        // synchronously inside the constructor.
        assertEquals("stored-access", sessionManager.currentToken.value)
        assertTrue(sessionManager.isLoggedIn.value)
    }

    @Test
    fun `init does not hydrate when storage is empty`() = runTest {
        val storage = FakeSecureTokenStorage() // no seed
        val scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler))

        val sessionManager = SessionManagerImpl(
            secureTokenStorage = storage,
            masterKeyVault = FakeMasterKeyVault(),
            applicationScope = scope,
        )

        assertNull(sessionManager.currentToken.value)
        assertFalse(sessionManager.isLoggedIn.value)
    }

    @Test
    fun `setSession writes storage and flips currentToken`() = runTest {
        val storage = FakeSecureTokenStorage()
        val scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler))
        val sessionManager = SessionManagerImpl(storage, FakeMasterKeyVault(), scope)

        sessionManager.setSession(
            AuthInfo(
                accessToken = "new-access",
                refreshToken = "new-refresh",
                userId = "new-user",
            ),
        )

        assertEquals("new-access", storage.accessToken)
        assertEquals("new-refresh", storage.refreshToken)
        assertEquals("new-user", storage.userId)
        assertEquals("new-access", sessionManager.currentToken.value)
        assertTrue(sessionManager.isLoggedIn.value)
        assertEquals(1, storage.saveTokensCallCount)
    }

    @Test
    fun `clearSession wipes storage and flips currentToken to null`() = runTest {
        val storage = FakeSecureTokenStorage().apply {
            seed("a", "r", "u")
        }
        val scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler))
        val sessionManager = SessionManagerImpl(storage, FakeMasterKeyVault(), scope)

        sessionManager.clearSession()

        assertNull(storage.accessToken)
        assertNull(storage.refreshToken)
        assertNull(storage.userId)
        assertNull(sessionManager.currentToken.value)
        assertFalse(sessionManager.isLoggedIn.value)
        assertEquals(1, storage.clearTokensCallCount)
    }

    @Test
    fun `getAccessToken returns cached in-memory token when present`() = runTest {
        val storage = FakeSecureTokenStorage().apply {
            seed("stored-access", "stored-refresh", "stored-user")
        }
        val scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler))
        val sessionManager = SessionManagerImpl(storage, FakeMasterKeyVault(), scope)

        // Hydration has populated currentToken -> this call should not re-decrypt.
        // We cannot assert "zero storage reads" easily here, but we verify the right
        // value is returned.
        val token = sessionManager.getAccessToken()

        assertEquals("stored-access", token)
    }

    @Test
    fun `getAccessToken falls back to storage when in-memory cache is null`() = runTest {
        val storage = FakeSecureTokenStorage()
        val scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler))
        val sessionManager = SessionManagerImpl(storage, FakeMasterKeyVault(), scope)

        // Nothing in currentToken yet — seed storage AFTER construction to simulate
        // a race where the init-block coroutine hasn't read the token yet.
        storage.seed("late-access", "late-refresh", "late-user")

        val token = sessionManager.getAccessToken()

        assertEquals("late-access", token)
        // The getter should have populated the cache as a side effect.
        assertEquals("late-access", sessionManager.currentToken.value)
    }

    @Test
    fun `getRefreshToken reads directly from storage`() = runTest {
        val storage = FakeSecureTokenStorage().apply {
            seed("a", "the-refresh", "u")
        }
        val scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler))
        val sessionManager = SessionManagerImpl(storage, FakeMasterKeyVault(), scope)

        val refresh = sessionManager.getRefreshToken()

        assertEquals("the-refresh", refresh)
    }

    @Test
    fun `getUserId reads directly from storage`() = runTest {
        val storage = FakeSecureTokenStorage().apply {
            seed("a", "r", "the-user")
        }
        val scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler))
        val sessionManager = SessionManagerImpl(storage, FakeMasterKeyVault(), scope)

        val userId = sessionManager.getUserId()

        assertEquals("the-user", userId)
    }

    @Test
    fun `concurrent setSession and clearSession are serialized by mutex`() = runTest {
        // This is a coarse mutex test: we fire setSession + clearSession concurrently
        // and assert that the final state matches ONE of them atomically (not a
        // half-written mix). The test proves the mutex prevents interleaved writes to
        // storage, not strict ordering.
        val storage = FakeSecureTokenStorage()
        val scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler))
        val sessionManager = SessionManagerImpl(storage, FakeMasterKeyVault(), scope)

        val authInfo = AuthInfo(
            accessToken = "a1",
            refreshToken = "r1",
            userId = "u1",
        )

        val jobs = listOf(
            async { sessionManager.setSession(authInfo) },
            async { sessionManager.clearSession() },
        )
        jobs.awaitAll()

        // Either setSession won (all three fields present + token flow == "a1") or
        // clearSession won (all three fields null + token flow == null). The key
        // invariant is that storage and currentToken agree on which operation was
        // last — there is no half-written state.
        val tokenInFlow = sessionManager.currentToken.value
        if (tokenInFlow == "a1") {
            assertEquals("a1", storage.accessToken)
            assertEquals("r1", storage.refreshToken)
            assertEquals("u1", storage.userId)
            assertTrue(sessionManager.isLoggedIn.value)
        } else {
            assertNull(tokenInFlow)
            assertNull(storage.accessToken)
            assertNull(storage.refreshToken)
            assertNull(storage.userId)
            assertFalse(sessionManager.isLoggedIn.value)
        }
    }
}
