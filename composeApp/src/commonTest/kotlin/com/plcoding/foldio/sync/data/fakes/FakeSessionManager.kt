package com.plcoding.foldio.sync.data.fakes

import com.plcoding.foldio.auth.domain.AuthInfo
import com.plcoding.foldio.auth.domain.SessionManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Minimal SessionManager fake that counts `clearSession` invocations and
 * keeps a simple in-memory snapshot of the current access token + logged-in
 * flag. Sufficient for KtorSyncRepository tests that need to verify the
 * gate flips on session clear.
 */
internal class FakeSessionManager(loggedIn: Boolean) : SessionManager {
    private val _isLoggedIn = MutableStateFlow(loggedIn)
    private val _currentToken = MutableStateFlow<String?>(if (loggedIn) "test-access" else null)
    override val currentToken: StateFlow<String?> = _currentToken.asStateFlow()
    override val isLoggedIn: StateFlow<Boolean> = _isLoggedIn.asStateFlow()
    override val isHydrated: StateFlow<Boolean> = MutableStateFlow(true).asStateFlow()

    var clearSessionCallCount: Int = 0
        private set

    override suspend fun setSession(authInfo: AuthInfo, email: String?) {
        _currentToken.value = authInfo.accessToken
        _isLoggedIn.value = true
    }

    override suspend fun clearSession() {
        clearSessionCallCount++
        _currentToken.value = null
        _isLoggedIn.value = false
    }

    override suspend fun getAccessToken(): String? = _currentToken.value
    override suspend fun getRefreshToken(): String? = if (_isLoggedIn.value) "test-refresh" else null
    override suspend fun getUserId(): String? = if (_isLoggedIn.value) "user-1" else null
    override suspend fun getEmail(): String? = if (_isLoggedIn.value) "user@example.com" else null
}
