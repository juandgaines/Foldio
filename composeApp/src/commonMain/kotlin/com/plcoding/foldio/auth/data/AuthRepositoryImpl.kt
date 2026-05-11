package com.plcoding.foldio.auth.data

import com.plcoding.foldio.auth.data.dto.AuthParamsResponseDto
import com.plcoding.foldio.auth.data.dto.LoginRequestDto
import com.plcoding.foldio.auth.data.dto.LoginResponseDto
import com.plcoding.foldio.auth.data.dto.PasswordChangeRequestDto
import com.plcoding.foldio.auth.data.dto.RegisterRequestDto
import com.plcoding.foldio.auth.domain.AuthError
import com.plcoding.foldio.auth.domain.AuthInfo
import com.plcoding.foldio.auth.domain.AuthRepository
import com.plcoding.foldio.auth.domain.RegisterResult
import com.plcoding.foldio.auth.domain.SessionManager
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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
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
) : AuthRepository {

    override suspend fun login(
        email: String,
        password: String,
    ): Result<AuthInfo, DataError> {
        // 1. Resolve KDF params. EXT-004: try the persistent cache first so a
        //    repeat login on the same device skips the /auth/params round-trip
        //    entirely; on miss, fall through to the network and warm the cache
        //    on the next successful login. Synthetic salts for unknown emails
        //    are cache-MISS by design (the server returns a deterministic
        //    synthetic salt that we never persist).
        val cached = kdfParamsCache.get(email)
        val kdfParams: KdfParams = if (cached != null) {
            cached
        } else {
            val params = authApiService.getAuthParams(email)
                .getOrElse { return Result.Failure(it) }
            val serverSalt = decodeBase64OrNull(params.salt)
                ?: return Result.Failure(AuthError.KdfMismatch)
            params.toKdfParams(serverSalt)
                ?: return Result.Failure(AuthError.KdfMismatch)
        }

        // 2. Derive authKey + wrappingKey from the same plaintext password under
        //    domain-separated salts. Argon2id is CPU-bound; PasswordKdf actuals
        //    dispatch the work onto a background dispatcher so the caller's
        //    coroutine doesn't pin the main thread.
        val authKey = passwordKdf.derive(password, kdfParams)
        val wrappingKey = passwordKdf.derive(password, kdfParams.forWrappingKey())

        // 3. Send authKey to the server.
        val response = authApiService.loginZk(
            LoginRequestDto(
                email = email,
                authKey = Base64.encode(authKey),
            ),
        ).getOrElse { return Result.Failure(it) }

        // 4. Unwrap the wrappedMasterKey under the wrappingKey we just derived.
        val wrappedBytes = decodeBase64OrNull(response.wrappedMasterKey)
            ?: return Result.Failure(AuthError.MasterKeyUnwrapFailed)
        if (wrappedBytes.size != WrappedMasterKey.BYTES) {
            return Result.Failure(AuthError.MasterKeyUnwrapFailed)
        }
        val masterKey: MasterKey = try {
            passwordKdf.unwrapMasterKey(WrappedMasterKey(wrappedBytes), wrappingKey)
        } catch (cancellation: kotlinx.coroutines.CancellationException) {
            throw cancellation
        } catch (_: Exception) {
            return Result.Failure(AuthError.MasterKeyUnwrapFailed)
        }

        // 5. Publish the master key to the in-memory vault, then persist tokens.
        //    Order matters: the vault is set BEFORE setSession() flips
        //    isLoggedIn=true, so any observer reacting to isLoggedIn already sees a
        //    populated MasterKeyVault.
        masterKeyVault.set(masterKey)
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
            sessionManager.clearSession()
            if (!email.isNullOrBlank()) {
                kdfParamsCache.remove(email)
            }
        }
        return result
    }

    override suspend fun logout(): EmptyResult<DataError.Remote> {
        return applicationScope.async {
            val accessToken = sessionManager.getAccessToken()
            val refreshToken = sessionManager.getRefreshToken()
            val email = sessionManager.getEmail()

            // Always clear the master key first — even if we can't reach the
            // server, the user wants to log out locally; leaving the master key
            // in memory would defeat that.
            masterKeyVault.clear()
            masterKeyStore.clear()
            // EXT-004 — drop the cached KDF entry for this account so a stale
            // logout doesn't leave per-account residue on disk.
            if (!email.isNullOrBlank()) {
                kdfParamsCache.remove(email)
            }

            if (accessToken.isNullOrBlank() || refreshToken.isNullOrBlank()) {
                sessionManager.clearSession()
                return@async Result.Success(Unit)
            }

            val result = authApiService.logout(
                refreshToken = refreshToken,
                accessToken = accessToken,
            )
            sessionManager.clearSession()
            result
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
        } catch (cancellation: kotlinx.coroutines.CancellationException) {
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
                com.plcoding.foldio.core.domain.crypto.EnrolmentKind.DEVICE_CREDENTIAL,
            )
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Throwable) { /* non-fatal */ }
        return Result.Success(Unit)
    }

    private fun decodeBase64OrNull(input: String): ByteArray? = try {
        Base64.decode(input)
    } catch (_: IllegalArgumentException) {
        null
    }
}

/**
 * Maps the [AuthParamsResponseDto] to a [KdfParams] domain value. Returns null if
 * the server-sent KDF set deviates from the canonical [KdfParams] defaults (which
 * would mean an [AuthError.KdfMismatch] anyway — the data layer surfaces this
 * eagerly).
 */
private fun AuthParamsResponseDto.toKdfParams(salt: ByteArray): KdfParams? {
    if (salt.size != KdfParams.SALT_BYTES) return null
    if (kdfFunction != KdfParams.ARGON2ID) return null
    if (kdfMemoryKb != KdfParams.MEMORY_KB) return null
    if (kdfIterations != KdfParams.ITERATIONS) return null
    if (kdfParallelism != KdfParams.PARALLELISM) return null
    if (outputBytes != KdfParams.OUTPUT_BYTES) return null
    return KdfParams(
        salt = salt,
        kdfFunction = kdfFunction,
        kdfMemoryKb = kdfMemoryKb,
        kdfIterations = kdfIterations,
        kdfParallelism = kdfParallelism,
        outputBytes = outputBytes,
    )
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

