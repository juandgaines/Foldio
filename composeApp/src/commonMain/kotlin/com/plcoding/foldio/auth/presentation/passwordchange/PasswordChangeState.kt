package com.plcoding.foldio.auth.presentation.passwordchange

import com.plcoding.foldio.auth.domain.AuthValidator
import com.plcoding.foldio.auth.domain.PasswordRuleResult
import com.plcoding.foldio.core.presentation.util.UiText

/**
 * State for [PasswordChangeScreen] (UPG-001 phase 1, authenticated).
 *
 * Single form: user enters current / new / confirm and submits. The backend
 * change is synchronous (no email-confirm step) — success surfaces as a
 * "Master password changed" snackbar and the screen pops back to Settings
 * (Figma 1642:10311), so there is no longer a "pending" stage.
 */
data class PasswordChangeState(
    val currentPassword: String = "",
    val newPassword: String = "",
    val confirmPassword: String = "",
    val isCurrentPasswordVisible: Boolean = false,
    val isNewPasswordVisible: Boolean = false,
    val isConfirmPasswordVisible: Boolean = false,
    // Seeded with the empty-string evaluation so the checklist is visible from
    // the start (all failing), matching the Register screen.
    val passwordRules: List<PasswordRuleResult> = AuthValidator.evaluatePasswordRules(""),
    val passwordsMatch: Boolean = false,
    val currentPasswordError: UiText? = null,
    val newPasswordError: UiText? = null,
    val confirmPasswordError: UiText? = null,
    val inlineError: UiText? = null,
    val isLoading: Boolean = false,
    val isOffline: Boolean = false,
    /**
     * FIX-LOOP-5 — confirmation gate before the password-change API call.
     * Same "Have you saved your passphrase?" dialog as registration: the master
     * key cannot be recovered once the new wrappedMasterKey lands.
     */
    val showPassphraseSavedDialog: Boolean = false,
) {

    /**
     * UPG-001-045 / -046 / -047: CTA enabled only when current is non-empty,
     * new passes the 5-rule checklist, and confirm matches new.
     */
    val isFormValid: Boolean
        get() = currentPassword.isNotBlank() &&
                passwordRules.isNotEmpty() &&
                passwordRules.all { it.passed } &&
                passwordsMatch
}
