package com.plcoding.foldio.auth.data

import com.plcoding.foldio.auth.data.token.SecureTokenStore
import com.plcoding.foldio.auth.domain.AuthInfo
import com.plcoding.foldio.auth.domain.SessionManager
import com.plcoding.foldio.core.domain.crypto.MasterKeyVault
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
    private val masterKeyVault: MasterKeyVault,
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

    private val _isHydrated = MutableStateFlow(false)

    /**
     * Starts as `false` and flips to `true` after the init-block hydration attempt from
     * [SecureTokenStore] completes, regardless of whether storage was empty. This signals
     * "we've tried to read persisted tokens", NOT "the user is logged in". `App.kt` gates
     * the NavHost on this so the login screen doesn't briefly flash during a cold start
     * with a persisted session.
     */
    override val isHydrated: StateFlow<Boolean> = _isHydrated.asStateFlow()

    init {
        // Hydrate from disk on startup. The interceptor and observers that key off
        // currentToken will react automatically once the stored token is loaded.
        // _isHydrated flips to true at the end of this launch even when storage is
        // empty — hydration completion is orthogonal to login status.
        applicationScope.launch {
            val storedAccess = secureTokenStorage.getAccessToken()
            if (storedAccess != null) {
                _currentToken.value = storedAccess
            }
            _isHydrated.value = true
        }
    }

    override suspend fun setSession(authInfo: AuthInfo, email: String?) {
        writeMutex.withLock {
            // Refresh paths don't carry the email; preserve whatever was previously
            // persisted so the password-change phase-1 lookup keeps working across
            // refreshes. Login passes the email it just received from the user.
            val resolvedEmail = email ?: secureTokenStorage.getEmail() ?: ""
            secureTokenStorage.saveTokens(
                accessToken = authInfo.accessToken,
                refreshToken = authInfo.refreshToken,
                userId = authInfo.userId,
                email = resolvedEmail,
            )
            _currentToken.value = authInfo.accessToken
        }
    }

    override suspend fun clearSession() {
        writeMutex.withLock {
            secureTokenStorage.clearTokens()
            _currentToken.value = null
        }
        // UPG-001-024 / -025 / -026: clearing the session also wipes the in-memory
        // master key so a subsequent attempt to encrypt/decrypt content cannot
        // proceed with a stale vault entry. The biometric-wrapped blob in
        // [MasterKeyStore] is cleared by the call site that triggered the
        // session clear (AuthRepositoryImpl.logout / .confirmPasswordChange,
        // TokenInterceptor on AUTH_TOKEN_REUSE etc.) — keeping the platform-
        // backed store out of [SessionManager] avoids forcing an `expect class`
        // dependency into the test surface.
        masterKeyVault.clear()
    }

    override suspend fun getAccessToken(): String? {
        // Prefer the in-memory cached value so the Ktor interceptor doesn't hit disk
        // on every request. MutableStateFlow.value is atomic, so the fast path needs
        // no mutex. Fall back to storage if the cache hasn't been hydrated yet (e.g.
        // called before the init-block coroutine has completed).
        _currentToken.value?.let { return it }
        val fromDisk = secureTokenStorage.getAccessToken()
        if (fromDisk != null) {
            _currentToken.value = fromDisk
        }
        return fromDisk
    }

    // Reads are serialized against writes via [writeMutex] so concurrent callers
    // cannot observe a partially-written session. On iOS, SecureTokenStorage.saveTokens
    // writes 3 sequential Keychain items, so an unguarded read can otherwise see a new
    // access token alongside a stale refresh token. Same mutex as writes — the goal is
    // reader/writer exclusion, not a separate read lock.
    override suspend fun getRefreshToken(): String? = writeMutex.withLock {
        secureTokenStorage.getRefreshToken()
    }

    override suspend fun getUserId(): String? = writeMutex.withLock {
        secureTokenStorage.getUserId()
    }

    override suspend fun getEmail(): String? = writeMutex.withLock {
        secureTokenStorage.getEmail()
    }
}
