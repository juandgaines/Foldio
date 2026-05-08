package com.plcoding.foldio.auth.presentation.passwordchange

import com.plcoding.foldio.auth.domain.PasswordRuleResult
import com.plcoding.foldio.core.presentation.util.UiText

/**
 * State machine for [PasswordChangeScreen] (UPG-001 phase 1, authenticated).
 *
 * Two stages:
 * - [Stage.Form]    — user enters current / new / confirm and submits.
 * - [Stage.Pending] — server returned 202; we show "Check your email to confirm".
 */
data class PasswordChangeState(
    val currentPassword: String = "",
    val newPassword: String = "",
    val confirmPassword: String = "",
    val isCurrentPasswordVisible: Boolean = false,
    val isNewPasswordVisible: Boolean = false,
    val isConfirmPasswordVisible: Boolean = false,
    val passwordRules: List<PasswordRuleResult> = emptyList(),
    val passwordsMatch: Boolean = false,
    val currentPasswordError: UiText? = null,
    val newPasswordError: UiText? = null,
    val confirmPasswordError: UiText? = null,
    val inlineError: UiText? = null,
    val isLoading: Boolean = false,
    val isOffline: Boolean = false,
    val stage: Stage = Stage.Form,
    /**
     * FIX-LOOP-5 — confirmation gate before the password-change API call.
     * Same "Have you saved your passphrase?" dialog as registration.
     */
    val showPassphraseSavedDialog: Boolean = false,
) {
    enum class Stage { Form, Pending }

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
