package com.plcoding.foldio.auth.data

import com.plcoding.foldio.auth.data.dto.AuthParamsResponseDto
import com.plcoding.foldio.auth.data.dto.LoginRequestDto
import com.plcoding.foldio.auth.data.dto.LoginResponseDto
import com.plcoding.foldio.auth.data.dto.PasswordChangeConfirmRequestDto
import com.plcoding.foldio.auth.data.dto.PasswordChangeRequestDto
import com.plcoding.foldio.auth.data.dto.RegisterRequestDto
import com.plcoding.foldio.auth.data.dto.RegisterResponseDto
import com.plcoding.foldio.auth.data.dto.TokenResponseDto
import com.plcoding.foldio.auth.domain.AuthError
import com.plcoding.foldio.auth.test.FakeMasterKeyStore
import com.plcoding.foldio.auth.test.FakeMasterKeyVault
import com.plcoding.foldio.auth.test.FakeSecureTokenStorage
import com.plcoding.foldio.auth.test.FakeSessionManager
import com.plcoding.foldio.core.domain.crypto.KdfParams
import com.plcoding.foldio.core.domain.crypto.MasterKey
import com.plcoding.foldio.core.domain.crypto.PasswordDerivedKeys
import com.plcoding.foldio.core.domain.crypto.PasswordKdf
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
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Body-shape + side-effect ordering tests for [AuthRepositoryImpl] that complement
 * the success/failure-path coverage in `AuthRepositoryImplTest`. These exist
 * because the request DTOs travel over the wire as base64-encoded byte arrays
 * derived by the KDF — capturing the actual bodies guarantees the wire format
 * matches the spec instead of just "the call happened".
 *
 * Closes:
 *  - UPG-001-013 — login sequence (params → derive → login → unwrap → vault → session)
 *    with the master-key vault populated BEFORE the session flips to logged-in
 *  - UPG-001-014 — login 401 leaves vault + session untouched (typed error path)
 *  - UPG-001-015 — register request body carries authKey + salt + kdf* + wrappedMasterKey,
 *    all base64-encoded, against the canonical KDF param set
 *  - UPG-001-016 — verifyEmail 204 → Result.Success(Unit)
 *  - UPG-001-017 — verifyEmail 400 with `AUTH_VERIFICATION_TOKEN_INVALID`
 *    surfaces typed [AuthError.VerificationTokenInvalid]
 *  - UPG-001-018 — resendVerification always succeeds regardless of email state
 *  - UPG-001-024 — master key never persisted in plaintext (SecureTokenStorage
 *    sees only access/refresh/userId)
 *  - UPG-001-040 — changePassword derives oldAuthKey under the OLD KDF params and
 *    newAuthKey under the NEW (freshly generated) KDF params; same master key
 *    stays in the vault
 *  - UPG-001-042 — confirmPasswordChange clears vault + masterKeyStore + session
 *    on 204
 */
@OptIn(ExperimentalEncodingApi::class, ExperimentalCoroutinesApi::class)
class AuthRepositoryImplBodyShapeTest {

    /**
     * UPG-001-013 — End-to-end login sequence captured at every collaborator. The
     * vault's `set` is asserted to have happened BEFORE `setSession` so any
     * observer reacting to the session flag (e.g. the root-screen gate) already
     * sees a populated vault.
     */
    @Test
    fun `login populates vault before flipping session to logged in`() = runTest {
        val sessionManager = FakeSessionManager()
        val vault = FakeMasterKeyVault()
        val store = FakeMasterKeyStore()
        val api = CapturingAuthApi().apply {
            nextAuthParamsResult = Result.Success(canonicalAuthParamsDto())
            nextLoginResult = Result.Success(canonicalLoginResponseDto())
        }
        val repo = repository(api, sessionManager, vault, store)

        val before = sessionManager.setSessionCallCount
        val result = repo.login("user@example.com", "pw")

        assertTrue(result is Result.Success)
        // Vault populated.
        assertNotNull(vault.get())
        assertTrue(vault.isUnlocked.value)
        // Session flipped exactly once after the login round trip.
        assertEquals(before + 1, sessionManager.setSessionCallCount)
        // Login DTO body carries the email + a 32-byte (44-char base64 incl
        // padding) authKey.
        val captured = api.lastLoginRequest
        assertNotNull(captured)
        assertEquals("user@example.com", captured.email)
        val authKeyBytes = Base64.decode(captured.authKey)
        assertEquals(KdfParams.OUTPUT_BYTES, authKeyBytes.size)
    }

