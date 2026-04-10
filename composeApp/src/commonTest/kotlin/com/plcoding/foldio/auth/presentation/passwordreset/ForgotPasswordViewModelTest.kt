package com.plcoding.foldio.auth.presentation.passwordreset

import com.plcoding.foldio.auth.test.FakeAuthRepository
import com.plcoding.foldio.auth.test.FakeNetworkObserver
import com.plcoding.foldio.auth.test.assertResourceEquals
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.Result
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.error_invalid_email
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
class ForgotPasswordViewModelTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private val validEmail = "user@example.com"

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
    ) = ForgotPasswordViewModel(
        authRepository = authRepository,
        networkObserver = networkObserver,
    )

    // --- Initial state -------------------------------------------------------

    @Test
    fun `initial state is empty with isEmailSent false`() {
        val viewModel = createViewModel()

        val state = viewModel.state.value
        assertEquals("", state.email)
        assertFalse(state.isLoading)
        assertFalse(state.isEmailSent)
        assertNull(state.emailError)
    }

    // --- OnEmailChange -------------------------------------------------------

    @Test
    fun `OnEmailChange updates email and clears emailError`() {
        val viewModel = createViewModel()

        viewModel.onAction(ForgotPasswordAction.OnEmailChange("bad"))
        viewModel.onAction(ForgotPasswordAction.OnSubmitClick)
        assertResourceEquals(Res.string.error_invalid_email, viewModel.state.value.emailError)

        viewModel.onAction(ForgotPasswordAction.OnEmailChange(validEmail))

        assertEquals(validEmail, viewModel.state.value.email)
        assertNull(viewModel.state.value.emailError)
    }

    // --- OnSubmitClick invalid email ----------------------------------------

    @Test
    fun `OnSubmitClick with invalid email sets emailError and makes no API call`() = runTest {
        val repository = FakeAuthRepository()
        val viewModel = createViewModel(authRepository = repository)

        viewModel.onAction(ForgotPasswordAction.OnEmailChange("not-an-email"))
        viewModel.onAction(ForgotPasswordAction.OnSubmitClick)
        runCurrent()

        assertResourceEquals(Res.string.error_invalid_email, viewModel.state.value.emailError)
        assertEquals(0, repository.requestPasswordResetCallCount)
    }

    // --- OnSubmitClick while offline ----------------------------------------

    @Test
    fun `OnSubmitClick while offline makes no API call`() = runTest {
        val repository = FakeAuthRepository()
        val networkObserver = FakeNetworkObserver(initial = false)
        val viewModel = createViewModel(
            authRepository = repository,
            networkObserver = networkObserver,
        )

        runCurrent()
        viewModel.onAction(ForgotPasswordAction.OnEmailChange(validEmail))
        viewModel.onAction(ForgotPasswordAction.OnSubmitClick)
        runCurrent()

        assertEquals(0, repository.requestPasswordResetCallCount)
    }

    // --- OnSubmitClick happy path (anti-enumeration AC-001-033) -------------

    @Test
    fun `OnSubmitClick happy path sets isEmailSent and emits no ShowError`() = runTest {
        val repository = FakeAuthRepository().apply {
            nextRequestPasswordResetResult = Result.Success(Unit)
        }
        val viewModel = createViewModel(authRepository = repository)
        val emitted = mutableListOf<ForgotPasswordEvent>()
        val job = launch { viewModel.events.toList(emitted) }

        viewModel.onAction(ForgotPasswordAction.OnEmailChange(validEmail))
        viewModel.onAction(ForgotPasswordAction.OnSubmitClick)
        runCurrent()

        val state = viewModel.state.value
        assertTrue(state.isEmailSent)
        assertFalse(state.isLoading)
        assertEquals(1, repository.requestPasswordResetCallCount)
        assertEquals(validEmail, repository.lastRequestPasswordResetEmail)
        assertTrue(emitted.none { it is ForgotPasswordEvent.ShowError })

        job.cancel()
    }

    // --- OnSubmitClick NO_INTERNET (only surfacing path) --------------------

    @Test
    fun `OnSubmitClick NO_INTERNET failure emits retryable ShowError`() = runTest {
        val repository = FakeAuthRepository().apply {
            nextRequestPasswordResetResult = Result.Failure(DataError.Remote.NO_INTERNET)
        }
        val viewModel = createViewModel(authRepository = repository)
        val emitted = mutableListOf<ForgotPasswordEvent>()
        val job = launch { viewModel.events.toList(emitted) }

        viewModel.onAction(ForgotPasswordAction.OnEmailChange(validEmail))
        viewModel.onAction(ForgotPasswordAction.OnSubmitClick)
        runCurrent()

        assertFalse(viewModel.state.value.isEmailSent)
        val errors = emitted.filterIsInstance<ForgotPasswordEvent.ShowError>()
        assertEquals(1, errors.size)
        assertTrue(errors.first().isRetryable)

        job.cancel()
    }

    // --- OnBackToLoginClick --------------------------------------------------

    @Test
    fun `OnBackToLoginClick emits NavigateToLogin event`() = runTest {
        val viewModel = createViewModel()
        val emitted = mutableListOf<ForgotPasswordEvent>()
        val job = launch { viewModel.events.toList(emitted) }

        viewModel.onAction(ForgotPasswordAction.OnBackToLoginClick)
        runCurrent()

        assertEquals(1, emitted.size)
        assertEquals(ForgotPasswordEvent.NavigateToLogin, emitted.first())

        job.cancel()
    }
}
