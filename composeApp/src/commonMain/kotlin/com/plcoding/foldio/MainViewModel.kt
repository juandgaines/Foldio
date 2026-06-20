package com.plcoding.foldio

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.plcoding.foldio.auth.domain.SessionManager
import com.plcoding.foldio.core.domain.crypto.EnrolmentKind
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
    private val sessionManager: SessionManager,
    private val masterKeyVault: MasterKeyVault,
    private val masterKeyStore: MasterKeyStore,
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
    // FIX-LOOP-2 #3: this tracks the [EnrolmentKind] explicitly (not a plain
    // Boolean) so the unlock screen can show the right CTA. Issue 3 (lock on cold
    // start): DEVICE_CREDENTIAL no longer unlocks silently — like BIOMETRIC, it now
    // routes through BiometricUnlockRoute on every cold start; the kind only
    // decides whether the biometric CTA is offered (vs password-only).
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
     * Reads the persisted enrolment kind and publishes it to the gate. Issue 3
     * (lock on cold start): this no longer auto-unwraps the master key for
     * DEVICE_CREDENTIAL — a cold start with a persisted session always resolves
     * to [MainUiState.LoggedInLocked] so the user must explicitly unlock (the
     * in-memory vault dies with the process and is not silently repopulated).
     *
     * Still gates on hydration + logged-in for the DEVICE_CREDENTIAL stale-blob
     * cleanup: a user who logged out (or was logged out by the server) must not
     * keep an enrolment blob that would offer an unlock for a dead session.
     */
    private suspend fun resolveEnrolment() {
        // hasEnrolledKey is suspend (platform-backed). Resolve once on init —
        // the value only changes when the user explicitly enrols / disables an
        // unlock kind, both of which happen via UI flows that already navigate
        // away from the gate, so a one-shot read is sufficient.
        val kind = try {
            masterKeyStore.enrolledKind()
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            logger.warn(TAG, "Failed to read enrolledKind; treating as no enrolment", t)
            null
        }

        if (kind != EnrolmentKind.DEVICE_CREDENTIAL) {
            // Either no enrolment (user must log in) or BIOMETRIC enrolment (the
            // gate will route to BiometricUnlockRoute and the user-driven unwrap
            // happens there). Just publish and return.
            _enrolledKind.value = EnrolmentKindResolution.Resolved(kind)
            return
        }

        // DEVICE_CREDENTIAL: gate on session hydration AND logged-in. If the user
        // isn't logged in (e.g. uninstall + reinstall left a stale blob, or logout
        // failed to clear it), wipe the blob to restore the canonical "not enrolled"
        // state.
        sessionManager.isHydrated.first { it }
        if (!sessionManager.isLoggedIn.value) {
            // Defensive cleanup — keeps the gate consistent.
            try {
                masterKeyStore.clear()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) { /* best effort */ }
            // R5.2b / ADR-011 — the foreground enrolment was cleared because
            // the session went away; the Worker slot must follow suit.
            try {
                masterKeyStore.clearWorkerKey()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) { /* best effort */ }
            _enrolledKind.value = EnrolmentKindResolution.Resolved(null)
            return
        }

        // Issue 3 — lock on cold start, WITHOUT breaking background uploads.
        //
        // We do NOT populate the foreground [MasterKeyVault] here, so the gate
        // resolves to `LoggedInLocked` and a cold start (incl. after the user
        // kills the app) routes to the unlock screen — password (always offline)
        // or biometric (BIOMETRIC only). The foreground stays locked.
        //
        // But we STILL refresh the background Worker-key slot (ADR-011) by
        // silently unwrapping the device-credential blob (no prompt for this
        // kind). That slot — not the foreground vault — is what UploadWorker and
        // the external-edit save-back read after process death. The pre-Issue-3
        // auto-unwrap path refreshed it on every launch; removing the WHOLE path
        // (not just the vault write) regressed save-back to "master key slot
        // empty" whenever the slot was absent/stale (login/unlock enrol it but
        // non-fatally, so a transient hiccup left it missing with nothing to
        // repair it). Re-enrolling here on every launch restores that resilience.
        // Non-fatal: a failure just defers the slot to the next login/unlock.
        try {
            val masterKey = masterKeyStore.unwrap()
            masterKeyStore.enrollWorkerKey(masterKey)
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            logger.warn(TAG, "cold-start Worker-key slot refresh failed (non-fatal)", t)
        }
        _enrolledKind.value = EnrolmentKindResolution.Resolved(
            EnrolmentKind.DEVICE_CREDENTIAL,
        )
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