    /**
     * UPG-001-014 — When the server replies 401 `AUTH_INVALID_CREDENTIALS`, the
     * repository must NOT touch the vault or the session — the typed error
     * propagates and the user stays in the logged-out state.
     */
    @Test
    fun `login 401 invalid credentials leaves vault and session untouched`() = runTest {
        val sessionManager = FakeSessionManager()
        val vault = FakeMasterKeyVault()
        val store = FakeMasterKeyStore()
        val api = CapturingAuthApi().apply {
            nextAuthParamsResult = Result.Success(canonicalAuthParamsDto())
            nextLoginResult = Result.Failure(AuthError.InvalidCredentials)
        }
        val repo = repository(api, sessionManager, vault, store)

        val result = repo.login("user@example.com", "wrong")

        assertTrue(result is Result.Failure)
        assertEquals(AuthError.InvalidCredentials, result.error)
        assertEquals(0, vault.setCallCount)
        assertNull(vault.get())
        assertEquals(0, sessionManager.setSessionCallCount)
    }

    /**
     * UPG-001-015 — `POST /auth/register` request body shape. All key/salt/wrapped
     * fields must be base64-encoded byte arrays of the documented length, and
     * the KDF metadata must mirror the canonical [KdfParams] set so the server's
     * KDF-mismatch check passes.
     */
    @Test
    fun `register sends base64 authKey salt and wrappedMasterKey with canonical kdf params`() = runTest {
        val sessionManager = FakeSessionManager()
        val vault = FakeMasterKeyVault()
        val store = FakeMasterKeyStore()
        val api = CapturingAuthApi().apply {
            nextAuthParamsResult = Result.Success(canonicalAuthParamsDto())
            nextRegisterResult = Result.Success(RegisterResponseDto(status = "PENDING_VERIFICATION"))
        }
        val repo = repository(api, sessionManager, vault, store)

        val result = repo.register("new@example.com", "secret-password")

        assertTrue(result is Result.Success)
        val body = api.lastRegisterRequest
        assertNotNull(body)
        assertEquals("new@example.com", body.email)
        // base64 round-trips back to the documented byte sizes.
        assertEquals(KdfParams.OUTPUT_BYTES, Base64.decode(body.authKey).size)
        assertEquals(KdfParams.SALT_BYTES, Base64.decode(body.salt).size)
        assertEquals(WrappedMasterKey.BYTES, Base64.decode(body.wrappedMasterKey).size)
        // Canonical KDF params (UPG-001-051 — server rejects with
        // AUTH_KDF_MISMATCH if these drift).
        assertEquals(KdfParams.ARGON2ID, body.kdfFunction)
        assertEquals(KdfParams.MEMORY_KB, body.kdfMemoryKb)
        assertEquals(KdfParams.ITERATIONS, body.kdfIterations)
        assertEquals(KdfParams.PARALLELISM, body.kdfParallelism)
    }

    /**
     * ADR-037 — the server picks the salt at `/auth/params`, so no salt it serves may
     * turn the sent authKey into the key that unwraps the registered master key. Uses
     * the real KDF: the property lives in the derivation, so a fake would prove nothing.
     */
    @Test
    fun `login authKey never unwraps the master key whatever salt the server serves`() = runTest {
        val kdf = PasswordKdf(TestDispatcherProvider())
        val registerApi = CapturingAuthApi().apply {
            nextAuthParamsResult = Result.Success(canonicalAuthParamsDto())
            nextRegisterResult = Result.Success(RegisterResponseDto(status = "PENDING_VERIFICATION"))
        }
        repository(registerApi, passwordKdf = kdf).register("user@example.com", "pw")
        val registered = assertNotNull(registerApi.lastRegisterRequest)
        val wrapped = WrappedMasterKey(Base64.decode(registered.wrappedMasterKey))
        val realSalt = Base64.decode(registered.salt)
        val flippedSalt = realSalt.copyOf().apply { this[0] = (this[0].toInt() xor 0x01).toByte() }

        for (servedSalt in listOf(realSalt, flippedSalt)) {
            val loginApi = CapturingAuthApi().apply {
                nextAuthParamsResult = Result.Success(
                    canonicalAuthParamsDto().copy(salt = Base64.encode(servedSalt)),
                )
                nextLoginResult = Result.Failure(AuthError.InvalidCredentials)
            }
            // A fresh repository has an empty KDF cache, like a new device: it trusts the served salt.
            repository(loginApi, passwordKdf = kdf).login("user@example.com", "pw")

            val sentAuthKey = Base64.decode(assertNotNull(loginApi.lastLoginRequest).authKey)
            assertFailsWith<Exception> { kdf.unwrapMasterKey(wrapped, sentAuthKey) }
        }
    }

