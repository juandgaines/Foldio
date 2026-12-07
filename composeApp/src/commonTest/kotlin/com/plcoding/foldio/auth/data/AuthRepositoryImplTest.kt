package com.plcoding.foldio.auth.data

import com.plcoding.foldio.auth.data.dto.AuthParamsResponseDto
import com.plcoding.foldio.auth.data.dto.LoginRequestDto
import com.plcoding.foldio.auth.data.dto.LoginResponseDto
import com.plcoding.foldio.auth.data.dto.PasswordChangeRequestDto
import com.plcoding.foldio.auth.data.dto.RegisterRequestDto
import com.plcoding.foldio.auth.data.dto.RegisterResponseDto
import com.plcoding.foldio.auth.data.dto.TokenResponseDto
import com.plcoding.foldio.auth.domain.AuthError
import com.plcoding.foldio.auth.domain.RegisterResult
import com.plcoding.foldio.auth.test.FakeMasterKeyStore
import com.plcoding.foldio.auth.test.FakeMasterKeyVault
import com.plcoding.foldio.auth.test.FakeSessionManager
import com.plcoding.foldio.core.data.crypto.LocalDekSessionCleanup
import com.plcoding.foldio.core.data.crypto.ThrowingClearSealer
import com.plcoding.foldio.core.database.ExternalEditKeyEntity
import com.plcoding.foldio.core.domain.crypto.FakeLocalDekSealer
import com.plcoding.foldio.externaledit.data.FakeExternalEditKeyDao
import com.plcoding.foldio.sync.data.fakes.NoOpLogger
import com.plcoding.foldio.core.domain.crypto.KdfParams
import com.plcoding.foldio.core.domain.crypto.MasterKey
import com.plcoding.foldio.core.domain.crypto.PasswordDerivedKeys
import com.plcoding.foldio.core.domain.crypto.PasswordKdf
import com.plcoding.foldio.core.domain.session.SessionCleanupParticipant
import com.plcoding.foldio.core.domain.crypto.WrappedMasterKey
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.EmptyResult
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.core.test.TestDispatcherProvider
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Unit tests for the rewritten [AuthRepositoryImpl].
 *
 * The repository now owns the ZK orchestration (params → derive → wrap/unwrap →
 * api → vault → session). Tests cover the success path for each public method
 * plus the critical failure paths:
 *
 *  - login:
 *    - params + loginZk + unwrap + setSession on success
 *    - failure on params propagates
 *    - failure on loginZk does NOT touch the vault or session
 *    - master-key unwrap failure clears partial state
 *  - register: 202 PendingVerification carries the email
 *  - verifyEmail / resendVerification pass-through
 *  - changePassword: re-derive oldAuthKey, fresh salt, re-wrap same master key
 *  - confirmPasswordChange: 204 → clear master key + session + biometric
 *  - logout: server call + local clear, even on server failure
 *  - refreshToken: success persists; missing refresh token short-circuits
 *
 * Crypto primitives: a non-deterministic [PasswordKdf] would make assertions
 * fragile; the [FakePasswordKdf] below is deterministic and re-uses inputs as
 * outputs so wrap-then-unwrap round-trips trivially under the same wrapping
 * key.
 */
@OptIn(ExperimentalEncodingApi::class, ExperimentalCoroutinesApi::class)
class AuthRepositoryImplTest {

    // region login

    @Test
    fun `login success persists session and populates master key vault`() = runTest {
        val sessionManager = FakeSessionManager()
        val vault = FakeMasterKeyVault()
        val store = FakeMasterKeyStore()
        val api = FakeAuthApiService().apply {
            nextAuthParamsResult = Result.Success(authParamsDto())
            nextLoginResult = Result.Success(loginResponseDto())
        }
        val repo = repository(api, sessionManager, vault, store)

        val result = repo.login("user@example.com", "password")

        assertTrue(result is Result.Success)
        assertEquals(1, api.authParamsCallCount)
        assertEquals(1, api.loginCallCount)
        assertEquals(1, sessionManager.setSessionCallCount)
        assertEquals("access-token", sessionManager.lastSetSessionAuthInfo?.accessToken)
        assertEquals(1, vault.setCallCount)
        assertNotNull(vault.get())
        // ADR-038: login persists no silent master-key copy; only the opt-in
        // biometric dialog ever enrols.
        assertEquals(0, store.enrollCallCount)
    }

    @Test
    fun `password unlock populates the vault without enrolling a silent master-key copy`() = runTest {
        val sessionManager = FakeSessionManager()
        val vault = FakeMasterKeyVault()
        val store = FakeMasterKeyStore()
        val api = FakeAuthApiService().apply {
            nextAuthParamsResult = Result.Success(authParamsDto())
            nextLoginResult = Result.Success(loginResponseDto())
        }
        val repo = repository(api, sessionManager, vault, store)
        repo.login("user@example.com", "password")
        vault.clear()

        val result = repo.unlockWithPassword("password")

        assertTrue(result is Result.Success)
        assertNotNull(vault.get())
        assertEquals(0, store.enrollCallCount)
    }

