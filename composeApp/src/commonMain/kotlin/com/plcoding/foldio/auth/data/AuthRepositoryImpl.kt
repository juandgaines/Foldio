package com.plcoding.foldio.auth.data

import com.plcoding.foldio.auth.data.dto.LoginRequestDto
import com.plcoding.foldio.auth.data.dto.PasswordChangeRequestDto
import com.plcoding.foldio.auth.data.dto.RegisterRequestDto
import com.plcoding.foldio.auth.data.mappers.toAuthInfo
import com.plcoding.foldio.auth.data.mappers.toKdfParams
import com.plcoding.foldio.auth.data.token.invalidateBearerCache
import com.plcoding.foldio.auth.domain.AuthError
import com.plcoding.foldio.auth.domain.AuthInfo
import com.plcoding.foldio.auth.domain.AuthRepository
import com.plcoding.foldio.auth.domain.RegisterResult
import com.plcoding.foldio.auth.domain.SessionManager
import com.plcoding.foldio.core.domain.crypto.EnrolmentKind
import com.plcoding.foldio.core.domain.crypto.KdfParams
import com.plcoding.foldio.core.domain.crypto.MasterKey
import com.plcoding.foldio.core.domain.crypto.MasterKeyStore
import com.plcoding.foldio.core.domain.crypto.MasterKeyVault
import com.plcoding.foldio.core.domain.crypto.PasswordKdf
import com.plcoding.foldio.core.domain.crypto.WrappedMasterKey
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.EmptyResult
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.core.domain.util.getOrElse
import com.plcoding.foldio.core.domain.util.map
import com.plcoding.foldio.core.domain.util.onSuccess
import com.plcoding.foldio.upload.domain.UploadRepository
import io.ktor.client.HttpClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlin.coroutines.cancellation.CancellationException
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/**
 * Default implementation of [AuthRepository].
 *
 * Owns the entire ZK orchestration: fetching KDF params, deriving authKey +
 * wrappingKey, wrapping/unwrapping the master key, and sequencing the API call +
 * session persistence so callers observe an atomic success/failure.
 *
 * ## Domain separation between authKey and wrappingKey
 *
 * The server issues a single 16-byte salt per account; the client must derive two
 * keys from it. Per UPG-001-002, the derivations must use distinct salts so the
 * outputs differ. We achieve this by XOR-flipping the low bit of the salt's first
 * byte for the wrappingKey derivation:
 *
 *   authSalt     = serverSalt
 *   wrappingSalt = serverSalt[0] XOR 0x01, then serverSalt[1..15]
 *
 * Both salts remain 16 bytes (Argon2id requirement), are derived deterministically
 * from the server salt (so the same password + server salt produces the same pair
 * across sessions), and differ in at least one bit (so the Argon2id outputs are
 * uncorrelated). Documented here as the canonical scheme — must not change for
 * the duration of UPG-001 since the wrappedMasterKey on the server is decryptable
 * only under the wrappingKey produced by this exact derivation.
 */
