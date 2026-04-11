package com.plcoding.foldio.auth.domain

/**
 * The five password policy rules enforced by the auth domain. These are
 * business rules (they describe what the server will accept), so they live
 * in the domain layer. The UI references them to render a live checklist
 * but does NOT define them.
 *
 * Rule order matches the canonical order from
 * `docs/design-cache/auth-pixel-delta.md` REG-RULES-1 / GAP-1:
 * length, lowercase, uppercase, digit, special character.
 */
enum class PasswordRule {
    /** Password must contain at least 9 characters. */
    MinLength,

    /** Password must contain at least one lowercase letter. */
    Lowercase,

    /** Password must contain at least one uppercase letter. */
    Uppercase,

    /** Password must contain at least one digit. */
    Digit,

    /** Password must contain at least one non-alphanumeric character. */
    Special,
}

/**
 * Outcome of evaluating a single [PasswordRule] against a candidate password.
 * Consumed by the UI to render a checklist (check mark for [passed] == true,
 * close icon for [passed] == false).
 */
data class PasswordRuleResult(
    val rule: PasswordRule,
    val passed: Boolean,
)

object AuthValidator {

    private val EMAIL_REGEX = Regex("^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$")
    private const val MIN_PASSWORD_LENGTH = 9

    fun validateEmail(email: String): Boolean {
        return email.isNotBlank() && EMAIL_REGEX.matches(email)
    }

    /**
     * Evaluates every [PasswordRule] against [password] and returns the
     * per-rule result in canonical order. This is the single source of
     * truth for password rules in the app — [validatePassword] is
     * reimplemented in terms of this function so there is no risk of
     * drift between the boolean check used by ViewModels and the
     * checklist displayed by the UI.
     */
    fun evaluatePasswordRules(password: String): List<PasswordRuleResult> = listOf(
        PasswordRuleResult(
            rule = PasswordRule.MinLength,
            passed = password.length >= MIN_PASSWORD_LENGTH,
        ),
        PasswordRuleResult(
            rule = PasswordRule.Lowercase,
            passed = password.any { it.isLowerCase() },
        ),
        PasswordRuleResult(
            rule = PasswordRule.Uppercase,
            passed = password.any { it.isUpperCase() },
        ),
        PasswordRuleResult(
            rule = PasswordRule.Digit,
            passed = password.any { it.isDigit() },
        ),
        PasswordRuleResult(
            rule = PasswordRule.Special,
            passed = password.any { !it.isLetterOrDigit() },
        ),
    )

    /**
     * True when every password rule passes. Kept for backwards compatibility
     * with existing ViewModel callers (LoginViewModel, RegisterViewModel,
     * ResetPasswordViewModel) which only need a single boolean.
     */
    fun validatePassword(password: String): Boolean {
        return evaluatePasswordRules(password).all { it.passed }
    }

    fun validatePasswordsMatch(password: String, confirmPassword: String): Boolean {
        return password == confirmPassword && password.isNotBlank()
    }
}