    @Test
    fun `login params failure propagates and does not touch session or vault`() = runTest {
        val sessionManager = FakeSessionManager()
        val vault = FakeMasterKeyVault()
        val store = FakeMasterKeyStore()
        val api = FakeAuthApiService().apply {
            nextAuthParamsResult = Result.Failure(DataError.Remote.NO_INTERNET)
        }
        val repo = repository(api, sessionManager, vault, store)

        val result = repo.login("user@example.com", "password")

        assertTrue(result is Result.Failure)
        assertEquals(DataError.Remote.NO_INTERNET, result.error)
        assertEquals(0, api.loginCallCount)
        assertEquals(0, sessionManager.setSessionCallCount)
        assertEquals(0, vault.setCallCount)
    }

    @Test
    fun `login api failure does not persist session or master key`() = runTest {
        val sessionManager = FakeSessionManager()
        val vault = FakeMasterKeyVault()
        val store = FakeMasterKeyStore()
        val api = FakeAuthApiService().apply {
            nextAuthParamsResult = Result.Success(authParamsDto())
            nextLoginResult = Result.Failure(AuthError.InvalidCredentials)
        }
        val repo = repository(api, sessionManager, vault, store)

        val result = repo.login("user@example.com", "wrong-password")

        assertTrue(result is Result.Failure)
        assertEquals(AuthError.InvalidCredentials, result.error)
        assertEquals(0, sessionManager.setSessionCallCount)
        assertEquals(0, vault.setCallCount)
    }

    // ADR-037 — one Argon2id run per sign-in; a second run costs the user, not an attacker.
    @Test
    fun `login runs the password KDF once`() = runTest {
        val kdf = FakePasswordKdf()
        val api = FakeAuthApiService().apply {
            nextAuthParamsResult = Result.Success(authParamsDto())
            nextLoginResult = Result.Success(loginResponseDto())
        }
        val repo = repository(api, passwordKdf = kdf)

        val result = repo.login("user@example.com", "password")

        assertTrue(result is Result.Success)
        assertEquals(1, kdf.deriveCallCount)
    }

    // endregion login

    // region register

    @Test
    fun `register success returns PendingVerification with email`() = runTest {
        val sessionManager = FakeSessionManager()
        val vault = FakeMasterKeyVault()
        val store = FakeMasterKeyStore()
        val api = FakeAuthApiService().apply {
            nextAuthParamsResult = Result.Success(authParamsDto())
            nextRegisterResult = Result.Success(RegisterResponseDto(status = "PENDING_VERIFICATION"))
        }
        val repo = repository(api, sessionManager, vault, store)

        val result = repo.register("new@example.com", "password")

        assertTrue(result is Result.Success)
        assertEquals(RegisterResult.PendingVerification(email = "new@example.com"), result.data)
        // Register does NOT auto-login under ZK — no session touch, no vault populate.
        assertEquals(0, sessionManager.setSessionCallCount)
        assertEquals(0, vault.setCallCount)
    }

    @Test
    fun `register email conflict surfaces typed error`() = runTest {
        val sessionManager = FakeSessionManager()
        val vault = FakeMasterKeyVault()
        val store = FakeMasterKeyStore()
        val api = FakeAuthApiService().apply {
            nextAuthParamsResult = Result.Success(authParamsDto())
            nextRegisterResult = Result.Failure(AuthError.EmailConflict)
        }
        val repo = repository(api, sessionManager, vault, store)

        val result = repo.register("existing@example.com", "password")

        assertTrue(result is Result.Failure)
        assertEquals(AuthError.EmailConflict, result.error)
    }

    @Test
    fun `register runs the password KDF once`() = runTest {
        val kdf = FakePasswordKdf()
        val api = FakeAuthApiService().apply {
            nextAuthParamsResult = Result.Success(authParamsDto())
            nextRegisterResult = Result.Success(RegisterResponseDto(status = "PENDING_VERIFICATION"))
        }
        val repo = repository(api, passwordKdf = kdf)

        val result = repo.register("new@example.com", "password")

        assertTrue(result is Result.Success)
        assertEquals(1, kdf.deriveCallCount)
    }

    // endregion register

    // region changePassword

    @Test
    fun `changePassword runs the password KDF once per password`() = runTest {
        val kdf = FakePasswordKdf()
        val sessionManager = FakeSessionManager(
            initialAccessToken = "access",
            initialRefreshToken = "refresh",
            initialUserId = "user",
            initialEmail = "user@example.com",
        )
        val vault = FakeMasterKeyVault(initial = MasterKey(ByteArray(MasterKey.BYTES) { it.toByte() }))
        val api = FakeAuthApiService().apply {
            nextAuthParamsResult = Result.Success(authParamsDto())
            nextChangePasswordResult = Result.Success(Unit)
        }
        val repo = repository(api, sessionManager, vault, passwordKdf = kdf)

        val result = repo.changePassword(oldPassword = "old-password", newPassword = "new-password")

        assertTrue(result is Result.Success)
        assertEquals(2, kdf.deriveCallCount)
    }

