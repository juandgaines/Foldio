package com.plcoding.foldio.auth.test

import com.plcoding.foldio.auth.data.token.SecureTokenStore
import com.plcoding.foldio.auth.domain.AuthInfo
import com.plcoding.foldio.auth.domain.AuthRepository
import com.plcoding.foldio.auth.domain.SessionManager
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
 * Scriptable [AuthRepository] fake. Each method returns whatever the test sets in the
 * corresponding `nextXxxResult` field, and records its inputs for later assertions.
 *
 * Intended for use by ViewModel tests — the tests inject this fake instead of a real
 * repository and verify that the ViewModel maps Result.Success / Result.Failure to the
 * expected state transitions and side effects.
 */
class FakeAuthRepository : AuthRepository {

    var nextLoginResult: Result<AuthInfo, DataError.Remote> =
        Result.Success(defaultAuthInfo())
    var nextRegisterResult: Result<AuthInfo, DataError.Remote> =
        Result.Success(defaultAuthInfo())
    var nextLogoutResult: EmptyResult<DataError.Remote> = Result.Success(Unit)
    var nextRequestPasswordResetResult: EmptyResult<DataError.Remote> = Result.Success(Unit)
    var nextConfirmPasswordResetResult: EmptyResult<DataError.Remote> = Result.Success(Unit)
    var nextRefreshTokenResult: Result<AuthInfo, DataError.Remote> =
        Result.Success(defaultAuthInfo())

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

    var requestPasswordResetCallCount: Int = 0
        private set
    var lastRequestPasswordResetEmail: String? = null
        private set

    var confirmPasswordResetCallCount: Int = 0
        private set
    var lastConfirmPasswordResetToken: String? = null
        private set
    var lastConfirmPasswordResetNewPassword: String? = null
        private set

    var refreshTokenCallCount: Int = 0
        private set

    override suspend fun login(
        email: String,
        password: String,
    ): Result<AuthInfo, DataError.Remote> {
        loginCallCount++
        lastLoginEmail = email
        lastLoginPassword = password
        return nextLoginResult
    }

    override suspend fun register(
        email: String,
        password: String,
    ): Result<AuthInfo, DataError.Remote> {
        registerCallCount++
        lastRegisterEmail = email
        lastRegisterPassword = password
        return nextRegisterResult
    }

    override suspend fun logout(): EmptyResult<DataError.Remote> {
        logoutCallCount++
        return nextLogoutResult
    }

    override suspend fun requestPasswordReset(
        email: String,
    ): EmptyResult<DataError.Remote> {
        requestPasswordResetCallCount++
        lastRequestPasswordResetEmail = email
        return nextRequestPasswordResetResult
    }

    override suspend fun confirmPasswordReset(
        token: String,
        newPassword: String,
    ): EmptyResult<DataError.Remote> {
        confirmPasswordResetCallCount++
        lastConfirmPasswordResetToken = token
        lastConfirmPasswordResetNewPassword = newPassword
        return nextConfirmPasswordResetResult
    }

    override suspend fun refreshToken(): Result<AuthInfo, DataError.Remote> {
        refreshTokenCallCount++
        return nextRefreshTokenResult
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
    initialIsHydrated: Boolean = true,
) : SessionManager {

    private val _currentToken = MutableStateFlow(initialAccessToken)
    override val currentToken: StateFlow<String?> = _currentToken.asStateFlow()

    private val _isLoggedIn = MutableStateFlow(initialAccessToken != null)
    override val isLoggedIn: StateFlow<Boolean> = _isLoggedIn.asStateFlow()

    // Fakes are hydrated immediately by default — tests that need to exercise the
    // pre-hydration loading state (e.g. MainViewModelTest) can pass
    // `initialIsHydrated = false` and flip it later via [setHydrated].
    private val _isHydrated = MutableStateFlow(initialIsHydrated)
    override val isHydrated: StateFlow<Boolean> = _isHydrated.asStateFlow()

    /**
     * Flips the `isHydrated` flag from a test. Used to simulate the moment a real
     * SessionManagerImpl finishes its init-block read of encrypted storage.
     */
    fun setHydrated(value: Boolean) {
        _isHydrated.value = value
    }

    /**
     * Flips the `isLoggedIn` flag without going through [setSession] / [clearSession].
     * Used by tests that need to simulate a session-state change without also moving
     * the stored access token (e.g. MainViewModelTest's logged-in-to-logged-out test).
     */
    fun setLoggedIn(value: Boolean) {
        _isLoggedIn.value = value
    }

    private var storedAccessToken: String? = initialAccessToken
    private var storedRefreshToken: String? = initialRefreshToken
    private var storedUserId: String? = initialUserId

    var setSessionCallCount: Int = 0
        private set
    var lastSetSessionAuthInfo: AuthInfo? = null
        private set
    var clearSessionCallCount: Int = 0
        private set

    override suspend fun setSession(authInfo: AuthInfo) {
        setSessionCallCount++
        lastSetSessionAuthInfo = authInfo
        storedAccessToken = authInfo.accessToken
        storedRefreshToken = authInfo.refreshToken
        storedUserId = authInfo.userId
        _currentToken.value = authInfo.accessToken
        _isLoggedIn.value = true
    }

    override suspend fun clearSession() {
        clearSessionCallCount++
        storedAccessToken = null
        storedRefreshToken = null
        storedUserId = null
        _currentToken.value = null
        _isLoggedIn.value = false
    }

    override suspend fun getAccessToken(): String? = storedAccessToken

    override suspend fun getRefreshToken(): String? = storedRefreshToken

    override suspend fun getUserId(): String? = storedUserId
}

// endregion FakeSessionManager

// region FakeSecureTokenStorage

/**
 * In-memory [SecureTokenStore] used by SessionManagerImplTest. Persists all writes in
 * three nullable fields so tests can assert storage state without relying on
 * DataStore / Keychain.
 */
class FakeSecureTokenStorage : SecureTokenStore {

    var accessToken: String? = null
        private set
    var refreshToken: String? = null
        private set
    var userId: String? = null
        private set

    var saveTokensCallCount: Int = 0
        private set
    var clearTokensCallCount: Int = 0
        private set

    /**
     * Pre-seeds the in-memory state without going through [saveTokens]. Used by tests
     * that need to simulate "storage already contained tokens when SessionManagerImpl
     * was constructed".
     */
    fun seed(
        accessToken: String?,
        refreshToken: String?,
        userId: String?,
    ) {
        this.accessToken = accessToken
        this.refreshToken = refreshToken
        this.userId = userId
    }

    override suspend fun saveTokens(
        accessToken: String,
        refreshToken: String,
        userId: String,
    ) {
        saveTokensCallCount++
        this.accessToken = accessToken
        this.refreshToken = refreshToken
        this.userId = userId
    }

    override suspend fun getAccessToken(): String? = accessToken

    override suspend fun getRefreshToken(): String? = refreshToken

    override suspend fun getUserId(): String? = userId

    override suspend fun clearTokens() {
        clearTokensCallCount++
        accessToken = null
        refreshToken = null
        userId = null
    }
}

// endregion FakeSecureTokenStorage

// FakeNetworkObserver lives in its own file alongside this one — see
// FakeNetworkObserver.kt in the same package.
