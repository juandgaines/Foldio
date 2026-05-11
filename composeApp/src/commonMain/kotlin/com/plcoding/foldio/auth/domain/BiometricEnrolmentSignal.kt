package com.plcoding.foldio.auth.domain

import com.plcoding.foldio.core.domain.crypto.BiometricUnwrapException
import com.plcoding.foldio.core.domain.crypto.EnrolmentKind
import com.plcoding.foldio.core.domain.crypto.MasterKeyStore
import com.plcoding.foldio.core.domain.crypto.MasterKeyVault
import com.plcoding.foldio.core.logging.FoldioLogger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Process-wide signal that drives the post-login "Enable biometric unlock?"
 * dialog (FIX-LOOP-4 #28).
 *
 * Why this exists: after fix-loop-2, `AuthRepositoryImpl.login()` populates
 * `MasterKeyVault` + calls `SessionManager.setSession()` before returning.
 * `MainViewModel.uiState` reactively flips to `LoggedInUnlocked` — and
 * `App.kt`'s root collector immediately navigates to `HomeGraph`, popping
 * `LoginScreen` off the back stack. The previous dialog state lived on
 * `LoginViewModel`, which meant by the time `handleLoginSuccess()` set the
 * "show prompt" flag, the screen owning that flag was already gone — the
 * dialog never showed.
 *
 * The fix is to surface the dialog at the root composition (`App.kt`) so it
 * overlays whatever screen the user has just landed on. This signal is the
 * plumbing: `LoginViewModel` calls [requestOffer] when an offer is warranted,
 * `App.kt` collects [pending], and either [confirm] (user enables biometric)
 * or [dismiss] (user keeps the silent DEVICE_CREDENTIAL fallback) clears it.
 *
 * Ownership of the master key bytes stays in [MasterKeyVault]. This signal
 * never holds the key — [confirm] reads it from the vault at invocation time
 * and enrols it under [EnrolmentKind.BIOMETRIC], replacing the
 * DEVICE_CREDENTIAL blob `AuthRepositoryImpl.login()` already wrote.
 */
class BiometricEnrolmentSignal(
    private val masterKeyVault: MasterKeyVault,
    private val masterKeyStore: MasterKeyStore,
    private val logger: FoldioLogger,
) {

    private val _pending = MutableStateFlow(false)

    /**
     * `true` while the dialog should be visible. App.kt observes this and
     * renders [com.plcoding.foldio.auth.presentation.biometric.BiometricEnrolmentDialog]
     * as a root overlay when set.
     */
    val pending: StateFlow<Boolean> = _pending.asStateFlow()

    /**
     * Idempotent. Flips [pending] to `true`. Called from
     * [com.plcoding.foldio.auth.presentation.login.LoginViewModel] after a
     * successful login when biometric hardware is available and no BIOMETRIC
     * enrolment is yet on file.
     */
    fun requestOffer() {
        _pending.value = true
    }

    /**
     * User accepted the prompt. Reads the master key from the vault and
     * enrols it under BIOMETRIC, replacing whatever (DEVICE_CREDENTIAL) entry
     * `login()` wrote. Failure is non-fatal — the existing DEVICE_CREDENTIAL
     * fallback remains so cold-start auto-unwrap still works.
     */
    suspend fun confirm() {
        try {
            val masterKey = masterKeyVault.get() ?: run {
                logger.warn(LOG_TAG, "confirm() called with empty vault — dismissing offer")
                return
            }
            masterKeyStore.enroll(masterKey, EnrolmentKind.BIOMETRIC)
        } catch (cancellation: CancellationException) {
            // Never swallow coroutine cancellation — let the caller's scope unwind.
            throw cancellation
        } catch (e: BiometricUnwrapException) {
            logger.warn(LOG_TAG, "Biometric enrolment cancelled / failed: ${e.reason}")
            // Non-fatal — DEVICE_CREDENTIAL stays in place so the user can
            // retry from Settings later.
        } catch (t: Throwable) {
            // CancellationException would already be caught above, but keep the
            // explicit re-throw defensive against future subclasses that bypass
            // the standard CancellationException hierarchy.
            if (t is CancellationException) throw t
            logger.error(LOG_TAG, "Unexpected error during biometric enrolment", t)
        } finally {
            _pending.value = false
        }
    }

    /**
     * User declined the prompt. Just clears the signal. The
     * DEVICE_CREDENTIAL enrolment that `AuthRepositoryImpl.login()` wrote
     * earlier remains, so cold-start unlock still works silently.
     */
    fun dismiss() {
        _pending.value = false
    }

    private companion object {
        const val LOG_TAG = "BiometricEnrolmentSignal"
    }
}