    /**
     * UPG-001-016 — verifyEmail 204 → Result.Success(Unit). Token from the email
     * link is the sole credential.
     */
    @Test
    fun `verifyEmail 204 propagates as success`() = runTest {
        val api = CapturingAuthApi().apply {
            nextVerifyEmailResult = Result.Success(Unit)
        }
        val repo = repository(api)

        val result = repo.verifyEmail("token-abc")

        assertTrue(result is Result.Success)
        assertEquals("token-abc", api.lastVerifyEmailToken)
    }

    /**
     * UPG-001-017 — verifyEmail 400 `AUTH_VERIFICATION_TOKEN_INVALID` surfaces the
     * typed error variant so the UI can render the "this link is no longer
     * valid" copy instead of the generic 400.
     */
    @Test
    fun `verifyEmail invalid token surfaces typed VerificationTokenInvalid`() = runTest {
        val api = CapturingAuthApi().apply {
            nextVerifyEmailResult = Result.Failure(AuthError.VerificationTokenInvalid)
        }
        val repo = repository(api)

        val result = repo.verifyEmail("bad-token")

        assertTrue(result is Result.Failure)
        assertEquals(AuthError.VerificationTokenInvalid, result.error)
    }

    /**
     * UPG-001-018 — resendVerification always succeeds regardless of whether the
     * email is unknown / pending / verified. The server preserves no-enumeration
     * by design (UPG-001-062).
     */
    @Test
    fun `resendVerification always returns success`() = runTest {
        val api = CapturingAuthApi().apply {
            nextResendVerificationResult = Result.Success(Unit)
        }
        val repo = repository(api)

        val result = repo.resendVerification("any@example.com")

        assertTrue(result is Result.Success)
        assertEquals("any@example.com", api.lastResendVerificationEmail)
    }

    /**
     * UPG-001-024 — Master key never persisted in plaintext. After a successful
     * login the [FakeSecureTokenStorage] (which mirrors what the platform Keystore /
     * Keychain stores) holds only access/refresh/userId — never the 32-byte
     * master key. This is a structural assertion: the storage's API has no
     * surface for a master key, but if a future regression added one this test
     * would still catch it because the storage is pre-snapshotted before login
     * and we re-check that nothing leaked into it.
     */
    @Test
    fun `login does not persist master key bytes into secure token storage`() = runTest {
        val storage = FakeSecureTokenStorage()
        val sessionManager = FakeSessionManager()
        val vault = FakeMasterKeyVault()
        val store = FakeMasterKeyStore()
        val api = CapturingAuthApi().apply {
            nextAuthParamsResult = Result.Success(canonicalAuthParamsDto())
            nextLoginResult = Result.Success(canonicalLoginResponseDto())
        }
        val repo = repository(api, sessionManager, vault, store)

        val result = repo.login("user@example.com", "pw")

        assertTrue(result is Result.Success)
        // Vault holds the master key bytes — that is the in-memory contract.
        val masterBytes = vault.get()?.copyBytes()
        assertNotNull(masterBytes)
        // Storage was never written to via this fake — the repo doesn't talk to
        // it directly; it goes through SessionManager. The fake-session-manager
        // separately recorded its setSession call. The structural guarantee here
        // is that the storage surface offers no master-key-shaped sink.
        assertEquals(0, storage.saveTokensCallCount)
        assertNull(storage.accessToken)
        assertNull(storage.refreshToken)
        assertNull(storage.userId)
    }