@OptIn(ExperimentalEncodingApi::class)
internal class AuthRepositoryImpl(
    private val authApiService: AuthApiService,
    private val sessionManager: SessionManager,
    private val passwordKdf: PasswordKdf,
    private val masterKeyVault: MasterKeyVault,
    private val masterKeyStore: MasterKeyStore,
    // EXT-004 — per-account Argon2id params + salt cached in plain
    // OS-encrypted storage. Looked up before every login() to skip the
    // /auth/params round-trip on cache hit; written on register success and
    // login success; cleared on confirmPasswordChange() (salt rotation) and
    // SessionManager.clearSession() (logout / token reuse / inactivity).
    private val kdfParamsCache: KdfParamsCache,
    // Application-lifetime scope used to detach the logout sequence from the
    // caller's coroutine scope so navigation cancellation cannot abort the server
    // call + local clear mid-flight. REQUIRED — production wiring supplies the
    // Koin-bound application scope (see AuthModule), tests must supply a TestScope
    // (e.g. `TestScope(UnconfinedTestDispatcher(testScheduler))`) so logout's
    // `async { }.await()` resolves under the test scheduler instead of
    // Dispatchers.Default. WARN-002 in the UPG-001 review.
    private val applicationScope: CoroutineScope,
    // Shared Ktor client — needed to drop the BearerAuth plugin's token cache
    // after login (Ktor caches BearerTokens for the client lifetime; the cache
    // is only re-populated via loadTokens on first 401, NOT on every request).
    // Without this, the first POST-login REST/SSE call fires with the
    // app-startup-cached tokens (often null on a fresh session) and 403's, then
    // refreshTokens tries the stale refresh token and also 403's → user is
    // logged out in a loop. See `invalidateBearerCache` doc in TokenInterceptor.
    private val httpClient: HttpClient,
    // R5.2c / ADR-011 — at every session-loss site we cancel in-flight upload
    // Workers BEFORE wiping the master-key Worker slot. Reverse order risks a
    // Worker on its next chunk read finding a missing key and surfacing as a
    // real-looking failure; cancelling first lets Workers terminate
    // cooperatively. Best-effort by `UploadRepository` contract.
    private val uploadRepository: UploadRepository,
) : AuthRepository {

    override suspend fun login(
        email: String,
        password: String,
    ): Result<AuthInfo, DataError> {
        // 1. Resolve KDF params. EXT-004: try the persistent cache first so a
        //    repeat login on the same device skips the /auth/params round-trip
        //    entirely; on miss, fall through to the network. FIX-LOOP-7 (1):
        //    track whether we used the cache so we can retry with fresh
        //    params if the server rejects (covers the "server rotated
        //    Argon2id params after we last cached" case).
        val cached = kdfParamsCache.get(email)
        var kdfParams: KdfParams
        var usedCachedParams: Boolean
        if (cached != null) {
            kdfParams = cached
            usedCachedParams = true
        } else {
            kdfParams = fetchFreshKdfParams(email)
                .getOrElse { return Result.Failure(it) }
            usedCachedParams = false
        }

        // 2. Derive authKey + wrappingKey from the same plaintext password under
        //    domain-separated salts. Argon2id is CPU-bound; PasswordKdf actuals
        //    dispatch the work onto a background dispatcher so the caller's
        //    coroutine doesn't pin the main thread.
        var authKey = passwordKdf.derive(password, kdfParams)
        var wrappingKey = passwordKdf.derive(password, kdfParams.forWrappingKey())

        // 3. Send authKey to the server.
        val loginResult = authApiService.loginZk(
            LoginRequestDto(
                email = email,
                authKey = Base64.encode(authKey),
            ),
        )
        val response = when (loginResult) {
            is Result.Success -> loginResult.data
            is Result.Failure -> {
                // FIX-LOOP-7 (1) — stale-cache recovery. The server doesn't
                // distinguish stale-KDF from wrong-password at /auth/login
                // (both surface as 401 InvalidCredentials per docs/backend-api/
                // 01-authentication.md:209). If we used the cache, treat the
                // first InvalidCredentials as "params possibly stale": evict,
                // refetch /auth/params, re-derive, retry exactly once.
                val isInvalidCreds = loginResult.error is AuthError.InvalidCredentials ||
                    loginResult.error == DataError.Remote.UNAUTHORIZED
                if (!usedCachedParams || !isInvalidCreds) {
                    return Result.Failure(loginResult.error)
                }
                kdfParamsCache.remove(email)
                kdfParams = fetchFreshKdfParams(email)
                    .getOrElse { return Result.Failure(it) }
                usedCachedParams = false
                authKey = passwordKdf.derive(password, kdfParams)
                wrappingKey = passwordKdf.derive(password, kdfParams.forWrappingKey())
                authApiService.loginZk(
                    LoginRequestDto(
                        email = email,
                        authKey = Base64.encode(authKey),
                    ),
                ).getOrElse { return Result.Failure(it) }
            }
        }

        // 4. Unwrap the wrappedMasterKey under the wrappingKey we just derived.
        val wrappedBytes = decodeBase64OrNull(response.wrappedMasterKey)
            ?: return Result.Failure(AuthError.MasterKeyUnwrapFailed)
        if (wrappedBytes.size != WrappedMasterKey.BYTES) {
            return Result.Failure(AuthError.MasterKeyUnwrapFailed)
        }
        val masterKey: MasterKey = try {
            passwordKdf.unwrapMasterKey(WrappedMasterKey(wrappedBytes), wrappingKey)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            return Result.Failure(AuthError.MasterKeyUnwrapFailed)
        }

        // 5. Publish the master key to the in-memory vault, then persist tokens.
        //    Order matters: the vault is set BEFORE setSession() flips
        //    isLoggedIn=true, so any observer reacting to isLoggedIn already sees a
        //    populated MasterKeyVault.
        masterKeyVault.set(masterKey)
        // FIX-LOOP-7 (4) — enrol the DEVICE_CREDENTIAL blob here so "successful
        // login" has a single canonical post-condition at the data boundary:
        // vault populated + Keystore wrapped + session persisted + KDF cache
        // warmed, all in one place. The biometric upgrade prompt stays in the
        // VM (BiometricEnrolmentSignal) because it depends on user gesture.
        // Failure is non-fatal — the worst case is the user re-logs on next
        // cold start (no DEVICE_CREDENTIAL blob means no silent unwrap).
        try {
            masterKeyStore.enroll(masterKey, EnrolmentKind.DEVICE_CREDENTIAL)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Throwable) { /* non-fatal */ }
        // R5.2b / ADR-011 — populate the Worker-accessible slot so background
        // uploads (R5.2c UploadWorker / BGTaskScheduler handler) can decrypt
        // chunks without prompting the user. Paired with the enrol above —
        // kept as a separate explicit call (not merged into a helper) so the
        // pairing is visible to reviewers. Non-fatal on failure.
        try {
            masterKeyStore.enrollWorkerKey(masterKey)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: Throwable) { /* non-fatal */ }

        val authInfo = AuthInfo(
            accessToken = response.accessToken,
            refreshToken = response.refreshToken,
            userId = response.userId,
        )
        // Persist the email alongside the tokens so changePassword() can later
        // recover it to fetch /auth/params for the user's current KDF set.
        // UPG-001-036/-037/-038. Register does NOT persist email here — register
        // returns 202 PENDING_VERIFICATION; the user is not yet logged in. Email
        // persists at the next successful login.
        sessionManager.setSession(authInfo, email = email)
        // Drop Ktor BearerAuth's cached BearerTokens so the very next REST/SSE
        // call re-reads via loadTokens and picks up the new accessToken /
        // refreshToken we just persisted. Without this the cache still holds
        // whatever was loaded at app startup (often null for a fresh session)
        // and the post-login GETs all 403 → refresh fires with stale state →
        // logout loop.
        httpClient.invalidateBearerCache()
        // EXT-004 — warm the KDF params cache so the next login on this device
        // skips the /auth/params round-trip. Always-write keeps the entry fresh
        // when the server rotates canonical Argon2id parameters.
        // FIX-LOOP-5 — also persist the wrappedMasterKey so the re-lock
        // screen can unwrap offline using the password (no /auth/login round
        // trip).
        kdfParamsCache.put(
            email = email,
            params = kdfParams,
            wrappedMasterKey = wrappedBytes,
        )
        return Result.Success(authInfo)
    }

    override suspend fun register(
        email: String,
        password: String,
    ): Result<RegisterResult, DataError> {
        // 1. Fetch KDF params for this email so registration uses whatever
        //    canonical set the server is currently advertising. (For unknown emails
        //    the server returns a deterministic synthetic salt — we don't use that
        //    salt for the new account since the server picks the real salt during
        //    registration. We still need the canonical kdf* values though.)
        val canonicalParams = authApiService.getAuthParams(email)
            .getOrElse { return Result.Failure(it) }

        // 2. Generate a fresh client-side salt + master key.
        val clientSalt = passwordKdf.generateSalt()
        val masterKey = passwordKdf.generateMasterKey()
        val kdfParams = canonicalParams.toKdfParams(clientSalt)
            ?: return Result.Failure(AuthError.KdfMismatch)

        // 3. Derive authKey + wrappingKey under domain-separated salts; wrap master key.
        val authKey = passwordKdf.derive(password, kdfParams)
        val wrappingKey = passwordKdf.derive(password, kdfParams.forWrappingKey())
        val wrappedMasterKey = passwordKdf.wrapMasterKey(masterKey, wrappingKey)

        // 4. POST /auth/register. On 202 we return PendingVerification; the master
        //    key bytes generated above are discarded — the user must log in after
        //    verifying, at which point the server returns the same wrappedMasterKey
        //    blob and the master key is recovered via the standard login path.
        val registerResult = authApiService.registerZk(
            RegisterRequestDto(
                email = email,
                authKey = Base64.encode(authKey),
                salt = Base64.encode(clientSalt),
                kdfFunction = kdfParams.kdfFunction,
                kdfMemoryKb = kdfParams.kdfMemoryKb,
                kdfIterations = kdfParams.kdfIterations,
                kdfParallelism = kdfParams.kdfParallelism,
                wrappedMasterKey = Base64.encode(wrappedMasterKey.copyBytes()),
            ),
        )
        return registerResult
            .onSuccess {
                // EXT-004 — warm the cache with the parameters the server will
                // use for this account. The user is not yet logged in (the 202
                // PENDING_VERIFICATION response gates that on the email link),
                // but the salt + Argon2id constants are now bound to this
                // email and won't change until a password change rotates them.
                kdfParamsCache.put(
                    email = email,
                    params = kdfParams,
                    wrappedMasterKey = wrappedMasterKey.copyBytes(),
                )
            }
            .map { RegisterResult.PendingVerification(email) }
    }

    override suspend fun verifyEmail(token: String): EmptyResult<DataError> {
        return authApiService.verifyEmail(token)
    }

    override suspend fun resendVerification(email: String): EmptyResult<DataError> {
        return authApiService.resendVerification(email)
    }

    override suspend fun changePassword(
        oldPassword: String,
        newPassword: String,
    ): EmptyResult<DataError> {
        // Re-derive oldAuthKey under the user's current KDF params so the server
        // can verify it against the stored hash.
        val accessToken = sessionManager.getAccessToken()
            ?: return Result.Failure(AuthError.InvalidCredentials)
        val email = currentUserEmail()
            ?: return Result.Failure(AuthError.InvalidCredentials)

        val currentParams = authApiService.getAuthParams(email)
            .getOrElse { return Result.Failure(it) }
        val currentSalt = decodeBase64OrNull(currentParams.salt)
            ?: return Result.Failure(AuthError.KdfMismatch)
        val currentKdfParams = currentParams.toKdfParams(currentSalt)
            ?: return Result.Failure(AuthError.KdfMismatch)

        val oldAuthKey = passwordKdf.derive(oldPassword, currentKdfParams)

        // Re-wrap the SAME master key under a new wrappingKey derived from the new
        // password + a fresh salt. The server promotes the bundle on confirm —
        // encrypted content does not need re-encryption.
        val masterKey = masterKeyVault.get()
            ?: return Result.Failure(AuthError.InvalidCredentials)
        val newSalt = passwordKdf.generateSalt()
        val newKdfParams = KdfParams(salt = newSalt)
        val newAuthKey = passwordKdf.derive(newPassword, newKdfParams)
        val newWrappingKey = passwordKdf.derive(newPassword, newKdfParams.forWrappingKey())
        val newWrappedMasterKey = passwordKdf.wrapMasterKey(masterKey, newWrappingKey)

        return authApiService.changePassword(
            body = PasswordChangeRequestDto(
                oldAuthKey = Base64.encode(oldAuthKey),
                newAuthKey = Base64.encode(newAuthKey),
                newSalt = Base64.encode(newSalt),
                newKdfFunction = newKdfParams.kdfFunction,
                newKdfMemoryKb = newKdfParams.kdfMemoryKb,
                newKdfIterations = newKdfParams.kdfIterations,
                newKdfParallelism = newKdfParams.kdfParallelism,
                newWrappedMasterKey = Base64.encode(newWrappedMasterKey.copyBytes()),
            ),
            accessToken = accessToken,
        )
    }

    override suspend fun confirmPasswordChange(token: String): EmptyResult<DataError> {
        val result = authApiService.confirmPasswordChange(token)
        if (result is Result.Success) {
            // Per resolved GAP-B: on successful confirm, the initiating device
            // proactively clears its local session. This wipes tokens, the
            // master-key vault, and the biometric-wrapped key. The user must
            // re-authenticate with the new password to resume.
            // EXT-004 — also invalidate the cached KDF params for this email:
            // the server has rotated the salt as part of the password change,
            // so the cached entry is now stale and would force a /auth/params
            // re-fetch on next login anyway.
            val email = sessionManager.getEmail()
            masterKeyVault.clear()
            masterKeyStore.clear()
            // R5.2c / ADR-011 — cancel in-flight upload Workers BEFORE wiping
            // the Worker slot so they terminate cooperatively rather than
            // hitting a missing key on the next chunk read.
            uploadRepository.cancelAllUploads()
            // R5.2b / ADR-011 — wipe the Worker slot too; the password rotation
            // invalidates the old master-key wrap and the next foreground
            // login will re-populate both slots.
            masterKeyStore.clearWorkerKey()
            sessionManager.clearSession()
            if (!email.isNullOrBlank()) {
                kdfParamsCache.remove(email)
            }
        }
        return result
    }

    override suspend fun logout(): EmptyResult<DataError.Remote> {
        return applicationScope.async {
            // Captured up front: the server logout attaches these explicitly
            // (AuthApiService.logout) and the interceptor skips `/auth/`, so the
            // network call has NO dependency on live session state — we are free
            // to clear the session before issuing it.
            val accessToken = sessionManager.getAccessToken()
            val refreshToken = sessionManager.getRefreshToken()
            val email = sessionManager.getEmail()

            // U7 (#230): clear the SESSION first. MainViewModel's routing combine
            // short-circuits on `!isLoggedIn` (→ NotLoggedIn → Login), so flipping
            // isLoggedIn=false before the vault prevents the transient
            // LoggedInLocked(hasBiometricEnrolment=true) emission that flashed the
            // biometric unlock screen on the way to Login. Logout now routes
            // straight to Login.
            sessionManager.clearSession()

            // Then clear the master key — even if we can't reach the server, the
            // user wants to log out locally; leaving the master key in memory
            // would defeat that. Both local clears still precede the network call.
            masterKeyVault.clear()
            masterKeyStore.clear()
            // R5.2c / ADR-011 — cancel in-flight upload Workers BEFORE wiping
            // the Worker slot so they terminate cooperatively rather than
            // hitting a missing key on the next chunk read.
            uploadRepository.cancelAllUploads()
            // R5.2b / ADR-011 — the Worker slot is parallel to the foreground
            // enrolment and must be wiped synchronously on logout; leaving it
            // behind would let a background upload after sign-out continue to
            // decrypt content.
            masterKeyStore.clearWorkerKey()
            // EXT-004 — drop the cached KDF entry for this account so a stale
            // logout doesn't leave per-account residue on disk.
            if (!email.isNullOrBlank()) {
                kdfParamsCache.remove(email)
            }

            if (accessToken.isNullOrBlank() || refreshToken.isNullOrBlank()) {
                return@async Result.Success(Unit)
            }

            authApiService.logout(
                refreshToken = refreshToken,
                accessToken = accessToken,
            )
        }.await()
    }

    override suspend fun refreshToken(): Result<AuthInfo, DataError> {
        val refreshToken = sessionManager.getRefreshToken()
            ?: return Result.Failure(DataError.Remote.UNAUTHORIZED)

        return authApiService.refreshToken(refreshToken)
            .map { it.toAuthInfo() }
            .onSuccess { sessionManager.setSession(it) }
    }

    /**
     * Returns the user's email if known. Persisted alongside the tokens by
     * [login] (and preserved across refreshes by [SessionManagerImpl.setSession]),
     * so this is non-null whenever the user is logged in. The password-change
     * flow uses it to fetch `/auth/params` for the current KDF set.
     * UPG-001-036/-037/-038.
     */
    private suspend fun currentUserEmail(): String? = sessionManager.getEmail()

    override suspend fun unlockWithPassword(password: String): EmptyResult<DataError> {
        // FIX-LOOP-5 — offline re-lock path. Reads the cached KDF params +
        // wrappedMasterKey for the currently-logged-in account, derives the
        // wrapping key from [password], unwraps, and populates the vault.
        // No network round trip — the GCM AEAD tag check on the wrapped
        // blob is what authenticates the password.
        val email = sessionManager.getEmail()
            ?: return Result.Failure(AuthError.InvalidCredentials)
        val kdfParams = kdfParamsCache.get(email)
            ?: return Result.Failure(AuthError.InvalidCredentials)
        val wrappedBytes = kdfParamsCache.getWrappedMasterKey(email)
            ?: return Result.Failure(AuthError.InvalidCredentials)
        if (wrappedBytes.size != WrappedMasterKey.BYTES) {
            return Result.Failure(AuthError.MasterKeyUnwrapFailed)
        }

        val wrappingKey = passwordKdf.derive(password, kdfParams.forWrappingKey())
        val masterKey: MasterKey = try {
            passwordKdf.unwrapMasterKey(WrappedMasterKey(wrappedBytes), wrappingKey)
        } catch (cancellation: CancellationException) {
            // EXT — never swallow cancellation; let the calling scope unwind.
            throw cancellation
        } catch (_: Exception) {
            // AEAD tag mismatch → the user typed the wrong password. Surface
            // as InvalidCredentials so the screen can render the standard
            // wrong-password copy without leaking internal crypto details.
            return Result.Failure(AuthError.InvalidCredentials)
        }
        masterKeyVault.set(masterKey)
        // Re-enrol the device-credential blob so future cold starts auto
        // unwrap silently — same treatment a fresh login gets.
        try {
            masterKeyStore.enroll(
                masterKey,
                EnrolmentKind.DEVICE_CREDENTIAL,
            )
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Throwable) { /* non-fatal */ }
        // R5.2b / ADR-011 — re-populate the Worker slot after an offline
        // re-lock unlock so background uploads survive. Same pairing pattern
        // as login(); non-fatal on failure.
        try {
            masterKeyStore.enrollWorkerKey(masterKey)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Throwable) { /* non-fatal */ }
        return Result.Success(Unit)
    }

    /**
     * FIX-LOOP-7 (1) helper — single point that hits `/auth/params` and folds
     * the response into a [KdfParams] domain value. Used both on a cache MISS
     * during the first attempt and on a cache-INVALIDATION-then-RETRY when
     * the server rejects the cached-params authKey.
     */
    private suspend fun fetchFreshKdfParams(email: String): Result<KdfParams, DataError> {
        val params = authApiService.getAuthParams(email)
            .getOrElse { return Result.Failure(it) }
        val serverSalt = decodeBase64OrNull(params.salt)
            ?: return Result.Failure(AuthError.KdfMismatch)
        val kdfParams = params.toKdfParams(serverSalt)
            ?: return Result.Failure(AuthError.KdfMismatch)
        return Result.Success(kdfParams)
    }

    private fun decodeBase64OrNull(input: String): ByteArray? = try {
        Base64.decode(input)
    } catch (_: IllegalArgumentException) {
        null
    }
}



/**
 * Returns a copy of these params with the salt's first byte XOR-flipped, used as
 * the wrappingKey salt to give domain separation from the authKey derivation.
 * The XOR by 0x01 is the smallest perturbation that keeps the salt the same
 * length while guaranteeing a different Argon2id output.
 */
private fun KdfParams.forWrappingKey(): KdfParams {
    val mutated = salt.copyOf()
    mutated[0] = (mutated[0].toInt() xor 0x01).toByte()
    return copy(salt = mutated)
}

