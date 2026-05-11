# Enrolment signal — post-login dialog plumbing

## The problem

After a successful login, `AuthRepository.login()` populates `MasterKeyVault.set()` and `SessionManager.setSession()`. Your root `MainViewModel.uiState` reactively flips to `LoggedInUnlocked` — and `App.kt`'s root collector immediately navigates to the home graph, popping `LoginScreen` off the back stack.

If the "Enable biometric unlock?" dialog state lives on `LoginViewModel`, by the time login success sets the "show prompt" flag, the screen owning that flag is **already gone**. The dialog never renders.

## The fix

Surface the dialog at the root composition (`App.kt`) so it overlays whatever screen the user has just landed on. `BiometricEnrolmentSignal` is the process-scoped plumbing.

## `BiometricEnrolmentSignal`

```kotlin
package com.<org>.<app>.auth.domain

import com.<org>.<app>.core.domain.crypto.BiometricUnwrapException
import com.<org>.<app>.core.domain.crypto.EnrolmentKind
import com.<org>.<app>.core.domain.crypto.MasterKeyStore
import com.<org>.<app>.core.domain.crypto.MasterKeyVault
import com.<org>.<app>.core.logging.AppLogger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class BiometricEnrolmentSignal(
    private val masterKeyVault: MasterKeyVault,
    private val masterKeyStore: MasterKeyStore,
    private val logger: AppLogger,
) {

    private val _pending = MutableStateFlow(false)

    /**
     * `true` while the dialog should be visible. App.kt observes this and
     * renders [BiometricEnrolmentDialog] as a root overlay when set.
     */
    val pending: StateFlow<Boolean> = _pending.asStateFlow()

    /**
     * Idempotent. Flips [pending] to `true`. Called from LoginViewModel after
     * a successful login when biometric hardware is available and no BIOMETRIC
     * enrolment is yet on file.
     */
    fun requestOffer() {
        _pending.value = true
    }

    /**
     * User accepted. Reads the master key from the vault and enrols it under
     * BIOMETRIC, replacing the DEVICE_CREDENTIAL entry login() wrote. Failure
     * is non-fatal — the DEVICE_CREDENTIAL fallback remains so cold-start
     * auto-unwrap still works.
     */
    suspend fun confirm() {
        try {
            val masterKey = masterKeyVault.get() ?: run {
                logger.warn(LOG_TAG, "confirm() called with empty vault — dismissing offer")
                return
            }
            masterKeyStore.enroll(masterKey, EnrolmentKind.BIOMETRIC)
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (e: BiometricUnwrapException) {
            logger.warn(LOG_TAG, "Biometric enrolment cancelled / failed: ${e.reason}")
            // Non-fatal — DEVICE_CREDENTIAL stays in place so the user can
            // retry from Settings later.
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            logger.error(LOG_TAG, "Unexpected error during biometric enrolment", t)
        } finally {
            _pending.value = false
        }
    }

    /**
     * User declined. Just clears the signal. The DEVICE_CREDENTIAL enrolment
     * remains so cold-start unlock still works silently.
     */
    fun dismiss() {
        _pending.value = false
    }

    private companion object {
        const val LOG_TAG = "BiometricEnrolmentSignal"
    }
}
```

## LoginViewModel hook

```kotlin
private fun handleLoginSuccess() {
    viewModelScope.launch {
        val canOfferBiometric = runCatching {
            masterKeyStore.isBiometricAvailable() &&
                masterKeyStore.enrolledKind() != EnrolmentKind.BIOMETRIC
        }.getOrDefault(false)
        if (canOfferBiometric) {
            biometricEnrolmentSignal.requestOffer()
        }
        // Navigation happens reactively via MainViewModel.uiState — no event needed.
    }
}
```

## App.kt root overlay

```kotlin
@Composable
fun App() {
    AppTheme {
        Column(Modifier.fillMaxSize()) {
            NavHost(/* ... */, Modifier.weight(1f))
            AppBottomBar(/* ... */)
        }

        // Root overlay — sits above all routes including the home graph.
        val signal: BiometricEnrolmentSignal = koinInject()
        val pending by signal.pending.collectAsStateWithLifecycle()
        if (pending) {
            val scope = rememberCoroutineScope()
            BiometricEnrolmentDialog(
                onEnable = { scope.launch { signal.confirm() } },
                onDismiss = { signal.dismiss() },
            )
        }
    }
}
```

## The dialog itself

Stateless DS wrapper — caller controls visibility via the signal.

```kotlin
@Composable
fun BiometricEnrolmentDialog(
    onEnable: () -> Unit,
    onDismiss: () -> Unit,
) {
    AppDialog(
        title = stringResource(R.string.biometric_enrol_title),
        body = stringResource(R.string.biometric_enrol_body),
        confirmText = stringResource(R.string.biometric_enrol_enable),
        cancelText = stringResource(R.string.biometric_enrol_decline),
        onConfirm = onEnable,
        onCancel = onDismiss,
    )
}
```

## Why a Koin `single` for the signal

The signal must outlive any single screen's ViewModel. Process scope is the only correct lifetime — anything narrower reintroduces the original bug (state cleared when login screen disposes).

```kotlin
// commonMain authModule
singleOf(::BiometricEnrolmentSignal)
```