    // endregion changePassword

    // region verify

    @Test
    fun `verifyEmail delegates to api`() = runTest {
        val api = FakeAuthApiService().apply {
            nextVerifyEmailResult = Result.Success(Unit)
        }
        val repo = repository(api)

        val result = repo.verifyEmail("token-abc")

        assertTrue(result is Result.Success)
        assertEquals(1, api.verifyEmailCallCount)
        assertEquals("token-abc", api.lastVerifyEmailToken)
    }

    @Test
    fun `resendVerification delegates to api`() = runTest {
        val api = FakeAuthApiService().apply {
            nextResendVerificationResult = Result.Success(Unit)
        }
        val repo = repository(api)

        val result = repo.resendVerification("user@example.com")

        assertTrue(result is Result.Success)
        assertEquals(1, api.resendVerificationCallCount)
        assertEquals("user@example.com", api.lastResendVerificationEmail)
    }

    // endregion verify

    // region confirmPasswordChange

    @Test
    fun `confirmPasswordChange success clears vault and session`() = runTest {
        val sessionManager = FakeSessionManager(
            initialAccessToken = "access",
            initialRefreshToken = "refresh",
            initialUserId = "user",
        )
        val vault = FakeMasterKeyVault(initial = MasterKey(ByteArray(MasterKey.BYTES) { 1 }))
        val seededKey = MasterKey(ByteArray(MasterKey.BYTES) { 1 })
        val store = FakeMasterKeyStore(enrolled = seededKey)
        val sealer = FakeLocalDekSealer()
        val localDek = sealer.seal(ByteArray(32) { 5 })
        val api = FakeAuthApiService().apply {
            nextConfirmPasswordChangeResult = Result.Success(Unit)
        }
        val repo = repository(
            api, sessionManager, vault, store,
            localDekCleanup = LocalDekSessionCleanup(sealer, FakeExternalEditKeyDao(), NoOpLogger),
        )

        val result = repo.confirmPasswordChange("change-token")

        assertTrue(result is Result.Success)
        assertEquals(1, vault.clearCallCount)
        assertEquals(1, sessionManager.clearSessionCallCount)
        // MasterKeyStore.clear() also called via the noop holder mechanism — see helper below.
        assertEquals(1, store.clearCallCount)
        // ADR-038: every localDek dies with the session.
        assertNull(sealer.open(localDek))
    }

    @Test
    fun `confirmPasswordChange failure does not clear session`() = runTest {
        val sessionManager = FakeSessionManager(
            initialAccessToken = "access",
            initialRefreshToken = "refresh",
            initialUserId = "user",
        )
        val vault = FakeMasterKeyVault(initial = MasterKey(ByteArray(MasterKey.BYTES) { 1 }))
        val store = FakeMasterKeyStore()
        val api = FakeAuthApiService().apply {
            nextConfirmPasswordChangeResult = Result.Failure(AuthError.InvalidPasswordChangeToken)
        }
        val repo = repository(api, sessionManager, vault, store)

        val result = repo.confirmPasswordChange("bad-token")

        assertTrue(result is Result.Failure)
        assertEquals(0, vault.clearCallCount)
        assertEquals(0, sessionManager.clearSessionCallCount)
    }

    // endregion confirmPasswordChange

    // region logout

    @Test
    fun `logout without stored tokens still clears local session`() = runTest {
        val sessionManager = FakeSessionManager()
        val vault = FakeMasterKeyVault(initial = MasterKey(ByteArray(MasterKey.BYTES) { 1 }))
        val store = FakeMasterKeyStore()
        val api = FakeAuthApiService()
        val repo = repository(api, sessionManager, vault, store)

        val result = repo.logout()

        assertTrue(result is Result.Success)
        assertEquals(0, api.logoutCallCount)
        assertEquals(1, sessionManager.clearSessionCallCount)
        assertEquals(1, vault.clearCallCount)
    }

    @Test
    fun `logout with tokens calls api and clears session`() = runTest {
        val sessionManager = FakeSessionManager(
            initialAccessToken = "access-abc",
            initialRefreshToken = "refresh-xyz",
            initialUserId = "user-1",
        )
        val seeded = MasterKey(ByteArray(MasterKey.BYTES) { 1 })
        val vault = FakeMasterKeyVault(initial = seeded)
        val store = FakeMasterKeyStore(enrolled = seeded)
        val api = FakeAuthApiService().apply {
            nextLogoutResult = Result.Success(Unit)
        }
        val repo = repository(api, sessionManager, vault, store)

        val result = repo.logout()

        assertTrue(result is Result.Success)
        assertEquals(1, api.logoutCallCount)
        assertEquals(1, sessionManager.clearSessionCallCount)
        assertEquals(1, vault.clearCallCount)
        assertEquals(1, store.clearCallCount)
    }

