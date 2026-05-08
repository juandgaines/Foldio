package com.plcoding.foldio.auth.presentation.register

import com.plcoding.foldio.auth.domain.AuthValidator
import com.plcoding.foldio.auth.domain.PasswordRuleResult
import com.plcoding.foldio.core.presentation.util.UiText

/**
 * Create Account screen state.
 *
 * Figma's Create Account screen (node 1:906) does NOT have a confirm-password
 * field — it relies on the live password-rules checklist to guide the user,
 * so [confirmPassword] / [isConfirmPasswordVisible] / [confirmPasswordError]
 * have been removed per delta REG-CONFIRM-1.
 *
 * [passwordRules] is a derived snapshot of the five
 * [com.plcoding.foldio.auth.domain.PasswordRule]s evaluated against the
 * current password. The ViewModel keeps it in sync on every
 * [RegisterAction.OnPasswordChange].
 */
data class RegisterState(
    val email: String = "",
    val password: String = "",
    val isPasswordVisible: Boolean = false,
    val isLoading: Boolean = false,
    val isOffline: Boolean = false,
    val emailError: UiText? = null,
    val passwordError: UiText? = null,
    val passwordRules: List<PasswordRuleResult> = AuthValidator.evaluatePasswordRules(""),
    /**
     * FIX-LOOP-5 — gates the actual register API call on a confirmation
     * dialog ("Have you saved your passphrase?"). Flipped true when the user
     * taps the Create Account CTA; flipped false when they confirm or
     * dismiss the dialog.
     */
    val showPassphraseSavedDialog: Boolean = false,
) {
    /**
     * True when the form is valid enough to enable the Create Account CTA.
     * Per delta REG-CTA-1: all 5 password rules must pass AND email must be
     * non-blank AND the ViewModel is not already loading AND not offline.
     */
    val isFormValid: Boolean
        get() = !isLoading &&
            !isOffline &&
            email.isNotBlank() &&
            passwordRules.all { it.passed }
}