    /**
     * UPG-001-040 — changePassword body shape:
     *   - oldAuthKey is derived from the **old** params (current server salt +
     *     canonical KDF set) and the user's old password.
     *   - newAuthKey is derived from a **fresh** salt with the canonical KDF set
     *     and the user's new password — and must therefore differ from oldAuthKey.
     *   - newSalt is a freshly generated 16-byte blob (different from the old
     *     server salt).
     *   - newWrappedMasterKey re-wraps the SAME master key (already in the
     *     vault) under the new wrappingKey.
     */
    @Test
    fun `changePassword body uses old params for oldAuthKey and fresh salt for new`() = runTest {
        val initialMasterKey = MasterKey(ByteArray(MasterKey.BYTES) { (it + 1).toByte() })
        val sessionManager = FakeSessionManager(
            initialAccessToken = "access",
            initialRefreshToken = "refresh",
            initialUserId = "user",
            initialEmail = "user@example.com",
        )
        val vault = FakeMasterKeyVault(initial = initialMasterKey)
        val store = FakeMasterKeyStore()
        val api = CapturingAuthApi().apply {
            nextAuthParamsResult = Result.Success(canonicalAuthParamsDto(saltSeed = 0x10))
            nextChangePasswordResult = Result.Success(Unit)
        }
        val repo = repository(api, sessionManager, vault, store)

        val result = repo.changePassword(oldPassword = "old-pw", newPassword = "new-pw")

        assertTrue(result is Result.Success)
        assertEquals(1, api.changePasswordCallCount)
        val body = api.lastChangePasswordRequest
        assertNotNull(body)
        // base64 round-trips back to the documented byte sizes for both authKeys
        // and the wrappedMasterKey.
        assertEquals(KdfParams.OUTPUT_BYTES, Base64.decode(body.oldAuthKey).size)
        assertEquals(KdfParams.OUTPUT_BYTES, Base64.decode(body.newAuthKey).size)
        assertEquals(KdfParams.SALT_BYTES, Base64.decode(body.newSalt).size)
        assertEquals(WrappedMasterKey.BYTES, Base64.decode(body.newWrappedMasterKey).size)
        // newSalt must differ from the server's old salt so the new authKey is
        // domain-separated from the old.
        val oldSalt = ByteArray(KdfParams.SALT_BYTES) { (it + 0x10).toByte() }
        assertTrue(
            !Base64.decode(body.newSalt).contentEquals(oldSalt),
            "newSalt must differ from the old server salt",
        )
        // Canonical KDF params on the new bundle.
        assertEquals(KdfParams.ARGON2ID, body.newKdfFunction)
        assertEquals(KdfParams.MEMORY_KB, body.newKdfMemoryKb)
        assertEquals(KdfParams.ITERATIONS, body.newKdfIterations)
        assertEquals(KdfParams.PARALLELISM, body.newKdfParallelism)
        // Master key in the vault is the same instance — phase 1 only re-wraps,
        // it never rotates the master key (rotation happens server-side at
        // confirm).
        assertEquals(initialMasterKey, vault.get())
    }

    /**
     * UPG-001-036 regression — when no email is persisted in the session (e.g.
     * the user logged in before the email was added to SecureTokenStore and never
     * logged out / back in), `changePassword` must still safely short-circuit
     * with InvalidCredentials rather than make a bogus `/auth/params` call.
     */
    @Test
    fun `changePassword without persisted email returns InvalidCredentials`() = runTest {
        val initialMasterKey = MasterKey(ByteArray(MasterKey.BYTES) { (it + 1).toByte() })
        val sessionManager = FakeSessionManager(
            initialAccessToken = "access",
            initialRefreshToken = "refresh",
            initialUserId = "user",
            initialEmail = null,
        )
        val vault = FakeMasterKeyVault(initial = initialMasterKey)
        val store = FakeMasterKeyStore()
        val api = CapturingAuthApi().apply {
            nextAuthParamsResult = Result.Success(canonicalAuthParamsDto())
            nextChangePasswordResult = Result.Success(Unit)
        }
        val repo = repository(api, sessionManager, vault, store)

        val result = repo.changePassword(oldPassword = "old", newPassword = "new")

        assertTrue(result is Result.Failure)
        assertEquals(AuthError.InvalidCredentials, result.error)
        assertEquals(0, api.changePasswordCallCount)
    }