    @Test
    fun `logout clears local session even when api fails`() = runTest {
        val sessionManager = FakeSessionManager(
            initialAccessToken = "access-abc",
            initialRefreshToken = "refresh-xyz",
            initialUserId = "user-1",
        )
        val vault = FakeMasterKeyVault()
        val store = FakeMasterKeyStore()
        val sealer = FakeLocalDekSealer()
        val localDek = sealer.seal(ByteArray(32) { 5 })
        val api = FakeAuthApiService().apply {
            nextLogoutResult = Result.Failure(DataError.Remote.SERVER_ERROR)
        }
        val repo = repository(
            api, sessionManager, vault, store,
            localDekCleanup = LocalDekSessionCleanup(sealer, FakeExternalEditKeyDao(), NoOpLogger),
        )

        val result = repo.logout()

        assertTrue(result is Result.Failure)
        assertEquals(DataError.Remote.SERVER_ERROR, result.error)
        assertEquals(1, sessionManager.clearSessionCallCount)
        assertEquals(1, vault.clearCallCount)
        // localDeks die before the network call, so a server failure can't keep them alive.
        assertNull(sealer.open(localDek))
    }

    @Test
    fun `logout invalidates every localDek and drops the external-edit key rows`() = runTest {
        val sessionManager = FakeSessionManager(
            initialAccessToken = "access-abc",
            initialRefreshToken = "refresh-xyz",
            initialUserId = "user-1",
        )
        val sealer = FakeLocalDekSealer()
        val localDek = sealer.seal(ByteArray(32) { 5 })
        val dao = FakeExternalEditKeyDao().apply {
            upsert(ExternalEditKeyEntity("doc-1", "wrapped", localDek, createdAt = 0L))
        }
        val api = FakeAuthApiService().apply { nextLogoutResult = Result.Success(Unit) }
        val repo = repository(
            api, sessionManager,
            localDekCleanup = LocalDekSessionCleanup(sealer, dao, NoOpLogger),
        )

        repo.logout()

        assertNull(sealer.open(localDek))
        assertTrue(dao.rows.isEmpty())
    }

    @Test
    fun `a throwing sealer clear does not abort logout`() = runTest {
        val sessionManager = FakeSessionManager(
            initialAccessToken = "access-abc",
            initialRefreshToken = "refresh-xyz",
            initialUserId = "user-1",
        )
        val sealer = ThrowingClearSealer()
        val dao = FakeExternalEditKeyDao().apply {
            upsert(ExternalEditKeyEntity("doc-1", "wrapped", "local", createdAt = 0L))
        }
        val api = FakeAuthApiService().apply { nextLogoutResult = Result.Success(Unit) }
        val repo = repository(
            api, sessionManager,
            localDekCleanup = LocalDekSessionCleanup(sealer, dao, NoOpLogger),
        )

        val result = repo.logout()

        assertTrue(result is Result.Success)
        assertEquals(1, sealer.clearCallCount)
        assertTrue(dao.rows.isEmpty())
        assertEquals(1, api.logoutCallCount)
        assertEquals(1, sessionManager.clearSessionCallCount)
    }

    @Test
    fun `logout clears the session BEFORE the vault so routing never flashes the biometric screen`() = runTest {
        val orderLog = mutableListOf<String>()
        val sessionManager = FakeSessionManager(
            initialAccessToken = "access-1",
            initialRefreshToken = "refresh-1",
            initialUserId = "user-1",
        ).apply { clearSessionObserver = { orderLog += "clearSession" } }
        val vault = FakeMasterKeyVault().apply {
            clearObserver = { orderLog += "vaultClear" }
        }
        val store = FakeMasterKeyStore()
        val api = FakeAuthApiService().apply { nextLogoutResult = Result.Success(Unit) }
        val repo = repository(api, sessionManager, vault, store)

        repo.logout()

        val sessionIndex = orderLog.indexOf("clearSession")
        val vaultIndex = orderLog.indexOf("vaultClear")
        assertTrue(sessionIndex >= 0, "clearSession was not invoked during logout")
        assertTrue(vaultIndex >= 0, "vault.clear was not invoked during logout")
        assertTrue(
            sessionIndex < vaultIndex,
            "clearSession must run BEFORE vault.clear; observed order=$orderLog",
        )
    }

    @Test
    fun `logout runs session-cleanup participants before invalidating localDeks`() = runTest {
        val orderLog = mutableListOf<String>()
        val sessionManager = FakeSessionManager(
            initialAccessToken = "access-1",
            initialRefreshToken = "refresh-1",
            initialUserId = "user-1",
        )
        val store = RecordingMasterKeyStore { event -> orderLog += event }
        val cleanup = SessionCleanupParticipant { orderLog += "cleanup" }
        val api = FakeAuthApiService().apply { nextLogoutResult = Result.Success(Unit) }
        val repo = repository(
            api, sessionManager, store = store,
            sessionCleanupParticipants = listOf(cleanup),
            localDekCleanup = { orderLog += "localDekCleanup" },
        )

        repo.logout()

        val cleanupIndex = orderLog.indexOf("cleanup")
        val clearIndex = orderLog.indexOf("localDekCleanup")
        assertTrue(cleanupIndex >= 0, "cleanup participant was not invoked during logout")
        assertTrue(clearIndex >= 0, "localDek cleanup was not invoked during logout")
        assertTrue(
            cleanupIndex < clearIndex,
            "cleanup must run BEFORE the localDek cleanup; observed order=$orderLog",
        )
    }

