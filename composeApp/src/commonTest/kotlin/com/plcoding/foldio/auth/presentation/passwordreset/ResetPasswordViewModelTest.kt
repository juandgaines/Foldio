package com.plcoding.foldio.auth.presentation.passwordreset

import com.plcoding.foldio.auth.domain.PasswordRule
import com.plcoding.foldio.auth.test.FakeAuthRepository
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.Result
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class ResetPasswordViewModelTest {

    private val dispatcher = UnconfinedTestDispatcher()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun createViewModel(
        token: String? = "valid-token",
        authRepository: FakeAuthRepository = FakeAuthRepository(),
    ) = ResetPasswordViewModel(
        token = token,
        authRepository = authRepository,
    )

    // --- Constructor ---------------------------------------------------------

    @Test
    fun `constructor with null token marks state as invalid immediately AC-001-051`() {
        val viewModel = createViewModel(token = null)

        val state = viewModel.state.value
        assertTrue(state.isInvalidToken)
        assertEquals("", state.token)
    }

    @Test
    fun `constructor with blank token marks state as invalid`() {
        val viewModel = createViewModel(token = "   ")

        assertTrue(viewModel.state.value.isInvalidToken)
    }

    @Test
    fun `constructor with valid token populates token and leaves state valid`() {
        val viewModel = createViewModel(token = "abc-123")

        val state = viewModel.state.value
        assertFalse(state.isInvalidToken)
        assertEquals("abc-123", state.token)
    }

    // --- OnPasswordChange ----------------------------------------------------

    @Test
    fun `OnPasswordChange updates password and re-evaluates passwordRules`() {
        val viewModel = createViewModel()

        viewModel.onAction(ResetPasswordAction.OnPasswordChange("Pass1!"))

        val state = viewModel.state.value
        assertEquals("Pass1!", state.newPassword)
        val byRule = state.passwordRules.associate { it.rule to it.passed }
        // "Pass1!" is 6 chars → MinLength (needs 9) fails; everything else passes.
        assertEquals(false, byRule[PasswordRule.MinLength])
        assertEquals(true, byRule[PasswordRule.Lowercase])
        assertEquals(true, byRule[PasswordRule.Uppercase])
        assertEquals(true, byRule[PasswordRule.Digit])
        assertEquals(true, byRule[PasswordRule.Special])
        assertFalse(state.allRulesPass)
    }

    // --- OnConfirmPasswordChange + passwordsMatch ----------------------------

    @Test
    fun `OnConfirmPasswordChange updates confirmPassword and derives match indicator`() {
        val viewModel = createViewModel()

        viewModel.onAction(ResetPasswordAction.OnPasswordChange("MyP@ssw0rd1"))
        viewModel.onAction(ResetPasswordAction.OnConfirmPasswordChange("MyP@ssw0rd1"))

        val state = viewModel.state.value
        assertEquals("MyP@ssw0rd1", state.confirmPassword)
        assertEquals(true, state.passwordsMatch)
    }

    @Test
    fun `passwordsMatch is null when confirm is empty and false when differing`() {
        val viewModel = createViewModel()

        viewModel.onAction(ResetPasswordAction.OnPasswordChange("MyP@ssw0rd1"))
        // empty confirm → null indicator
        assertNull(viewModel.state.value.passwordsMatch)

        viewModel.onAction(ResetPasswordAction.OnConfirmPasswordChange("Different1!"))
        assertEquals(false, viewModel.state.value.passwordsMatch)
    }

    // --- Submit happy path ---------------------------------------------------

    @Test
    fun `OnSubmitClick happy path emits ResetSuccess and NavigateToLogin`() = runTest {
        val repository = FakeAuthRepository().apply {
            nextConfirmPasswordResetResult = Result.Success(Unit)
        }
        val viewModel = createViewModel(authRepository = repository)
        val emitted = mutableListOf<ResetPasswordEvent>()
        val job = launch { viewModel.events.toList(emitted) }

        viewModel.onAction(ResetPasswordAction.OnPasswordChange("MyP@ssw0rd1"))
        viewModel.onAction(ResetPasswordAction.OnConfirmPasswordChange("MyP@ssw0rd1"))
        viewModel.onAction(ResetPasswordAction.OnSubmitClick)
        runCurrent()

        val state = viewModel.state.value
        assertTrue(state.isSuccess)
        assertFalse(state.isLoading)
        assertEquals(1, repository.confirmPasswordResetCallCount)
        assertEquals("valid-token", repository.lastConfirmPasswordResetToken)
        assertEquals("MyP@ssw0rd1", repository.lastConfirmPasswordResetNewPassword)
        assertEquals(2, emitted.size)
        assertEquals(ResetPasswordEvent.ResetSuccess, emitted[0])
        assertEquals(ResetPasswordEvent.NavigateToLogin, emitted[1])

        job.cancel()
    }

    // --- Submit BAD_REQUEST = expired token (AC-001-038) ---------------------

    @Test
    fun `OnSubmitClick BAD_REQUEST sets isInvalidToken true and emits no ShowError`() = runTest {
        val repository = FakeAuthRepository().apply {
            nextConfirmPasswordResetResult = Result.Failure(DataError.Remote.BAD_REQUEST)
        }
        val viewModel = createViewModel(authRepository = repository)
        val emitted = mutableListOf<ResetPasswordEvent>()
        val job = launch { viewModel.events.toList(emitted) }

        viewModel.onAction(ResetPasswordAction.OnPasswordChange("MyP@ssw0rd1"))
        viewModel.onAction(ResetPasswordAction.OnConfirmPasswordChange("MyP@ssw0rd1"))
        viewModel.onAction(ResetPasswordAction.OnSubmitClick)
        runCurrent()

        val state = viewModel.state.value
        assertTrue(state.isInvalidToken)
        assertFalse(state.isSuccess)
        assertTrue(emitted.none { it is ResetPasswordEvent.ShowError })

        job.cancel()
    }

    // --- Submit SERVER_ERROR -------------------------------------------------

    @Test
    fun `OnSubmitClick SERVER_ERROR emits ShowError`() = runTest {
        val repository = FakeAuthRepository().apply {
            nextConfirmPasswordResetResult = Result.Failure(DataError.Remote.SERVER_ERROR)
        }
        val viewModel = createViewModel(authRepository = repository)
        val emitted = mutableListOf<ResetPasswordEvent>()
        val job = launch { viewModel.events.toList(emitted) }

        viewModel.onAction(ResetPasswordAction.OnPasswordChange("MyP@ssw0rd1"))
        viewModel.onAction(ResetPasswordAction.OnConfirmPasswordChange("MyP@ssw0rd1"))
        viewModel.onAction(ResetPasswordAction.OnSubmitClick)
        runCurrent()

        assertFalse(viewModel.state.value.isInvalidToken)
        assertFalse(viewModel.state.value.isSuccess)
        val showError = emitted.filterIsInstance<ResetPasswordEvent.ShowError>()
        assertEquals(1, showError.size)

        job.cancel()
    }

    // --- Submit blocked when !isFormValid -----------------------------------

    @Test
    fun `OnSubmitClick while !isFormValid makes no repository call`() = runTest {
        val repository = FakeAuthRepository()
        val viewModel = createViewModel(authRepository = repository)

        // Password too short → MinLength fails → isFormValid false.
        viewModel.onAction(ResetPasswordAction.OnPasswordChange("Short1!"))
        viewModel.onAction(ResetPasswordAction.OnConfirmPasswordChange("Short1!"))
        viewModel.onAction(ResetPasswordAction.OnSubmitClick)
        runCurrent()

        assertEquals(0, repository.confirmPasswordResetCallCount)
    }

    @Test
    fun `OnSubmitClick while passwords do not match makes no repository call`() = runTest {
        val repository = FakeAuthRepository()
        val viewModel = createViewModel(authRepository = repository)

        viewModel.onAction(ResetPasswordAction.OnPasswordChange("MyP@ssw0rd1"))
        viewModel.onAction(ResetPasswordAction.OnConfirmPasswordChange("Different1!"))
        viewModel.onAction(ResetPasswordAction.OnSubmitClick)
        runCurrent()

        assertEquals(0, repository.confirmPasswordResetCallCount)
    }
}
