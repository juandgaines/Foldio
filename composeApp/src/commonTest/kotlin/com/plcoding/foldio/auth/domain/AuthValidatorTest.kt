package com.plcoding.foldio.auth.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Unit tests for [AuthValidator].
 *
 * Pins every business rule that the entire auth flow relies on:
 *   - Email format
 *   - Password policy (5 rules, canonical order)
 *   - Password confirmation matching
 *
 * These tests double as regression pins for the contract that
 * [AuthValidator.validatePassword] and [AuthValidator.evaluatePasswordRules]
 * always agree — a future change that drifts either function in isolation
 * will be caught here.
 */
class AuthValidatorTest {

    // region validateEmail

    @Test
    fun `validateEmail returns true for simple valid email`() {
        assertTrue(AuthValidator.validateEmail("user@example.com"))
    }

    @Test
    fun `validateEmail returns true for email with dot in local part`() {
        assertTrue(AuthValidator.validateEmail("first.last@example.co.uk"))
    }

    @Test
    fun `validateEmail returns true for email with plus tag and subdomain`() {
        assertTrue(AuthValidator.validateEmail("name+tag@subdomain.example.com"))
    }

    @Test
    fun `validateEmail returns false for empty string`() {
        assertFalse(AuthValidator.validateEmail(""))
    }

    @Test
    fun `validateEmail returns false for blank string`() {
        assertFalse(AuthValidator.validateEmail("   "))
    }

    @Test
    fun `validateEmail returns false for email missing at sign`() {
        assertFalse(AuthValidator.validateEmail("userexample.com"))
    }

    @Test
    fun `validateEmail returns false for email missing domain`() {
        assertFalse(AuthValidator.validateEmail("user@"))
    }

    @Test
    fun `validateEmail returns false for email missing TLD`() {
        assertFalse(AuthValidator.validateEmail("user@example"))
    }

    @Test
    fun `validateEmail returns false for email with leading whitespace`() {
        assertFalse(AuthValidator.validateEmail(" user@example.com"))
    }

    @Test
    fun `validateEmail returns false for email with trailing whitespace`() {
        assertFalse(AuthValidator.validateEmail("user@example.com "))
    }

    @Test
    fun `validateEmail returns false for email with two at signs`() {
        assertFalse(AuthValidator.validateEmail("user@@example.com"))
    }

    // endregion validateEmail

    // region evaluatePasswordRules

    @Test
    fun `evaluatePasswordRules returns all 5 rules in canonical order`() {
        val result = AuthValidator.evaluatePasswordRules("anything")
        assertEquals(5, result.size)
        assertEquals(PasswordRule.MinLength, result[0].rule)
        assertEquals(PasswordRule.Lowercase, result[1].rule)
        assertEquals(PasswordRule.Uppercase, result[2].rule)
        assertEquals(PasswordRule.Digit, result[3].rule)
        assertEquals(PasswordRule.Special, result[4].rule)
    }

    @Test
    fun `evaluatePasswordRules with empty string fails all 5 rules`() {
        val result = AuthValidator.evaluatePasswordRules("")
        assertFalse(result.single { it.rule == PasswordRule.MinLength }.passed)
        assertFalse(result.single { it.rule == PasswordRule.Lowercase }.passed)
        assertFalse(result.single { it.rule == PasswordRule.Uppercase }.passed)
        assertFalse(result.single { it.rule == PasswordRule.Digit }.passed)
        assertFalse(result.single { it.rule == PasswordRule.Special }.passed)
    }

    @Test
    fun `evaluatePasswordRules with Aa1! fails only MinLength`() {
        // 4 characters — fails length, passes the other 4 categories.
        val result = AuthValidator.evaluatePasswordRules("Aa1!")
        assertFalse(result.single { it.rule == PasswordRule.MinLength }.passed)
        assertTrue(result.single { it.rule == PasswordRule.Lowercase }.passed)
        assertTrue(result.single { it.rule == PasswordRule.Uppercase }.passed)
        assertTrue(result.single { it.rule == PasswordRule.Digit }.passed)
        assertTrue(result.single { it.rule == PasswordRule.Special }.passed)
    }

    @Test
    fun `evaluatePasswordRules with password only passes Lowercase`() {
        val result = AuthValidator.evaluatePasswordRules("password")
        // 8 chars < 9 min length
        assertFalse(result.single { it.rule == PasswordRule.MinLength }.passed)
        assertTrue(result.single { it.rule == PasswordRule.Lowercase }.passed)
        assertFalse(result.single { it.rule == PasswordRule.Uppercase }.passed)
        assertFalse(result.single { it.rule == PasswordRule.Digit }.passed)
        assertFalse(result.single { it.rule == PasswordRule.Special }.passed)
    }

