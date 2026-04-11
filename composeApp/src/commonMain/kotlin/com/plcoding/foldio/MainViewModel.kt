package com.plcoding.foldio

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.plcoding.foldio.auth.domain.SessionManager
import com.plcoding.foldio.core.preferences.OnboardingPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Root session gate ViewModel (BUG-001). Owns the single source of truth for the
 * "which graph is the user currently allowed to see" decision by combining:
 *
 *  1. [SessionManager.isLoggedIn] — hydrated asynchronously from encrypted storage on
 *     app start. Any future flip (login, logout, token-refresh failure, or SSE
 *     SESSION_REVOKED event in Wave 2) re-routes the user.
 *  2. [SessionManager.isHydrated] — flips to `true` after SessionManagerImpl finishes
 *     its init-block read of encrypted storage. Gating on this prevents a cold start
 *     with a persisted refresh token from briefly flashing the Login screen.
 *  3. A one-shot read of [OnboardingPreferences.isOnboardingComplete] — device-local
 *     flag (AC-001-059). Cleared by uninstall.
 *
 * The ViewModel exposes a single [uiState] StateFlow so [App] can drive routing off
 * one observable value. Neither the dependencies nor the internal mutable state leak
 * out of this class.
 */
class MainViewModel(
    sessionManager: SessionManager,
    private val onboardingPreferences: OnboardingPreferences,
) : ViewModel() {

    // Onboarding is read once at construction from persistent storage. Exposed as a
    // StateFlow so it can participate in the combine below — starts as `null`
    // ("not yet resolved") and flips to `true`/`false` once the suspend read completes.
    private val _onboardingComplete = MutableStateFlow<Boolean?>(null)

    val uiState: StateFlow<MainUiState> = combine(
        sessionManager.isLoggedIn,
        sessionManager.isHydrated,
        _onboardingComplete,
    ) { isLoggedIn, isHydrated, onboardingComplete ->
        if (!isHydrated || onboardingComplete == null) {
            MainUiState.Loading
        } else {
            MainUiState.Ready(
                isLoggedIn = isLoggedIn,
                isOnboardingComplete = onboardingComplete,
            )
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
    }
}

/**
 * UI state for the root session gate. [Loading] is emitted while either the session is
 * still hydrating from encrypted storage or the onboarding flag has not yet resolved;
 * [Ready] carries the final routing inputs to [App].
 */
sealed interface MainUiState {
    data object Loading : MainUiState
    data class Ready(
        val isLoggedIn: Boolean,
        val isOnboardingComplete: Boolean,
    ) : MainUiState
}