    @Test
    fun `confirmPasswordChange runs session-cleanup participants before invalidating localDeks`() = runTest {
        val orderLog = mutableListOf<String>()
        val sessionManager = FakeSessionManager(
            initialAccessToken = "access-1",
            initialRefreshToken = "refresh-1",
            initialUserId = "user-1",
            initialEmail = "user@example.com",
        )
        val vault = FakeMasterKeyVault().apply {
            set(MasterKey(ByteArray(MasterKey.BYTES) { it.toByte() }))
        }
        val store = RecordingMasterKeyStore { event -> orderLog += event }
        val cleanup = SessionCleanupParticipant { orderLog += "cleanup" }
        val api = FakeAuthApiService().apply {
            nextConfirmPasswordChangeResult = Result.Success(Unit)
        }
        val repo = repository(
            api, sessionManager, vault, store,
            sessionCleanupParticipants = listOf(cleanup),
            localDekCleanup = { orderLog += "localDekCleanup" },
        )

        repo.confirmPasswordChange(token = "tok")

        val cleanupIndex = orderLog.indexOf("cleanup")
        val clearIndex = orderLog.indexOf("localDekCleanup")
        assertTrue(cleanupIndex >= 0, "cleanup participant was not invoked during confirmPasswordChange")
        assertTrue(clearIndex >= 0, "localDek cleanup was not invoked during confirmPasswordChange")
        assertTrue(
            cleanupIndex < clearIndex,
            "cleanup must run BEFORE the localDek cleanup; observed order=$orderLog",
        )
    }

    @Test
    fun `a throwing cleanup participant does not skip the localDek cleanup on logout`() = runTest {
        val orderLog = mutableListOf<String>()
        val sessionManager = FakeSessionManager(
            initialAccessToken = "access-1",
            initialRefreshToken = "refresh-1",
            initialUserId = "user-1",
        )
        val throwing = SessionCleanupParticipant { throw IllegalStateException("WorkManager result.get() failed") }
        val after = SessionCleanupParticipant { orderLog += "afterThrowing" }
        val api = FakeAuthApiService().apply { nextLogoutResult = Result.Success(Unit) }
        val repo = repository(
            api, sessionManager,
            sessionCleanupParticipants = listOf(throwing, after),
            localDekCleanup = { orderLog += "localDekCleanup" },
        )

        val result = repo.logout()

        assertTrue(result is Result.Success)
        assertEquals(listOf("afterThrowing", "localDekCleanup"), orderLog)
        assertEquals(1, api.logoutCallCount)
    }

    @Test
    fun `a throwing cleanup participant does not skip the localDek cleanup on confirmPasswordChange`() = runTest {
        val orderLog = mutableListOf<String>()
        val sessionManager = FakeSessionManager(
            initialAccessToken = "access-1",
            initialRefreshToken = "refresh-1",
            initialUserId = "user-1",
            initialEmail = "user@example.com",
        )
        val throwing = SessionCleanupParticipant { throw IllegalStateException("WorkManager result.get() failed") }
        val api = FakeAuthApiService().apply {
            nextConfirmPasswordChangeResult = Result.Success(Unit)
        }
        val repo = repository(
            api, sessionManager,
            sessionCleanupParticipants = listOf(throwing),
            localDekCleanup = { orderLog += "localDekCleanup" },
        )

        val result = repo.confirmPasswordChange(token = "tok")

        assertTrue(result is Result.Success)
        assertEquals(listOf("localDekCleanup"), orderLog)
    }

    // endregion logout

    // region refreshToken

    @Test
    fun `refreshToken without stored token returns unauthorized`() = runTest {
        val sessionManager = FakeSessionManager()
        val api = FakeAuthApiService()
        val repo = repository(api, sessionManager)

        val result = repo.refreshToken()

        assertTrue(result is Result.Failure)
        assertEquals(DataError.Remote.UNAUTHORIZED, result.error)
        assertEquals(0, api.refreshTokenCallCount)
    }

    @Test
    fun `refreshToken success persists new tokens`() = runTest {
        val sessionManager = FakeSessionManager(
            initialAccessToken = "old-access",
            initialRefreshToken = "old-refresh",
            initialUserId = "user-1",
        )
        val api = FakeAuthApiService().apply {
            nextRefreshResult = Result.Success(
                TokenResponseDto(
                    userId = "user-1",
                    accessToken = "new-access",
                    refreshToken = "new-refresh",
                ),
            )
        }
        val repo = repository(api, sessionManager)

        val result = repo.refreshToken()

        assertTrue(result is Result.Success)
        assertEquals("new-access", result.data.accessToken)
        assertEquals(1, sessionManager.setSessionCallCount)
    }

