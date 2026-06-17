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
    // FIX-LOOP-2 #3: this used to be a Boolean ("has biometric or not"). It now
    // tracks the [EnrolmentKind] explicitly because DEVICE_CREDENTIAL enrolments
    // unlock silently — the cold-start gate routes such users straight to
    // Home after we [autoUnwrapDeviceCredential] populates the vault. Only
    // BIOMETRIC enrolments require the BiometricUnlockRoute hop.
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
            resolveEnrolmentAndAutoUnwrap()
        }
    }

    /**
     * Reads the persisted enrolment kind and, when it's [EnrolmentKind.DEVICE_CREDENTIAL],
     * silently unwraps the master key into the vault so the user lands on Home
     * directly — no biometric prompt, no re-login.
     *
     * Only runs when the session is hydrated AND the user has tokens persisted: a
     * user who logged out (or was logged out by the server) shouldn't have their
     * vault repopulated by a stray blob, so we wait for [SessionManager.isLoggedIn]
     * to flip true before unwrapping.
     */
    private suspend fun resolveEnrolmentAndAutoUnwrap() {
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

        // DEVICE_CREDENTIAL: gate the silent unwrap on session hydration AND
        // logged-in. If the user isn't logged in (e.g. uninstall + reinstall left
        // a stale blob, or logout failed to clear the blob), wipe the blob to
        // restore the canonical "not enrolled" state.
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

        try {
            val masterKey = masterKeyStore.unwrap()
            masterKeyVault.set(masterKey)
            // R5.2b / ADR-011 — refresh the Worker slot on every silent
            // cold-start DEVICE_CREDENTIAL resume so background uploads after
            // process death continue to find the key. Non-fatal on failure;
            // worst case is the next Worker run discovers an absent slot and
            // defers until foreground re-enrols.
            try {
                masterKeyStore.enrollWorkerKey(masterKey)
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                logger.warn(TAG, "Failed to refresh Worker key slot on cold start", t)
            }
            _enrolledKind.value = EnrolmentKindResolution.Resolved(
                EnrolmentKind.DEVICE_CREDENTIAL,
            )
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            // Hardware error / blob corruption / KEY_INVALIDATED. Clear the bad
            // blob and route the user back to Login so they re-derive the master
            // key from password.
            logger.warn(TAG, "Silent device-credential unwrap failed; clearing enrolment", t)
            try {
                masterKeyStore.clear()
            } catch (_: Throwable) { /* best effort */ }
            // R5.2b / ADR-011 — pair clearWorkerKey with clear so a broken
            // foreground blob does not leave a stale Worker slot behind.
            try {
                masterKeyStore.clearWorkerKey()
            } catch (_: Throwable) { /* best effort */ }
            _enrolledKind.value = EnrolmentKindResolution.Resolved(null)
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
