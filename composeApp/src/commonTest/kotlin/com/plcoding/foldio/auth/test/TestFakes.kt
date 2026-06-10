package com.plcoding.foldio.auth.test

import com.plcoding.foldio.auth.data.token.SecureTokenStore
import com.plcoding.foldio.auth.domain.AuthInfo
import com.plcoding.foldio.auth.domain.AuthRepository
import com.plcoding.foldio.auth.domain.RegisterResult
import com.plcoding.foldio.auth.domain.SessionManager
import com.plcoding.foldio.core.domain.crypto.MasterKey
import com.plcoding.foldio.core.domain.crypto.MasterKeyStore
import com.plcoding.foldio.core.domain.crypto.MasterKeyVault
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.EmptyResult
import com.plcoding.foldio.core.domain.util.Result
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * KMP-friendly test doubles used by the auth-layer unit tests.
 *
 * These fakes are intentionally plain classes (no mocking framework) so the same
 * file compiles for both Android and iOS commonTest. They are shared between
 * shared-dev tests (AuthRepositoryImplTest, SessionManagerImplTest) and
 * presentation-dev-tests' ViewModel tests.
 */

// region FakeAuthRepository

/**
 * Scriptable [AuthRepository] fake. Each method returns whatever the test sets in
 * the corresponding `nextXxxResult` field, and records its inputs for later
 * assertions.
 */
class FakeAuthRepository : AuthRepository {

    var nextLoginResult: Result<AuthInfo, DataError> = Result.Success(defaultAuthInfo())
    var nextRegisterResult: Result<RegisterResult, DataError> =
        Result.Success(RegisterResult.PendingVerification(email = "user@example.com"))
    var nextLogoutResult: EmptyResult<DataError.Remote> = Result.Success(Unit)
    var nextVerifyEmailResult: EmptyResult<DataError> = Result.Success(Unit)
    var nextResendVerificationResult: EmptyResult<DataError> = Result.Success(Unit)
    var nextChangePasswordResult: EmptyResult<DataError> = Result.Success(Unit)
    var nextConfirmPasswordChangeResult: EmptyResult<DataError> = Result.Success(Unit)
    var nextRefreshTokenResult: Result<AuthInfo, DataError> = Result.Success(defaultAuthInfo())
    var nextUnlockResult: EmptyResult<DataError> = Result.Success(Unit)

    var loginCallCount: Int = 0
        private set
    var lastLoginEmail: String? = null
        private set
    var lastLoginPassword: String? = null
        private set

    var registerCallCount: Int = 0
        private set
    var lastRegisterEmail: String? = null
        private set
    var lastRegisterPassword: String? = null
        private set

    var logoutCallCount: Int = 0
        private set

    var verifyEmailCallCount: Int = 0
        private set
    var lastVerifyEmailToken: String? = null
        private set

    var resendVerificationCallCount: Int = 0
        private set
    var lastResendVerificationEmail: String? = null
        private set

    var changePasswordCallCount: Int = 0
        private set
    var lastChangeOldPassword: String? = null
        private set
    var lastChangeNewPassword: String? = null
        private set

    var confirmPasswordChangeCallCount: Int = 0
        private set
    var lastConfirmPasswordChangeToken: String? = null
        private set

    var refreshTokenCallCount: Int = 0
    var unlockCallCount: Int = 0
    var lastUnlockPassword: String? = null
        private set

    override suspend fun login(
        email: String,
        password: String,
    ): Result<AuthInfo, DataError> {
        loginCallCount++
        lastLoginEmail = email
        lastLoginPassword = password
        return nextLoginResult
    }

    override suspend fun register(
        email: String,
        password: String,
    ): Result<RegisterResult, DataError> {
        registerCallCount++
        lastRegisterEmail = email
        lastRegisterPassword = password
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
        oldPassword: String,
        newPassword: String,
    ): EmptyResult<DataError> {
        changePasswordCallCount++
        lastChangeOldPassword = oldPassword
        lastChangeNewPassword = newPassword
        return nextChangePasswordResult
    }

    override suspend fun confirmPasswordChange(token: String): EmptyResult<DataError> {
        confirmPasswordChangeCallCount++
        lastConfirmPasswordChangeToken = token
        return nextConfirmPasswordChangeResult
    }

    override suspend fun logout(): EmptyResult<DataError.Remote> {
        logoutCallCount++
        return nextLogoutResult
    }

