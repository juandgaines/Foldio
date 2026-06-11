package com.plcoding.foldio.auth.presentation.register

import com.plcoding.foldio.auth.domain.AuthValidator
import com.plcoding.foldio.auth.domain.PasswordRuleResult
import com.plcoding.foldio.core.presentation.util.UiText

/**
 * Create Account screen state.
 *
 * The revised Figma Create Account screen (node 1935:13064) restores a
 * confirm-passphrase field below the passphrase + rules checklist; [confirmPassword]
 * must match [password] before the CTA enables (#227).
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
    val confirmPassword: String = "",
    val isConfirmPasswordVisible: Boolean = false,
    val emailError: UiText? = null,
    val passwordError: UiText? = null,
    val confirmPasswordError: UiText? = null,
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
     * #227: the confirm-passphrase must also be non-blank and match [password].
     */
    val isFormValid: Boolean
        get() = !isLoading &&
            !isOffline &&
            email.isNotBlank() &&
            passwordRules.all { it.passed } &&
            confirmPassword.isNotBlank() &&
            confirmPassword == password

    /** Drives the positive "Passphrases match" indicator under the confirm field. */
    val passphrasesMatch: Boolean
        get() = confirmPassword.isNotBlank() && confirmPassword == password
}
