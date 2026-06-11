package com.plcoding.foldio.auth.presentation.register

import com.plcoding.foldio.auth.domain.EmailVerificationSignal
import com.plcoding.foldio.auth.domain.EmailVerifyOutcome
import com.plcoding.foldio.auth.domain.PasswordRule
import com.plcoding.foldio.auth.test.FakeAuthRepository
import com.plcoding.foldio.auth.test.FakeNetworkObserver
import com.plcoding.foldio.auth.test.assertResourceEquals
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.Result
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.error_email_already_registered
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
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class RegisterViewModelTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private val validEmail = "new@example.com"
    private val validPassword = "MyP@ssw0rd1"

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun createViewModel(
        authRepository: FakeAuthRepository = FakeAuthRepository(),
        networkObserver: FakeNetworkObserver = FakeNetworkObserver(initial = true),
        emailVerificationSignal: EmailVerificationSignal = EmailVerificationSignal(authRepository),
    ) = RegisterViewModel(
        authRepository = authRepository,
        emailVerificationSignal = emailVerificationSignal,
        networkObserver = networkObserver,
    )

    // --- Initial state -------------------------------------------------------

    @Test
    fun `initial state is empty with all password rules failing and form invalid`() {
        val viewModel = createViewModel()

        val state = viewModel.state.value
        assertEquals("", state.email)
        assertEquals("", state.password)
        assertEquals(5, state.passwordRules.size)
        assertTrue(state.passwordRules.all { !it.passed })
        assertFalse(state.isFormValid)
    }

    // --- OnPasswordChange: short password -----------------------------------

    @Test
    fun `OnPasswordChange short password keeps MinLength failing but other rules pass`() {
        val viewModel = createViewModel()

        viewModel.onAction(RegisterAction.OnPasswordChange("Pass1!"))

        val rules = viewModel.state.value.passwordRules.associate { it.rule to it.passed }
        // "Pass1!" = 6 chars → MinLength (needs 9) fails; lowercase/uppercase/digit/special pass.
        assertEquals(false, rules[PasswordRule.MinLength])
        assertEquals(true, rules[PasswordRule.Lowercase])
        assertEquals(true, rules[PasswordRule.Uppercase])
        assertEquals(true, rules[PasswordRule.Digit])
        assertEquals(true, rules[PasswordRule.Special])
        assertFalse(viewModel.state.value.isFormValid)
    }

    // --- OnPasswordChange: valid password + email --------------------------

    @Test
    fun `OnPasswordChange and OnEmailChange together produce isFormValid true`() {
        val viewModel = createViewModel()

        viewModel.onAction(RegisterAction.OnPasswordChange(validPassword))
        assertTrue(viewModel.state.value.passwordRules.all { it.passed })
        // email + confirm passphrase still empty
        assertFalse(viewModel.state.value.isFormValid)

        viewModel.onAction(RegisterAction.OnEmailChange(validEmail))
        // #227: confirm passphrase still empty → not yet valid
        assertFalse(viewModel.state.value.isFormValid)

        viewModel.onAction(RegisterAction.OnConfirmPasswordChange(validPassword))
        assertTrue(viewModel.state.value.isFormValid)
    }

    // --- #227: confirm passphrase must match the passphrase -----------------

    @Test
    fun `OnConfirmPasswordChange mismatch keeps isFormValid false`() {
        val viewModel = createViewModel()

        viewModel.onAction(RegisterAction.OnEmailChange(validEmail))
        viewModel.onAction(RegisterAction.OnPasswordChange(validPassword))
        viewModel.onAction(RegisterAction.OnConfirmPasswordChange("different!1A"))

        assertFalse(viewModel.state.value.isFormValid)
    }

    // --- OnRegisterClick blocked when !isFormValid --------------------------

    @Test
    fun `OnRegisterClick while form invalid makes no API call`() = runTest {
        val repository = FakeAuthRepository()
        val viewModel = createViewModel(authRepository = repository)

        // blank email + valid password → still invalid
        viewModel.onAction(RegisterAction.OnPasswordChange(validPassword))
        viewModel.onAction(RegisterAction.OnRegisterClick)
        runCurrent()

        assertEquals(0, repository.registerCallCount)
    }

    // --- UPG-001-007: PendingVerification --> Pending banner signal + Registered ---
    // The dedicated email-verify screen was removed; the ZK flow returns 202
    // PENDING_VERIFICATION, so the VM pushes an EmailVerifyOutcome.Pending(email)
    // to the signal (rendered as a banner on Login) and emits Registered to
    // navigate back to Login.

    @Test
    fun `OnRegisterClick happy path pushes Pending signal and emits Registered`() = runTest {
        val repository = FakeAuthRepository().apply {
            nextRegisterResult = Result.Success(
                com.plcoding.foldio.auth.domain.RegisterResult.PendingVerification(
                    email = validEmail,
                ),
            )
        }
        val signal = EmailVerificationSignal(repository)
        val viewModel = createViewModel(
            authRepository = repository,
            emailVerificationSignal = signal,
        )
        val emitted = mutableListOf<RegisterEvent>()
        val job = launch { viewModel.events.toList(emitted) }

        viewModel.onAction(RegisterAction.OnEmailChange(validEmail))
        viewModel.onAction(RegisterAction.OnPasswordChange(validPassword))
        viewModel.onAction(RegisterAction.OnConfirmPasswordChange(validPassword))
        viewModel.onAction(RegisterAction.OnRegisterClick)
        // #227 + FIX-LOOP-5: clear the passphrase-saved confirmation gate so the
        // register API call actually fires.
        viewModel.onAction(RegisterAction.OnPassphraseSavedConfirm)
        runCurrent()

        assertFalse(viewModel.state.value.isLoading)
        assertEquals(1, repository.registerCallCount)
        assertEquals(validEmail, repository.lastRegisterEmail)
        assertEquals(validPassword, repository.lastRegisterPassword)

        assertEquals(EmailVerifyOutcome.Pending(validEmail), signal.outcome.value)
        assertTrue(emitted.any { it is RegisterEvent.Registered })

        job.cancel()
    }

    // --- UPG-001-019: AuthError.EmailConflict --> inline emailError, no nav --

    @Test
    fun `OnRegisterClick AuthError EmailConflict sets emailError and emits no nav`() = runTest {
        val repository = FakeAuthRepository().apply {
            nextRegisterResult = Result.Failure(
                com.plcoding.foldio.auth.domain.AuthError.EmailConflict,
            )
        }
        val viewModel = createViewModel(authRepository = repository)
        val emitted = mutableListOf<RegisterEvent>()
        val job = launch { viewModel.events.toList(emitted) }

        viewModel.onAction(RegisterAction.OnEmailChange(validEmail))
        viewModel.onAction(RegisterAction.OnPasswordChange(validPassword))
        viewModel.onAction(RegisterAction.OnConfirmPasswordChange(validPassword))
        viewModel.onAction(RegisterAction.OnRegisterClick)
        // #227 + FIX-LOOP-5: clear the passphrase-saved confirmation gate so the
        // register API call actually fires.
        viewModel.onAction(RegisterAction.OnPassphraseSavedConfirm)
        runCurrent()

        assertResourceEquals(
            Res.string.error_email_already_registered,
            viewModel.state.value.emailError,
        )
        assertTrue(emitted.none { it is RegisterEvent.Registered })
        assertTrue(emitted.none { it is RegisterEvent.ShowError })

        job.cancel()
    }

    // --- OnRegisterClick 409 CONFLICT (REG-ERR-1) ---------------------------

    @Test
    fun `OnRegisterClick CONFLICT sets emailError and emits no ShowError`() = runTest {
        val repository = FakeAuthRepository().apply {
            nextRegisterResult = Result.Failure(DataError.Remote.CONFLICT)
        }
        val viewModel = createViewModel(authRepository = repository)
        val emitted = mutableListOf<RegisterEvent>()
        val job = launch { viewModel.events.toList(emitted) }

        viewModel.onAction(RegisterAction.OnEmailChange(validEmail))
        viewModel.onAction(RegisterAction.OnPasswordChange(validPassword))
        viewModel.onAction(RegisterAction.OnConfirmPasswordChange(validPassword))
        viewModel.onAction(RegisterAction.OnRegisterClick)
        // #227 + FIX-LOOP-5: clear the passphrase-saved confirmation gate so the
        // register API call actually fires.
        viewModel.onAction(RegisterAction.OnPassphraseSavedConfirm)
        runCurrent()

        assertResourceEquals(
            Res.string.error_email_already_registered,
            viewModel.state.value.emailError,
        )
        assertTrue(emitted.none { it is RegisterEvent.ShowError })

        job.cancel()
    }

    // --- OnRegisterClick SERVER_ERROR ---------------------------------------

    @Test
    fun `OnRegisterClick SERVER_ERROR emits retryable ShowError`() = runTest {
        val repository = FakeAuthRepository().apply {
            nextRegisterResult = Result.Failure(DataError.Remote.SERVER_ERROR)
        }
        val viewModel = createViewModel(authRepository = repository)
        val emitted = mutableListOf<RegisterEvent>()
        val job = launch { viewModel.events.toList(emitted) }

        viewModel.onAction(RegisterAction.OnEmailChange(validEmail))
        viewModel.onAction(RegisterAction.OnPasswordChange(validPassword))
        viewModel.onAction(RegisterAction.OnConfirmPasswordChange(validPassword))
        viewModel.onAction(RegisterAction.OnRegisterClick)
        // #227 + FIX-LOOP-5: clear the passphrase-saved confirmation gate so the
        // register API call actually fires.
        viewModel.onAction(RegisterAction.OnPassphraseSavedConfirm)
        runCurrent()

        val errors = emitted.filterIsInstance<RegisterEvent.ShowError>()
        assertEquals(1, errors.size)
        assertTrue(errors.first().isRetryable)

        job.cancel()
    }

    // --- OnLoginClick navigation --------------------------------------------

    @Test
    fun `OnLoginClick emits NavigateToLogin event`() = runTest {
        val viewModel = createViewModel()
        val emitted = mutableListOf<RegisterEvent>()
        val job = launch { viewModel.events.toList(emitted) }

        viewModel.onAction(RegisterAction.OnLoginClick)
        runCurrent()

        assertEquals(1, emitted.size)
        assertEquals(RegisterEvent.NavigateToLogin, emitted.first())

        job.cancel()
    }

    // --- NetworkObserver offline makes isFormValid false --------------------

    @Test
    fun `NetworkObserver offline transition makes isFormValid false even with valid input`() =
        runTest {
            val networkObserver = FakeNetworkObserver(initial = true)
            val viewModel = createViewModel(networkObserver = networkObserver)

            viewModel.onAction(RegisterAction.OnEmailChange(validEmail))
            viewModel.onAction(RegisterAction.OnPasswordChange(validPassword))
            viewModel.onAction(RegisterAction.OnConfirmPasswordChange(validPassword))
            runCurrent()
            assertTrue(viewModel.state.value.isFormValid)

            networkObserver.setConnected(false)
            runCurrent()

            val state = viewModel.state.value
            assertTrue(state.isOffline)
            assertFalse(state.isFormValid)
        }
}