    override suspend fun refreshToken(): Result<AuthInfo, DataError> {
        refreshTokenCallCount++
        return nextRefreshTokenResult
    }

    override suspend fun unlockWithPassword(password: String): EmptyResult<DataError> {
        unlockCallCount++
        lastUnlockPassword = password
        return nextUnlockResult
    }

    companion object {
        fun defaultAuthInfo(): AuthInfo = AuthInfo(
            accessToken = "access-token",
            refreshToken = "refresh-token",
            userId = "user-id",
        )
    }
}

// endregion FakeAuthRepository

// region FakeSessionManager

/**
 * Scriptable [SessionManager] fake that records calls to [setSession] / [clearSession]
 * and exposes mutable state for tests that need to pre-seed tokens or assert state
 * after an operation.
 */
class FakeSessionManager(
    initialAccessToken: String? = null,
    initialRefreshToken: String? = null,
    initialUserId: String? = null,
    initialEmail: String? = null,
    initialIsHydrated: Boolean = true,
) : SessionManager {

    private val _currentToken = MutableStateFlow(initialAccessToken)
    override val currentToken: StateFlow<String?> = _currentToken.asStateFlow()

    private val _isLoggedIn = MutableStateFlow(initialAccessToken != null)
    override val isLoggedIn: StateFlow<Boolean> = _isLoggedIn.asStateFlow()

    private val _isHydrated = MutableStateFlow(initialIsHydrated)
    override val isHydrated: StateFlow<Boolean> = _isHydrated.asStateFlow()

    fun setHydrated(value: Boolean) {
        _isHydrated.value = value
    }

    fun setLoggedIn(value: Boolean) {
        _isLoggedIn.value = value
    }

    private var storedAccessToken: String? = initialAccessToken
    private var storedRefreshToken: String? = initialRefreshToken
    private var storedUserId: String? = initialUserId
    private var storedEmail: String? = initialEmail

    var setSessionCallCount: Int = 0
        private set
    var lastSetSessionAuthInfo: AuthInfo? = null
        private set
    var lastSetSessionEmail: String? = null
        private set
    var clearSessionCallCount: Int = 0
        private set

    /** Optional order-of-operations probe; invoked on each [clearSession]. */
    var clearSessionObserver: (() -> Unit)? = null

    override suspend fun setSession(authInfo: AuthInfo, email: String?) {
        setSessionCallCount++
        lastSetSessionAuthInfo = authInfo
        lastSetSessionEmail = email
        storedAccessToken = authInfo.accessToken
        storedRefreshToken = authInfo.refreshToken
        storedUserId = authInfo.userId
        // Mirror SessionManagerImpl semantics: refresh paths pass null and must
        // not wipe the previously persisted email.
        if (email != null) storedEmail = email
        _currentToken.value = authInfo.accessToken
        _isLoggedIn.value = true
    }

    override suspend fun clearSession() {
        clearSessionCallCount++
        clearSessionObserver?.invoke()
        storedAccessToken = null
        storedRefreshToken = null
        storedUserId = null
        storedEmail = null
        _currentToken.value = null
        _isLoggedIn.value = false
    }

    override suspend fun getAccessToken(): String? = storedAccessToken

    override suspend fun getRefreshToken(): String? = storedRefreshToken

    override suspend fun getUserId(): String? = storedUserId

    override suspend fun getEmail(): String? = storedEmail
}

// endregion FakeSessionManager

// region FakeSecureTokenStorage

class FakeSecureTokenStorage : SecureTokenStore {

    var accessToken: String? = null
        private set
    var refreshToken: String? = null
        private set
    var userId: String? = null
        private set
    var email: String? = null
        private set

    var saveTokensCallCount: Int = 0
        private set
    var clearTokensCallCount: Int = 0
        private set

    fun seed(
        accessToken: String?,
        refreshToken: String?,
        userId: String?,
        email: String? = null,
    ) {
        this.accessToken = accessToken
        this.refreshToken = refreshToken
        this.userId = userId
        this.email = email
    }

    override suspend fun saveTokens(
        accessToken: String,
        refreshToken: String,
        userId: String,
        email: String,
    ) {
        saveTokensCallCount++
        this.accessToken = accessToken
        this.refreshToken = refreshToken
        this.userId = userId
        this.email = email
    }

    override suspend fun getAccessToken(): String? = accessToken

    override suspend fun getRefreshToken(): String? = refreshToken

    override suspend fun getUserId(): String? = userId

    override suspend fun getEmail(): String? = email