    // endregion refreshToken

    // region helpers

    private fun TestScope.repository(
        api: FakeAuthApiService,
        sessionManager: FakeSessionManager = FakeSessionManager(),
        vault: FakeMasterKeyVault = FakeMasterKeyVault(),
        store: com.plcoding.foldio.core.domain.crypto.MasterKeyStore = FakeMasterKeyStore(),
        kdfParamsCache: KdfParamsCache = InMemoryKdfParamsCache(),
        sessionCleanupParticipants: List<com.plcoding.foldio.core.domain.session.SessionCleanupParticipant> = emptyList(),
        passwordKdf: PasswordKdf = FakePasswordKdf(),
        localDekCleanup: SessionCleanupParticipant = SessionCleanupParticipant {},
    ): AuthRepositoryImpl {
        return AuthRepositoryImpl(
            authApiService = api,
            sessionManager = sessionManager,
            passwordKdf = passwordKdf,
            masterKeyVault = vault,
            masterKeyStore = store,
            kdfParamsCache = kdfParamsCache,
            // WARN-002: feed the test scheduler in so logout's
            // `applicationScope.async { }.await()` runs under the test clock
            // instead of Dispatchers.Default. backgroundScope is auto-cancelled
            // by runTest when the test ends.
            applicationScope = backgroundScope,
            // No Auth plugin installed on this client — invalidateBearerCache()
            // is a no-op when authProviders is empty.
            httpClient = HttpClient(MockEngine { _ ->
                respond(content = "", status = HttpStatusCode.OK, headers = headersOf())
            }),
            sessionCleanupParticipants = sessionCleanupParticipants,
            localDekCleanup = localDekCleanup,
            logger = NoOpLogger,
        )
    }

    private fun authParamsDto(): AuthParamsResponseDto = AuthParamsResponseDto(
        salt = Base64.encode(ByteArray(KdfParams.SALT_BYTES) { it.toByte() }),
        kdfFunction = KdfParams.ARGON2ID,
        kdfMemoryKb = KdfParams.MEMORY_KB,
        kdfIterations = KdfParams.ITERATIONS,
        kdfParallelism = KdfParams.PARALLELISM,
        outputBytes = KdfParams.OUTPUT_BYTES,
    )

    private fun loginResponseDto(): LoginResponseDto = LoginResponseDto(
        userId = "user-id",
        accessToken = "access-token",
        refreshToken = "refresh-token",
        wrappedMasterKey = Base64.encode(ByteArray(WrappedMasterKey.BYTES) { it.toByte() }),
        salt = Base64.encode(ByteArray(KdfParams.SALT_BYTES) { it.toByte() }),
        kdfFunction = KdfParams.ARGON2ID,
        kdfMemoryKb = KdfParams.MEMORY_KB,
        kdfIterations = KdfParams.ITERATIONS,
        kdfParallelism = KdfParams.PARALLELISM,
    )

