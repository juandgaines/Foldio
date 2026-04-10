package com.plcoding.foldio.auth.presentation.passwordreset

import com.plcoding.foldio.auth.domain.AuthValidator
import com.plcoding.foldio.auth.domain.PasswordRuleResult
import com.plcoding.foldio.core.presentation.util.UiText

/**
 * Reset Password screen state (deep-link flow).
 *
 * [passwordRules] is recomputed on every [ResetPasswordAction.OnPasswordChange]
 * so the checklist stays in sync with the typed value. The CTA is enabled
 * only when [isFormValid] is true — every rule passes AND the two password
 * fields match (RP-CTA-1).
 */
data class ResetPasswordState(
    val token: String = "",
    val newPassword: String = "",
    val confirmPassword: String = "",
    val isPasswordVisible: Boolean = false,
    val isConfirmPasswordVisible: Boolean = false,
    val passwordError: UiText? = null,
    val confirmPasswordError: UiText? = null,
    val isLoading: Boolean = false,
    val isSuccess: Boolean = false,
    val isInvalidToken: Boolean = false,
    val passwordRules: List<PasswordRuleResult> = AuthValidator.evaluatePasswordRules(""),
) {
    val allRulesPass: Boolean
        get() = passwordRules.all { it.passed }

    /**
     * Tri-state password match indicator:
     * - null   → confirm field empty → hide the indicator (RP-MATCH-1)
     * - true   → passwords match     → green "Passwords match"
     * - false  → passwords differ    → red "Passwords do not match"
     */
    val passwordsMatch: Boolean?
        get() = when {
            confirmPassword.isEmpty() -> null
            newPassword == confirmPassword -> true
            else -> false
        }

    val isFormValid: Boolean
        get() = !isLoading &&
            !isInvalidToken &&
            allRulesPass &&
            passwordsMatch == true
}