    override suspend fun clearTokens() {
        clearTokensCallCount++
        accessToken = null
        refreshToken = null
        userId = null
        email = null
    }
}

// endregion FakeSecureTokenStorage

// region FakeMasterKeyVault + FakeMasterKeyStore

/**
 * In-memory [MasterKeyVault] fake. Tracks set/get/clear call counts so tests can
 * assert that login populates the vault and logout / token-reuse clears it.
 * `isUnlocked` flips alongside the held reference to mirror the production
 * contract — root-session-gate tests rely on observing this flow.
 */
class FakeMasterKeyVault(initial: MasterKey? = null) : MasterKeyVault {
    private var ref: MasterKey? = initial

    private val _isUnlocked = MutableStateFlow(initial != null)
    override val isUnlocked: StateFlow<Boolean> = _isUnlocked.asStateFlow()

    var setCallCount: Int = 0
        private set
    var clearCallCount: Int = 0
        private set

    /** Optional order-of-operations probe; invoked on each [clear]. */
    var clearObserver: (() -> Unit)? = null

    override fun set(masterKey: MasterKey) {
        setCallCount++
        ref = masterKey
        _isUnlocked.value = true
    }

    override fun get(): MasterKey? = ref

    override fun clear() {
        clearCallCount++
        clearObserver?.invoke()
        ref = null
        _isUnlocked.value = false
    }
}

/**
 * In-memory [MasterKeyStore] fake for commonTest. Records call counts; the
 * actual hardware-backed flows (biometric prompt, Keychain, Keystore) live in
 * the platform actuals and are tested at the platform layer.
 *
 * Defaults the [enrolledKind] to [EnrolmentKind.BIOMETRIC] so existing tests that
 * pass only `enrolled` continue to behave as biometric-enrolled — matches the
 * pre-FIX-LOOP-2 semantics where the only enrolment kind was biometric.
 */
class FakeMasterKeyStore(
    private var enrolled: MasterKey? = null,
    private var enrolledKindValue: com.plcoding.foldio.core.domain.crypto.EnrolmentKind =
        com.plcoding.foldio.core.domain.crypto.EnrolmentKind.BIOMETRIC,
    private var biometricAvailable: Boolean = true,
    initialWorkerSlot: MasterKey? = null,
) : MasterKeyStore {

    var clearCallCount: Int = 0
        private set
    var enrollCallCount: Int = 0
        private set
    var unwrapCallCount: Int = 0
        private set
    var lastEnrolledKind: com.plcoding.foldio.core.domain.crypto.EnrolmentKind? = null
        private set

    private var workerSlot: MasterKey? = initialWorkerSlot
    var enrollWorkerKeyCallCount: Int = 0
        private set
    var clearWorkerKeyCallCount: Int = 0
        private set
    var unwrapWorkerKeyCallCount: Int = 0
        private set
    var lastEnrolledWorkerKey: MasterKey? = null
        private set

    override suspend fun isBiometricAvailable(): Boolean = biometricAvailable

    override suspend fun enrolledKind(): com.plcoding.foldio.core.domain.crypto.EnrolmentKind? =
        if (enrolled != null) enrolledKindValue else null

    override suspend fun enroll(
        masterKey: MasterKey,
        kind: com.plcoding.foldio.core.domain.crypto.EnrolmentKind,
    ) {
        enrollCallCount++
        enrolled = masterKey
        enrolledKindValue = kind
        lastEnrolledKind = kind
    }

    override suspend fun unwrap(): MasterKey {
        unwrapCallCount++
        return enrolled
            ?: throw com.plcoding.foldio.core.domain.crypto.BiometricUnwrapException(
                com.plcoding.foldio.core.domain.crypto.BiometricUnwrapFailure.KEY_INVALIDATED,
            )
    }

    override suspend fun clear() {
        clearCallCount++
        enrolled = null
    }

    override suspend fun enrollWorkerKey(masterKey: MasterKey) {
        enrollWorkerKeyCallCount++
        workerSlot = masterKey
        lastEnrolledWorkerKey = masterKey
    }

    override suspend fun unwrapWorkerKey(): MasterKey? {
        unwrapWorkerKeyCallCount++
        return workerSlot
    }

    override suspend fun clearWorkerKey() {
        clearWorkerKeyCallCount++
        workerSlot = null
    }
}

// endregion FakeMasterKeyVault

// FakeNetworkObserver lives in its own file alongside this one — see
// FakeNetworkObserver.kt in the same package.
