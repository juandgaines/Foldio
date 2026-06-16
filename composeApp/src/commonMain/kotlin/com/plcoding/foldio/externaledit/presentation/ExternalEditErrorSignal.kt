package com.plcoding.foldio.externaledit.presentation

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Process-wide signal that an external edit/view open FAILED to produce
 * plaintext (warm-cache fetch or decrypt failed in `ExternalEditCoordinator`).
 *
 * Why global + consume-once (mirrors [com.plcoding.foldio.quotarecovery.presentation.QuotaRecoverySignal]):
 * the decrypt-on-open runs on the SAF binder thread *after* the editor is in the
 * foreground — i.e. while Foldio is backgrounded, so no screen ViewModel is
 * collecting. A `replay=0` flow would drop the event. Holding it in a
 * [StateFlow] lets [GlobalExternalEditErrorHost] pick it up when the user
 * returns to Foldio and show one snackbar, then [consume] it. The token is a
 * monotonic id so two consecutive failures both surface (the host keys on it).
 * No filename/PII is carried — the message is generic.
 *
 * Registered as a Koin `single` so it survives navigation.
 */
class ExternalEditErrorSignal {
    private val _token = MutableStateFlow<Long?>(null)
    val token: StateFlow<Long?> = _token.asStateFlow()

    private var seq = 0L

    /** Raise the "couldn't open for editing" snackbar request. */
    fun raiseOpenFailed() {
        seq += 1
        _token.value = seq
    }

    /** Clear the signal once the host has shown the snackbar. */
    fun consume() {
        _token.value = null
    }
}
