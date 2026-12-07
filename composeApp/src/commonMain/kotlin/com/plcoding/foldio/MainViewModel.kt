package com.plcoding.foldio

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.plcoding.foldio.auth.domain.SessionManager
import com.plcoding.foldio.core.domain.crypto.EnrolmentKind
import com.plcoding.foldio.core.domain.crypto.LocalDekSealer
import com.plcoding.foldio.core.domain.crypto.MasterKeyStore
import com.plcoding.foldio.core.domain.crypto.MasterKeyVault
import com.plcoding.foldio.core.logging.FoldioLogger
import com.plcoding.foldio.core.preferences.OnboardingPreferences
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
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
 *  5. A one-shot read of [MasterKeyStore.enrolledKind] — BIOMETRIC when the user
 *     opted in to biometric unlock. Only decides whether the unlock screen offers
 *     the biometric CTA.
 *
 * The ViewModel exposes a single [uiState] StateFlow so [App] can drive routing
 * off one observable value. Neither the dependencies nor the internal mutable
 * state leak out of this class.
 */
class MainViewModel(
    private val sessionManager: SessionManager,
    private val masterKeyVault: MasterKeyVault,
    private val masterKeyStore: MasterKeyStore,
    private val localDekSealer: LocalDekSealer,
    private val onboardingPreferences: OnboardingPreferences,
    private val logger: FoldioLogger,
) : ViewModel() {

    // Onboarding is read once at construction from persistent storage. Exposed
    // as a StateFlow so it can participate in the combine below — starts as `null`
    // ("not yet resolved") and flips to `true`/`false` once the suspend read
    // completes.
    private val _onboardingComplete = MutableStateFlow<Boolean?>(null)

    // Same pattern for the master-key enrolment check. Reading the platform store
    // is suspend (it touches Keychain on iOS, Keystore on Android); we surface
    // it as a StateFlow so the combine waits for both async reads before
    // emitting Ready.
    //
    // Issue 3 (lock on cold start): every locked session routes through
    // BiometricUnlockRoute; the kind only decides whether the biometric CTA is offered.
    private val _enrolledKind = MutableStateFlow<EnrolmentKindResolution>(
        EnrolmentKindResolution.Pending,
    )

    val uiState: StateFlow<MainUiState> = combine(
        sessionManager.isLoggedIn,
        sessionManager.isHydrated,
        masterKeyVault.isUnlocked,
        _onboardingComplete,
        _enrolledKind,
    ) { isLoggedIn, isHydrated, vaultUnlocked, onboardingComplete, enrolledKind ->
        if (
            !isHydrated ||
            onboardingComplete == null ||
            enrolledKind is EnrolmentKindResolution.Pending
        ) {
            return@combine MainUiState.Loading
        }
        when {
            !isLoggedIn -> MainUiState.NotLoggedIn(
                isOnboardingComplete = onboardingComplete,
            )
            !vaultUnlocked -> MainUiState.LoggedInLocked(
                hasBiometricEnrolment =
                    (enrolledKind as EnrolmentKindResolution.Resolved).kind ==
                        EnrolmentKind.BIOMETRIC,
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
            resolveEnrolment()
        }
    }

    /**
     * Purges the pre-ADR-038 silent master-key slots, then publishes the enrolment kind.
     * Never unwraps: a cold start with a session always resolves to
     * [MainUiState.LoggedInLocked] (Issue 3).
     *
     * With no session, also deletes the sealer key and any biometric blob: the iOS
     * Keychain survives uninstall, so a reinstall would otherwise inherit them.
     */
    private suspend fun resolveEnrolment() {
        // Idempotent and cheap, so it runs every launch rather than behind a flag.
        bestEffort("purge legacy master-key slots") { masterKeyStore.purgeLegacySlots() }

        val kind = try {
            masterKeyStore.enrolledKind()
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            logger.warn(TAG, "Failed to read enrolledKind; treating as no enrolment", t)
            null
        }

        sessionManager.isHydrated.first { it }
        if (!sessionManager.isLoggedIn.value) {
            bestEffort("clear localDek sealer") { localDekSealer.clear() }
            if (kind != null) bestEffort("clear stale biometric blob") { masterKeyStore.clear() }
            _enrolledKind.value = EnrolmentKindResolution.Resolved(null)
            return
        }
        _enrolledKind.value = EnrolmentKindResolution.Resolved(kind)
    }

    private inline fun bestEffort(what: String, block: () -> Unit) {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            logger.warn(TAG, "$what failed (non-fatal)", t)
        }
    }

    private sealed interface EnrolmentKindResolution {
        data object Pending : EnrolmentKindResolution
        data class Resolved(val kind: EnrolmentKind?) : EnrolmentKindResolution
    }

    private companion object {
        const val TAG = "MainViewModel"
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
 *  - LoggedInLocked → AuthGraph (BiometricUnlockRoute) — offline password unlock
 *    always works there, so routing no longer branches on biometric enrolment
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
     * `hasBiometricEnrolment` only gates the biometric CTA on the unlock screen;
     * routing always goes to BiometricUnlockRoute (offline password unlock there).
     */
    data class LoggedInLocked(
        val hasBiometricEnrolment: Boolean,
    ) : MainUiState

    /**
     * Fully ready: tokens persisted and master key in memory. Render content.
     */
    data object LoggedInUnlocked : MainUiState
}