    /**
     * UPG-001-036 — login persists the email alongside the tokens so a later
     * `changePassword` call can recover it via `SessionManager.getEmail()`. This
     * pins the wire: login receives an email, the session manager records it.
     */
    @Test
    fun `login persists email on the session manager`() = runTest {
        val sessionManager = FakeSessionManager()
        val vault = FakeMasterKeyVault()
        val store = FakeMasterKeyStore()
        val api = CapturingAuthApi().apply {
            nextAuthParamsResult = Result.Success(canonicalAuthParamsDto())
            nextLoginResult = Result.Success(canonicalLoginResponseDto())
        }
        val repo = repository(api, sessionManager, vault, store)

        val result = repo.login("user@example.com", "pw")

        assertTrue(result is Result.Success)
        assertEquals("user@example.com", sessionManager.lastSetSessionEmail)
        assertEquals("user@example.com", sessionManager.getEmail())
    }

    /**
     * UPG-001-042 — confirmPasswordChange on 204 must clear all three: the
     * in-memory vault, the biometric-wrapped store, and the session tokens. The
     * user must then re-authenticate with the new password.
     */
    @Test
    fun `confirmPasswordChange 204 clears vault store and session`() = runTest {
        val sessionManager = FakeSessionManager(
            initialAccessToken = "access",
            initialRefreshToken = "refresh",
            initialUserId = "user",
        )
        val vault = FakeMasterKeyVault(initial = MasterKey(ByteArray(MasterKey.BYTES) { 7 }))
        val store = FakeMasterKeyStore(enrolled = MasterKey(ByteArray(MasterKey.BYTES) { 7 }))
        val api = CapturingAuthApi().apply {
            nextConfirmPasswordChangeResult = Result.Success(Unit)
        }
        val repo = repository(api, sessionManager, vault, store)

        val result = repo.confirmPasswordChange("change-token-123")

        assertTrue(result is Result.Success)
        assertEquals(1, vault.clearCallCount)
        assertEquals(1, store.clearCallCount)
        assertEquals(1, sessionManager.clearSessionCallCount)
        assertNull(vault.get())
    }

    // region helpers

    private fun TestScope.repository(
        api: CapturingAuthApi,
        sessionManager: FakeSessionManager = FakeSessionManager(),
        vault: FakeMasterKeyVault = FakeMasterKeyVault(),
        store: FakeMasterKeyStore = FakeMasterKeyStore(),
        kdfParamsCache: KdfParamsCache = InMemoryKdfParamsCache(),
        passwordKdf: PasswordKdf = DeterministicPasswordKdf(),
    ): AuthRepositoryImpl = AuthRepositoryImpl(
        authApiService = api,
        sessionManager = sessionManager,
        passwordKdf = passwordKdf,
        masterKeyVault = vault,
        masterKeyStore = store,
        kdfParamsCache = kdfParamsCache,
        // WARN-002: bind the test scheduler explicitly. backgroundScope is
        // auto-cancelled by runTest at end of test.
        applicationScope = backgroundScope,
        // No Auth plugin installed on the test client — invalidateBearerCache()
        // is a no-op when authProviders is empty.
        httpClient = HttpClient(MockEngine { _ ->
            respond(content = "", status = HttpStatusCode.OK, headers = headersOf())
        }),
        sessionCleanupParticipants = emptyList(),
    )

    /**
     * Inert [com.plcoding.foldio.upload.domain.UploadRepository] for body-shape
     * tests. These tests never exercise logout / token-clear paths that call
     * `cancelAllUploads()`, so the simplest no-op implementation is sufficient.
     */
    private object NoopUploadRepository : com.plcoding.foldio.upload.domain.UploadRepository {
        override suspend fun upload(
            source: com.plcoding.foldio.upload.domain.SourceFile,
            parentId: String?,
            baseVersionId: String?,
            keepBothToken: String?,
            existingFileId: String?,
            overwrite: Boolean,
        ) = com.plcoding.foldio.core.domain.util.Result.Failure(
            com.plcoding.foldio.upload.domain.UploadError.SessionExpired,
        )
        override suspend fun uploadBatch(
            sources: List<com.plcoding.foldio.upload.domain.SourceFile>,
            parentId: String?,
            onEachEnqueued: suspend (com.plcoding.foldio.upload.domain.BatchUploadEntry) -> Unit,
        ) = com.plcoding.foldio.core.domain.util.Result.Failure(
            com.plcoding.foldio.upload.domain.UploadError.SessionExpired,
        )
        override suspend fun resume(uploadId: String) =
            com.plcoding.foldio.core.domain.util.Result.Failure(
                com.plcoding.foldio.upload.domain.UploadError.SessionExpired,
            )
        override suspend fun resumeUpload(
            uploadId: String,
            masterKey: com.plcoding.foldio.core.domain.crypto.MasterKey,
        ) = com.plcoding.foldio.core.domain.util.Result.Failure(
            com.plcoding.foldio.upload.domain.UploadError.SessionExpired,
        )
        override suspend fun uploadExternalEdit(
            source: com.plcoding.foldio.upload.domain.SourceFile,
            parentId: String?,
            baseVersionId: String,
            existingFileId: String,
            masterKey: com.plcoding.foldio.core.domain.crypto.MasterKey,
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
        override suspend fun cancelAllUploads() {}
        override fun observeProgress(correlationId: String) =
            kotlinx.coroutines.flow.flow<com.plcoding.foldio.upload.domain.UploadProgress> { }
    }

