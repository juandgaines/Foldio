package com.plcoding.foldio

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.plcoding.foldio.auth.domain.SessionManager
import com.plcoding.foldio.core.domain.crypto.MasterKeyStore
import com.plcoding.foldio.core.domain.crypto.MasterKeyVault
import com.plcoding.foldio.core.preferences.OnboardingPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Root session gate ViewModel (BUG-001 + UPG-001 cold-start unlock). Owns the
 * single source of truth for the "which graph is the user currently allowed to
 * see" decision by combining:
 *
 *  1. [SessionManager.isLoggedIn] — hydrated asynchronously from encrypted storage
 *     on app start. Any future flip (login, logout, token-refresh failure, or SSE
 *     SESSION_REVOKED event in Wave 2) re-routes the user.
 *  2. [SessionManager.isHydrated] — flips to `true` after SessionManagerImpl
 *     finishes its init-block read of encrypted storage. Gating on this prevents
 *     a cold start with a persisted refresh token from briefly flashing the Login
 *     screen.
 *  3. A one-shot read of [OnboardingPreferences.isOnboardingComplete] — device-
 *     local flag (AC-001-059). Cleared by uninstall.
 *  4. [MasterKeyVault.isUnlocked] — whether the in-memory master key is populated.
 *     On cold start, tokens hydrate from disk but the master key only ever lives
 *     in memory (UPG-001-022 / -024 — never persisted in plaintext). The user is
 *     "logged in" in the SessionManager sense but cannot decrypt content until
 *     the vault is populated by either a fresh login or a biometric unwrap.
 *  5. A one-shot read of [MasterKeyStore.hasEnrolledKey] — true when the user
 *     previously opted in to biometric unlock and the wrapped blob is still
 *     valid. Drives the choice between BiometricUnlock and Login on the
 *     "logged-in but locked" cold-start path.
 *
 * The ViewModel exposes a single [uiState] StateFlow so [App] can drive routing
 * off one observable value. Neither the dependencies nor the internal mutable
 * state leak out of this class.
 */
class MainViewModel(
    sessionManager: SessionManager,
    masterKeyVault: MasterKeyVault,
    private val masterKeyStore: MasterKeyStore,
    private val onboardingPreferences: OnboardingPreferences,
) : ViewModel() {

    // Onboarding is read once at construction from persistent storage. Exposed
    // as a StateFlow so it can participate in the combine below — starts as `null`
    // ("not yet resolved") and flips to `true`/`false` once the suspend read
    // completes.
    private val _onboardingComplete = MutableStateFlow<Boolean?>(null)

    // Same pattern for the biometric enrolment check. Reading the platform store
    // is suspend (it touches Keychain on iOS, Keystore on Android); we surface
    // it as a StateFlow so the combine waits for both async reads before
    // emitting Ready.
    private val _hasBiometricEnrolment = MutableStateFlow<Boolean?>(null)

    val uiState: StateFlow<MainUiState> = combine(
        sessionManager.isLoggedIn,
        sessionManager.isHydrated,
        masterKeyVault.isUnlocked,
        _onboardingComplete,
        _hasBiometricEnrolment,
    ) { isLoggedIn, isHydrated, vaultUnlocked, onboardingComplete, hasBiometric ->
        if (!isHydrated || onboardingComplete == null || hasBiometric == null) {
            return@combine MainUiState.Loading
        }
        when {
            !isLoggedIn -> MainUiState.NotLoggedIn(
                isOnboardingComplete = onboardingComplete,
            )
            !vaultUnlocked -> MainUiState.LoggedInLocked(
                hasBiometricEnrolment = hasBiometric,
            )
            else -> MainUiState.LoggedInUnlocked
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = MainUiState.Loading,
    )

    init {
        viewModelScope.launch {
            _onboardingComplete.value = onboardingPreferences.isOnboardingComplete()
        }
        viewModelScope.launch {
            // hasEnrolledKey is suspend (platform-backed). Resolve once on init —
            // the value only changes when the user explicitly enrols / disables
            // biometric, both of which happen via UI flows that already navigate
            // away from the gate, so a one-shot read is sufficient. If we ever
            // need live updates we can lift this into a dedicated StateFlow on
            // MasterKeyStore.
            _hasBiometricEnrolment.value = masterKeyStore.hasEnrolledKey()
        }
    }
}

/**
 * UI state for the root session gate.
 *
 * [Loading] is emitted while any of the async inputs (session hydration,
 * onboarding flag, biometric enrolment check) has not yet resolved.
 *
 * [NotLoggedIn] / [LoggedInLocked] / [LoggedInUnlocked] are the three terminal
 * routing decisions. [App] maps each to the appropriate top-level graph + inner
 * start destination:
 *  - NotLoggedIn → AuthGraph (Onboarding or Login depending on flag)
 *  - LoggedInLocked + hasBiometricEnrolment → AuthGraph (BiometricUnlockRoute)
 *  - LoggedInLocked + !hasBiometricEnrolment → AuthGraph (LoginRoute) — user
 *    re-derives the master key from password
 *  - LoggedInUnlocked → HomeGraph
 */
sealed interface MainUiState {
    data object Loading : MainUiState

    /**
     * Tokens are absent (or were just cleared). User goes through Onboarding (if
     * not yet completed) followed by Login.
     */
    data class NotLoggedIn(
        val isOnboardingComplete: Boolean,
    ) : MainUiState

    /**
     * Tokens are present but the master key is not in memory. Happens on every
     * cold start since the master key never persists in plaintext (UPG-001-022).
     * `hasBiometricEnrolment` chooses between the biometric and the password
     * fallback paths.
     */
    data class LoggedInLocked(
        val hasBiometricEnrolment: Boolean,
    ) : MainUiState

    /**
     * Fully ready: tokens persisted and master key in memory. Render content.
     */
    data object LoggedInUnlocked : MainUiState
}
