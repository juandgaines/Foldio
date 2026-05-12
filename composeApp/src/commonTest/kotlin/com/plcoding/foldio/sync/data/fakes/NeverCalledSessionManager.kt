package com.plcoding.foldio.sync.data.fakes

import com.plcoding.foldio.auth.domain.AuthInfo
import com.plcoding.foldio.auth.domain.SessionManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Sentinel SessionManager used as the super-call argument of
 * [FakeTokenRefresher]. The real TokenRefresher never touches this field
 * because the fake overrides `tryRefresh` — every method here therefore
 * throws to make accidental calls loud.
 */
internal object NeverCalledSessionManager : SessionManager {
    override val currentToken: StateFlow<String?> = MutableStateFlow<String?>(null).asStateFlow()
    override val isLoggedIn: StateFlow<Boolean> = MutableStateFlow(false).asStateFlow()
    override val isHydrated: StateFlow<Boolean> = MutableStateFlow(true).asStateFlow()
    override suspend fun setSession(authInfo: AuthInfo, email: String?) = error("never called")
    override suspend fun clearSession() = error("never called")
    override suspend fun getAccessToken(): String? = error("never called")
    override suspend fun getRefreshToken(): String? = error("never called")
    override suspend fun getUserId(): String? = error("never called")
    override suspend fun getEmail(): String? = error("never called")
}