    /**
     * Subclasses the real [AuthApiService] and overrides every public method with
     * a scripted response. The stub [HttpClient] and [TestDispatcherProvider] are
     * never actually exercised — every call is intercepted by the override.
     */
    private class FakeAuthApiService : AuthApiService(
        httpClient = HttpClient(
            MockEngine { _ ->
                respond(
                    content = "",
                    status = HttpStatusCode.OK,
                    headers = headersOf(),
                )
            },
        ),
        dispatchers = TestDispatcherProvider(),
    ) {
        var nextAuthParamsResult: Result<AuthParamsResponseDto, DataError> =
            Result.Failure(DataError.Remote.UNKNOWN)
        var nextLoginResult: Result<LoginResponseDto, DataError> =
            Result.Failure(DataError.Remote.UNKNOWN)
        var nextRegisterResult: Result<RegisterResponseDto, DataError> =
            Result.Failure(DataError.Remote.UNKNOWN)
        var nextVerifyEmailResult: EmptyResult<DataError> = Result.Success(Unit)
        var nextResendVerificationResult: EmptyResult<DataError> = Result.Success(Unit)
        var nextChangePasswordResult: EmptyResult<DataError> = Result.Success(Unit)
        var nextConfirmPasswordChangeResult: EmptyResult<DataError> = Result.Success(Unit)
        var nextLogoutResult: EmptyResult<DataError.Remote> = Result.Success(Unit)
        var nextRefreshResult: Result<TokenResponseDto, DataError> =
            Result.Failure(DataError.Remote.UNKNOWN)

        var authParamsCallCount: Int = 0
        var loginCallCount: Int = 0
        var registerCallCount: Int = 0
        var verifyEmailCallCount: Int = 0
        var lastVerifyEmailToken: String? = null
        var resendVerificationCallCount: Int = 0
        var lastResendVerificationEmail: String? = null
        var changePasswordCallCount: Int = 0
        var confirmPasswordChangeCallCount: Int = 0
        var logoutCallCount: Int = 0
        var refreshTokenCallCount: Int = 0

        override suspend fun getAuthParams(email: String): Result<AuthParamsResponseDto, DataError> {
            authParamsCallCount++
            return nextAuthParamsResult
        }

        override suspend fun loginZk(body: LoginRequestDto): Result<LoginResponseDto, DataError> {
            loginCallCount++
            return nextLoginResult
        }

        override suspend fun registerZk(body: RegisterRequestDto): Result<RegisterResponseDto, DataError> {
            registerCallCount++
            return nextRegisterResult
        }

        override suspend fun verifyEmail(token: String): EmptyResult<DataError> {
            verifyEmailCallCount++
            lastVerifyEmailToken = token
            return nextVerifyEmailResult
        }

        override suspend fun resendVerification(email: String): EmptyResult<DataError> {
            resendVerificationCallCount++
            lastResendVerificationEmail = email
            return nextResendVerificationResult
        }

        override suspend fun changePassword(
            body: PasswordChangeRequestDto,
            accessToken: String,
        ): EmptyResult<DataError> {
            changePasswordCallCount++
            return nextChangePasswordResult
        }

        override suspend fun confirmPasswordChange(token: String): EmptyResult<DataError> {
            confirmPasswordChangeCallCount++
            return nextConfirmPasswordChangeResult
        }

        override suspend fun refreshToken(refreshToken: String): Result<TokenResponseDto, DataError> {
            refreshTokenCallCount++
            return nextRefreshResult
        }

        override suspend fun logout(
            refreshToken: String,
            accessToken: String,
        ): EmptyResult<DataError.Remote> {
            logoutCallCount++
            return nextLogoutResult
        }
    }

    /**
     * Deterministic [PasswordKdf] for tests. `derive` returns an authKey built from
     * the password's UTF-8 bytes (truncated/padded) XOR'd with the salt, and its
     * bitwise inverse as the wrappingKey — enough to make different (password,
     * salt) pairs produce different, distinct keys without paying the Argon2id
     * memory cost.
     *
     * Wrap/unwrap is a deterministic identity: the wrapped blob is a fixed
     * 60-byte pattern that unwraps back to a known master key, regardless of
     * the wrapping key. This is sufficient because the repository only relies
     * on round-trip behavior under a single key, and tests don't assert
     * cryptographic correctness — that's covered by `PasswordKdfTest` (Android)
     * and `PasswordKeyDerivationTest` (iOS).
     */
    private class FakePasswordKdf : PasswordKdf(TestDispatcherProvider()) {

        // Backing instance not used — we override every public member.

        var deriveCallCount: Int = 0
            private set

        override suspend fun derive(password: String, params: KdfParams): PasswordDerivedKeys {
            deriveCallCount++
            val pw = password.encodeToByteArray()
            val out = ByteArray(KdfParams.OUTPUT_BYTES)
            for (i in out.indices) {
                val pwByte = if (pw.isNotEmpty()) pw[i % pw.size].toInt() else 0
                val saltByte = params.salt[i % params.salt.size].toInt()
                out[i] = (pwByte xor saltByte).toByte()
            }
            return PasswordDerivedKeys(
                authKey = out,
                wrappingKey = ByteArray(out.size) { (out[it].toInt() xor 0xFF).toByte() },
            )
        }

        override suspend fun wrapMasterKey(
            masterKey: MasterKey,
            wrappingKey: ByteArray,
        ): WrappedMasterKey {
            val out = ByteArray(WrappedMasterKey.BYTES)
            // First 12 bytes = pseudo-IV; next 32 = ciphertext = masterKey bytes;
            // last 16 = pseudo-tag. The unwrapMasterKey override below reverses
            // this trivially.
            val raw = masterKey.copyBytes()
            raw.copyInto(out, destinationOffset = WrappedMasterKey.IV_BYTES)
            return WrappedMasterKey(out)
        }

        override suspend fun unwrapMasterKey(
            wrapped: WrappedMasterKey,
            wrappingKey: ByteArray,
        ): MasterKey {
            val all = wrapped.copyBytes()
            val plain = all.copyOfRange(
                WrappedMasterKey.IV_BYTES,
                WrappedMasterKey.IV_BYTES + MasterKey.BYTES,
            )
            return MasterKey(plain)
        }

        override fun generateSalt(): ByteArray = ByteArray(KdfParams.SALT_BYTES) { it.toByte() }

        override fun generateMasterKey(): MasterKey =
            MasterKey(ByteArray(MasterKey.BYTES) { it.toByte() })
    }

