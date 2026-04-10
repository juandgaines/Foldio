package com.plcoding.foldio.auth.data

import com.plcoding.foldio.auth.data.token.SecureTokenStore
import com.plcoding.foldio.auth.domain.AuthInfo
import com.plcoding.foldio.auth.domain.SessionManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Default [SessionManager] implementation backed by [SecureTokenStore].
 *
 * Responsibilities:
 * - Hydrate [currentToken] from encrypted storage on first access so the UI doesn't
 *   flash "logged out" while we decrypt persisted tokens after a cold start.
 * - Keep the in-memory access token in sync with whatever is on disk. This is the
 *   single source of truth the [com.plcoding.foldio.auth.data.token.installTokenInterceptor]
 *   plugin consults on every request via [getAccessToken].
 * - Serialize writes with a [Mutex] so concurrent refresh + login don't clobber each
 *   other (see spec 001 §1.4 — mis-sequenced token writes trigger reuse detection).
 */
internal class SessionManagerImpl(
    private val secureTokenStorage: SecureTokenStore,
    private val applicationScope: CoroutineScope,
) : SessionManager {

    private val writeMutex = Mutex()

    private val _currentToken = MutableStateFlow<String?>(null)
    override val currentToken: StateFlow<String?> = _currentToken.asStateFlow()

    override val isLoggedIn: StateFlow<Boolean> = _currentToken
        .map { it != null }
        .stateIn(
            scope = applicationScope,
            started = SharingStarted.Eagerly,
            initialValue = false,
        )

    init {
        // Hydrate from disk on startup. The interceptor and observers that key off
        // currentToken will react automatically once the stored token is loaded.
        applicationScope.launch {
            val storedAccess = secureTokenStorage.getAccessToken()
            if (storedAccess != null) {
                _currentToken.value = storedAccess
            }
        }
    }

    override suspend fun setSession(authInfo: AuthInfo) {
        writeMutex.withLock {
            secureTokenStorage.saveTokens(
                accessToken = authInfo.accessToken,
                refreshToken = authInfo.refreshToken,
                userId = authInfo.userId,
            )
            _currentToken.value = authInfo.accessToken
        }
    }

    override suspend fun clearSession() {
        writeMutex.withLock {
            secureTokenStorage.clearTokens()
            _currentToken.value = null
        }
    }

    override suspend fun getAccessToken(): String? {
        // Prefer the in-memory cached value so the Ktor interceptor doesn't hit disk
        // on every request. Fall back to storage if the cache hasn't been hydrated
        // yet (e.g. called before the init-block coroutine has completed).
        _currentToken.value?.let { return it }
        val fromDisk = secureTokenStorage.getAccessToken()
        if (fromDisk != null) {
            _currentToken.value = fromDisk
        }
        return fromDisk
    }

    override suspend fun getRefreshToken(): String? = secureTokenStorage.getRefreshToken()

    override suspend fun getUserId(): String? = secureTokenStorage.getUserId()
}
