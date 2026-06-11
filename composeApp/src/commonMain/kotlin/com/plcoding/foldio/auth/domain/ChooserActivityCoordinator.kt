package com.plcoding.foldio.auth.domain

import kotlinx.coroutines.flow.MutableStateFlow

/**
 * Issue #260 — suppresses the auto-lock re-lock that would otherwise fire when
 * the app returns to the foreground after launching an OS chooser/picker for
 * **its own** operation (e.g. the upload file picker, or a SAF save-as for an
 * external edit).
 *
 * Background: when the app launches `ActivityResultContracts.OpenDocument` /
 * `OpenMultipleDocuments` (Android) or `UIDocumentPickerViewController` (iOS),
 * the host app is moved to the background while the system chooser is shown.
 * [com.plcoding.foldio.auth.data.AutoLockController] reacts to that background
 * and, depending on the configured `AutoLockTimeout`, re-locks the master-key
 * vault. With `IMMEDIATE` the vault is cleared the instant the chooser opens;
 * on return the root session gate routes to biometric unlock and the pick
 * result — and the upload it would have started — is dropped.
 *
 * Returning from a chooser the app itself launched must NOT cancel that
 * operation. This coordinator is a process-lifetime in-memory flag the picker
 * launch site raises before launching, and that the auto-lock observer consults
 * to SKIP the re-lock for that single background→foreground round-trip. The
 * flag is cleared after the pick result has been delivered (or the pick is
 * cancelled).
 *
 * Robustness against process death: the flag lives in memory only. If the OS
 * kills the app process while the chooser is open (low-memory), the flag is
 * lost — but so is the in-memory vault, so the normal cold-start lock path
 * (the root gate sees an empty vault and routes to unlock) still applies. That
 * is the correct and acceptable behaviour: a process death is genuinely a new
 * cold start, not an app-initiated chooser round-trip. We intentionally do NOT
 * persist this flag.
 *
 * Pure commonMain — no platform lifecycle dependency, so the same instance
 * serves Android and iOS. Thread-safe: backed by a [MutableStateFlow] whose
 * `value` reads/writes are atomic (the same pattern
 * [com.plcoding.foldio.core.domain.crypto.InMemoryMasterKeyVault] uses). The
 * flag is read on the lifecycle observer's coroutine and written from the UI
 * thread at picker-launch / result-delivery time.
 */
class ChooserActivityCoordinator {

    private val inFlight = MutableStateFlow(false)

    /** `true` while an app-initiated chooser/picker is open. */
    val isChooserInFlight: Boolean
        get() = inFlight.value

    /**
     * Raise the flag immediately before launching an app-initiated chooser. The
     * next background→foreground round-trip will be treated as part of the
     * app's own operation and will not trigger an auto-lock.
     */
    fun onChooserLaunched() {
        inFlight.value = true
    }

    /**
     * Lower the flag once the pick result has been consumed (delivered to the
     * caller, cancelled, or failed). After this returns, subsequent
     * backgrounds re-lock normally.
     */
    fun onChooserResultConsumed() {
        inFlight.value = false
    }
}