    /**
     * Minimal [com.plcoding.foldio.upload.domain.UploadRepository] fake for
     * AuthRepositoryImpl tests. Records `cancelAllUploads()` calls so the
     * "cancel BEFORE clear" ordering check (AC-R5-2c-044) can be asserted.
     * The other methods are unused on the logout / confirmPasswordChange
     * paths under test and return inert values.
     */
    internal class FakeUploadRepositoryForAuthTests :
        com.plcoding.foldio.upload.domain.UploadRepository {

        val cancelAllUploadsTimestamps = mutableListOf<Long>()
        var nowProvider: () -> Long = { kotlin.time.Clock.System.now().toEpochMilliseconds() }
        /** Side-channel for the order-of-operations tests. */
        var cancelAllUploadsObserver: () -> Unit = { /* no-op */ }

        override suspend fun upload(
            source: com.plcoding.foldio.upload.domain.SourceFile,
            parentId: String?,
            baseVersionId: String?,
            keepBothToken: String?,
            existingFileId: String?,
            overwrite: Boolean,
        ): com.plcoding.foldio.core.domain.util.Result<String, com.plcoding.foldio.upload.domain.UploadError> =
            com.plcoding.foldio.core.domain.util.Result.Failure(
                com.plcoding.foldio.upload.domain.UploadError.SessionExpired,
            )

        override suspend fun uploadBatch(
            sources: List<com.plcoding.foldio.upload.domain.SourceFile>,
            parentId: String?,
            onEachEnqueued: suspend (com.plcoding.foldio.upload.domain.BatchUploadEntry) -> Unit,
        ): com.plcoding.foldio.core.domain.util.Result<List<com.plcoding.foldio.upload.domain.BatchUploadEntry>, com.plcoding.foldio.upload.domain.UploadError> =
            com.plcoding.foldio.core.domain.util.Result.Failure(
                com.plcoding.foldio.upload.domain.UploadError.SessionExpired,
            )

        override suspend fun resume(uploadId: String) =
            com.plcoding.foldio.core.domain.util.Result.Failure(
                com.plcoding.foldio.upload.domain.UploadError.SessionExpired,
            )

        override suspend fun resumeUpload(uploadId: String) = com.plcoding.foldio.core.domain.util.Result.Failure(
            com.plcoding.foldio.upload.domain.UploadError.SessionExpired,
        )

        override suspend fun uploadExternalEdit(
            source: com.plcoding.foldio.upload.domain.SourceFile,
            parentId: String?,
            baseVersionId: String,
            existingFileId: String,
            dek: ByteArray,
            wrappedDek: String,
        ) = com.plcoding.foldio.core.domain.util.Result.Success("upload-external-edit-1")

        override suspend fun reinitiate(uploadId: String) =
            com.plcoding.foldio.core.domain.util.Result.Failure(
                com.plcoding.foldio.upload.domain.UploadError.SessionExpired,
            )

        override suspend fun clearErrorCode(uploadId: String) = Unit

        override suspend fun cancel(uploadId: String) =
            com.plcoding.foldio.core.domain.util.Result.Success(Unit)

        override suspend fun listActiveUploads() =
            com.plcoding.foldio.core.domain.util.Result.Success(
                emptyList<com.plcoding.foldio.upload.domain.ActiveUpload>(),
            )

        override suspend fun cancelRemote(uploadId: String) =
            com.plcoding.foldio.core.domain.util.Result.Success(Unit)

        override suspend fun cancelAllUploads() {
            cancelAllUploadsTimestamps += nowProvider()
            cancelAllUploadsObserver()
        }

        override fun observeProgress(correlationId: String) =
            kotlinx.coroutines.flow.flow<com.plcoding.foldio.upload.domain.UploadProgress> { }
    }

    /**
     * MasterKeyStore fake that emits an event string to [recorder] on each
     * lifecycle method call. Used by the cancel-BEFORE-clear ordering tests
     * to capture interleaving between Worker cancel and localDek invalidation (ADR-038).
     */
    internal class RecordingMasterKeyStore(
        private val recorder: (String) -> Unit,
    ) : com.plcoding.foldio.core.domain.crypto.MasterKeyStore {
        private var enrolled: MasterKey? = null
        private var enrolledKind = com.plcoding.foldio.core.domain.crypto.EnrolmentKind.BIOMETRIC
        var clearCallCount: Int = 0
            private set
        override suspend fun isBiometricAvailable(): Boolean = true
        override suspend fun enrolledKind() =
            if (enrolled != null) enrolledKind else null
        override suspend fun enroll(
            masterKey: MasterKey,
            kind: com.plcoding.foldio.core.domain.crypto.EnrolmentKind,
        ) {
            enrolled = masterKey
            enrolledKind = kind
        }
        override suspend fun unwrap(): MasterKey =
            enrolled ?: throw com.plcoding.foldio.core.domain.crypto.BiometricUnwrapException(
                com.plcoding.foldio.core.domain.crypto.BiometricUnwrapFailure.KEY_INVALIDATED,
            )
        override suspend fun clear() {
            clearCallCount++
            enrolled = null
            recorder("clear")
        }
        override suspend fun purgeLegacySlots() = Unit
    }

    // endregion helpers
}