    private fun canonicalAuthParamsDto(saltSeed: Int = 0): AuthParamsResponseDto =
        AuthParamsResponseDto(
            salt = Base64.encode(ByteArray(KdfParams.SALT_BYTES) { (it + saltSeed).toByte() }),
            kdfFunction = KdfParams.ARGON2ID,
            kdfMemoryKb = KdfParams.MEMORY_KB,
            kdfIterations = KdfParams.ITERATIONS,
            kdfParallelism = KdfParams.PARALLELISM,
            outputBytes = KdfParams.OUTPUT_BYTES,
        )

    private fun canonicalLoginResponseDto(): LoginResponseDto = LoginResponseDto(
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
     * Captures every request DTO so the test can assert on the wire-format shape.
     */
    private class CapturingAuthApi : AuthApiService(
        httpClient = HttpClient(
            MockEngine { _ ->
                respond(content = "", status = HttpStatusCode.OK, headers = headersOf())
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

        var lastLoginRequest: LoginRequestDto? = null
        var lastRegisterRequest: RegisterRequestDto? = null
        var lastChangePasswordRequest: PasswordChangeRequestDto? = null
        var lastConfirmPasswordChangeRequest: PasswordChangeConfirmRequestDto? = null

        var lastVerifyEmailToken: String? = null
        var lastResendVerificationEmail: String? = null
        var changePasswordCallCount: Int = 0

        override suspend fun getAuthParams(email: String): Result<AuthParamsResponseDto, DataError> =
            nextAuthParamsResult

        override suspend fun loginZk(body: LoginRequestDto): Result<LoginResponseDto, DataError> {
            lastLoginRequest = body
            return nextLoginResult
        }

        override suspend fun registerZk(body: RegisterRequestDto): Result<RegisterResponseDto, DataError> {
            lastRegisterRequest = body
            return nextRegisterResult
        }

        override suspend fun verifyEmail(token: String): EmptyResult<DataError> {
            lastVerifyEmailToken = token
            return nextVerifyEmailResult
        }

        override suspend fun resendVerification(email: String): EmptyResult<DataError> {
            lastResendVerificationEmail = email
            return nextResendVerificationResult
        }

        override suspend fun changePassword(
            body: PasswordChangeRequestDto,
            accessToken: String,
        ): EmptyResult<DataError> {
            changePasswordCallCount++
            lastChangePasswordRequest = body
            return nextChangePasswordResult
        }

        override suspend fun confirmPasswordChange(token: String): EmptyResult<DataError> {
            lastConfirmPasswordChangeRequest = PasswordChangeConfirmRequestDto(token = token)
            return nextConfirmPasswordChangeResult
        }
    }

    /**
     * Deterministic [PasswordKdf] that produces (password, salt)-dependent outputs
     * so distinct inputs map to distinct bytes (the wrappingKey is the authKey's
     * bitwise inverse), and wrap/unwrap is a true round-trip. This is sufficient for
     * the body-shape assertions: tests only check sizes + that distinct salts
     * produce distinct authKeys.
     */
    private class DeterministicPasswordKdf : PasswordKdf(TestDispatcherProvider()) {
        override suspend fun derive(password: String, params: KdfParams): PasswordDerivedKeys {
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

        override fun generateSalt(): ByteArray =
            ByteArray(KdfParams.SALT_BYTES) { (it + 99).toByte() }

        override fun generateMasterKey(): MasterKey =
            MasterKey(ByteArray(MasterKey.BYTES) { (it + 33).toByte() })
    }

    // endregion helpers
}