    @Test
    fun `evaluatePasswordRules with PASSWORD1! passes everything except Lowercase`() {
        // 10 chars — passes length, no lowercase letter.
        val result = AuthValidator.evaluatePasswordRules("PASSWORD1!")
        assertTrue(result.single { it.rule == PasswordRule.MinLength }.passed)
        assertFalse(result.single { it.rule == PasswordRule.Lowercase }.passed)
        assertTrue(result.single { it.rule == PasswordRule.Uppercase }.passed)
        assertTrue(result.single { it.rule == PasswordRule.Digit }.passed)
        assertTrue(result.single { it.rule == PasswordRule.Special }.passed)
    }

    @Test
    fun `evaluatePasswordRules with canonical valid password passes all 5 rules`() {
        // 11 chars, mixed case, digit, special — the happy path.
        val result = AuthValidator.evaluatePasswordRules("MyP@ssw0rd1")
        assertTrue(result.single { it.rule == PasswordRule.MinLength }.passed)
        assertTrue(result.single { it.rule == PasswordRule.Lowercase }.passed)
        assertTrue(result.single { it.rule == PasswordRule.Uppercase }.passed)
        assertTrue(result.single { it.rule == PasswordRule.Digit }.passed)
        assertTrue(result.single { it.rule == PasswordRule.Special }.passed)
    }

    @Test
    fun `evaluatePasswordRules with ten lowercase chars passes MinLength and Lowercase only`() {
        val result = AuthValidator.evaluatePasswordRules("aaaaaaaaaa")
        assertTrue(result.single { it.rule == PasswordRule.MinLength }.passed)
        assertTrue(result.single { it.rule == PasswordRule.Lowercase }.passed)
        assertFalse(result.single { it.rule == PasswordRule.Uppercase }.passed)
        assertFalse(result.single { it.rule == PasswordRule.Digit }.passed)
        assertFalse(result.single { it.rule == PasswordRule.Special }.passed)
    }

    // endregion evaluatePasswordRules

    // region validatePassword <-> evaluatePasswordRules contract

    @Test
    fun `validatePassword returns false for empty string`() {
        assertFalse(AuthValidator.validatePassword(""))
    }

    @Test
    fun `validatePassword returns true for canonical valid password`() {
        assertTrue(AuthValidator.validatePassword("MyP@ssw0rd1"))
    }

    @Test
    fun `validatePassword returns false for password that is too short`() {
        // Satisfies every rule except MinLength.
        assertFalse(AuthValidator.validatePassword("Pass1!"))
    }

    @Test
    fun `validatePassword agrees with evaluatePasswordRules for empty password`() {
        val expected = AuthValidator.evaluatePasswordRules("").all { it.passed }
        assertEquals(expected, AuthValidator.validatePassword(""))
    }

    @Test
    fun `validatePassword agrees with evaluatePasswordRules for valid password`() {
        val expected = AuthValidator.evaluatePasswordRules("MyP@ssw0rd1").all { it.passed }
        assertEquals(expected, AuthValidator.validatePassword("MyP@ssw0rd1"))
    }

    @Test
    fun `validatePassword agrees with evaluatePasswordRules for partial password`() {
        val expected = AuthValidator.evaluatePasswordRules("Pass1!").all { it.passed }
        assertEquals(expected, AuthValidator.validatePassword("Pass1!"))
    }

    // endregion

    // region validatePasswordsMatch

    @Test
    fun `validatePasswordsMatch returns true for equal non-blank passwords`() {
        assertTrue(AuthValidator.validatePasswordsMatch("MyP@ssw0rd1", "MyP@ssw0rd1"))
    }

    @Test
    fun `validatePasswordsMatch returns false for equal blank passwords`() {
        // Two blank strings should NOT be considered matching.
        assertFalse(AuthValidator.validatePasswordsMatch("", ""))
    }

    @Test
    fun `validatePasswordsMatch returns false for different passwords`() {
        assertFalse(AuthValidator.validatePasswordsMatch("MyP@ssw0rd1", "MyP@ssw0rd2"))
    }

    @Test
    fun `validatePasswordsMatch returns false when first is blank and second is not`() {
        assertFalse(AuthValidator.validatePasswordsMatch("", "MyP@ssw0rd1"))
    }

    @Test
    fun `validatePasswordsMatch returns false when first is not blank and second is`() {
        assertFalse(AuthValidator.validatePasswordsMatch("MyP@ssw0rd1", ""))
    }

    // endregion validatePasswordsMatch
}
