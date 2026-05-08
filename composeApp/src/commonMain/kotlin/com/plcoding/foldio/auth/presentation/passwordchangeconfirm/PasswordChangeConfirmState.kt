package com.plcoding.foldio.auth.presentation.passwordchangeconfirm

/**
 * State machine for [PasswordChangeConfirmScreen] (UPG-001 phase 2, sessionless deep link).
 *
 * The screen is invoked exclusively via deep link — there is no manual user input.
 * The ViewModel calls `authRepository.confirmPasswordChange(token)` automatically
 * and renders one of four terminal stages.
 */
data class PasswordChangeConfirmState(
    val stage: Stage = Stage.InProgress,
) {
    enum class Stage {
        /** Initial — calling `/auth/password-change/confirm`. */
        InProgress,

        /** UPG-001-042 — 204 returned, session cleared, route to Login. */
        Success,

        /**
         * UPG-001-043 / -044 — INVALID_PASSWORD_CHANGE_TOKEN OR malformed token
         * never made it to the server. Same UI; offers "Request a new link" CTA.
         */
        InvalidToken,

        /** Generic remote error (5xx, network) — offers retry. */
        Error,
    }
}
