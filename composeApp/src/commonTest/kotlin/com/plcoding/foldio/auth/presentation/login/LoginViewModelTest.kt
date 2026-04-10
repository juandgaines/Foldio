package com.plcoding.foldio.auth.presentation.login

import com.plcoding.foldio.auth.domain.AuthInfo
import com.plcoding.foldio.auth.test.FakeAuthRepository
import com.plcoding.foldio.auth.test.FakeNetworkObserver
import com.plcoding.foldio.auth.test.assertResourceEquals
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.Result
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.error_invalid_credentials
import foldio.composeapp.generated.resources.error_invalid_email
import foldio.composeapp.generated.resources.error_password_requirements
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
class LoginViewModelTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private val validEmail = "user@example.com"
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
    ) = LoginViewModel(
        authRepository = authRepository,
        networkObserver = networkObserver,
    )

    // --- Initial state -------------------------------------------------------

    @Test
    fun `initial state is empty with no errors and online`() {
        val viewModel = createViewModel()

        val state = viewModel.state.value
        assertEquals("", state.email)
        assertEquals("", state.password)
        assertFalse(state.isPasswordVisible)
        assertFalse(state.isLoading)
        assertFalse(state.isOffline)
        assertNull(state.emailError)
        assertNull(state.passwordError)
        assertNull(state.inlineError)
    }

    // --- OnEmailChange -------------------------------------------------------

    @Test
    fun `OnEmailChange updates email and clears errors`() {
        val viewModel = createViewModel()

        // Put the VM into an error state first so we can verify clearing.
        viewModel.onAction(LoginAction.OnEmailChange("bad"))
        viewModel.onAction(LoginAction.OnPasswordChange("short"))
        viewModel.onAction(LoginAction.OnLoginClick)
        assertResourceEquals(Res.string.error_invalid_email, viewModel.state.value.emailError)

        viewModel.onAction(LoginAction.OnEmailChange("user@example.com"))

        val state = viewModel.state.value
        assertEquals("user@example.com", state.email)
        assertNull(state.emailError)
        assertNull(state.inlineError)
    }

    // --- OnPasswordChange ----------------------------------------------------

    @Test
    fun `OnPasswordChange updates password and clears errors`() {
        val viewModel = createViewModel()

        viewModel.onAction(LoginAction.OnEmailChange("user@example.com"))
        viewModel.onAction(LoginAction.OnPasswordChange("short"))
        viewModel.onAction(LoginAction.OnLoginClick)

        viewModel.onAction(LoginAction.OnPasswordChange("MyP@ssw0rd1"))

        val state = viewModel.state.value
        assertEquals("MyP@ssw0rd1", state.password)
        assertNull(state.passwordError)
        assertNull(state.inlineError)
    }

    // --- OnTogglePasswordVisibility ------------------------------------------

    @Test
    fun `OnTogglePasswordVisibility flips isPasswordVisible`() {
        val viewModel = createViewModel()

        assertFalse(viewModel.state.value.isPasswordVisible)

        viewModel.onAction(LoginAction.OnTogglePasswordVisibility)
        assertTrue(viewModel.state.value.isPasswordVisible)

        viewModel.onAction(LoginAction.OnTogglePasswordVisibility)
        assertFalse(viewModel.state.value.isPasswordVisible)
    }

    // --- OnLoginClick: validation failures -----------------------------------

    @Test
    fun `OnLoginClick with invalid email sets emailError and makes no API call`() {
        val repository = FakeAuthRepository()
        val viewModel = createViewModel(authRepository = repository)

        viewModel.onAction(LoginAction.OnEmailChange("not-an-email"))
        viewModel.onAction(LoginAction.OnPasswordChange(validPassword))
        viewModel.onAction(LoginAction.OnLoginClick)

        assertResourceEquals(Res.string.error_invalid_email, viewModel.state.value.emailError)
        assertEquals(0, repository.loginCallCount)
    }

    @Test
    fun `OnLoginClick with invalid password sets passwordError and makes no API call`() {
        val repository = FakeAuthRepository()
        val viewModel = createViewModel(authRepository = repository)

        viewModel.onAction(LoginAction.OnEmailChange(validEmail))
        viewModel.onAction(LoginAction.OnPasswordChange("short"))
        viewModel.onAction(LoginAction.OnLoginClick)

        assertResourceEquals(
            Res.string.error_password_requirements,
            viewModel.state.value.passwordError,
        )
        assertEquals(0, repository.loginCallCount)
    }

    // --- OnLoginClick while offline ------------------------------------------

    @Test
    fun `OnLoginClick while offline makes no API call`() = runTest {
        val repository = FakeAuthRepository()
        val networkObserver = FakeNetworkObserver(initial = false)
        val viewModel = createViewModel(
            authRepository = repository,
            networkObserver = networkObserver,
        )

        // sanity: state reflects offline
        runCurrent()
        assertTrue(viewModel.state.value.isOffline)

        viewModel.onAction(LoginAction.OnEmailChange(validEmail))
        viewModel.onAction(LoginAction.OnPasswordChange(validPassword))
        viewModel.onAction(LoginAction.OnLoginClick)
        runCurrent()

        assertEquals(0, repository.loginCallCount)
    }

    // --- OnLoginClick happy path ---------------------------------------------

    @Test
    fun `OnLoginClick happy path emits LoginSuccess and toggles loading`() = runTest {
        val repository = FakeAuthRepository().apply {
            nextLoginResult = Result.Success(
                AuthInfo("acc", "ref", "u1"),
            )
        }
        val viewModel = createViewModel(authRepository = repository)
        val emitted = mutableListOf<LoginEvent>()
        val job = launch { viewModel.events.toList(emitted) }

        viewModel.onAction(LoginAction.OnEmailChange(validEmail))
        viewModel.onAction(LoginAction.OnPasswordChange(validPassword))
        viewModel.onAction(LoginAction.OnLoginClick)
        runCurrent()

        val state = viewModel.state.value
        assertFalse(state.isLoading)
        assertNull(state.emailError)
        assertNull(state.passwordError)
        assertNull(state.inlineError)
        assertEquals(1, repository.loginCallCount)
        assertEquals(validEmail, repository.lastLoginEmail)
        assertEquals(validPassword, repository.lastLoginPassword)
        assertEquals(1, emitted.size)
        assertEquals(LoginEvent.LoginSuccess, emitted.first())

        job.cancel()
    }

    // --- OnLoginClick UNAUTHORIZED (anti-enumeration) ------------------------

    @Test
    fun `OnLoginClick UNAUTHORIZED sets inline and password error and emits no event`() =
        runTest {
            val repository = FakeAuthRepository().apply {
                nextLoginResult = Result.Failure(DataError.Remote.UNAUTHORIZED)
            }
            val viewModel = createViewModel(authRepository = repository)
            val emitted = mutableListOf<LoginEvent>()
            val job = launch { viewModel.events.toList(emitted) }

            viewModel.onAction(LoginAction.OnEmailChange(validEmail))
            viewModel.onAction(LoginAction.OnPasswordChange(validPassword))
            viewModel.onAction(LoginAction.OnLoginClick)
            runCurrent()

            val state = viewModel.state.value
            assertResourceEquals(Res.string.error_invalid_credentials, state.inlineError)
            assertResourceEquals(Res.string.error_invalid_credentials, state.passwordError)
            assertTrue(emitted.none { it is LoginEvent.ShowError })

            job.cancel()
        }

    // --- OnLoginClick NOT_FOUND (anti-enumeration) ---------------------------

    @Test
    fun `OnLoginClick NOT_FOUND maps to same inline credential error as UNAUTHORIZED`() =
        runTest {
            val repository = FakeAuthRepository().apply {
                nextLoginResult = Result.Failure(DataError.Remote.NOT_FOUND)
            }
            val viewModel = createViewModel(authRepository = repository)
            val emitted = mutableListOf<LoginEvent>()
            val job = launch { viewModel.events.toList(emitted) }

            viewModel.onAction(LoginAction.OnEmailChange(validEmail))
            viewModel.onAction(LoginAction.OnPasswordChange(validPassword))
            viewModel.onAction(LoginAction.OnLoginClick)
            runCurrent()

            val state = viewModel.state.value
            assertResourceEquals(Res.string.error_invalid_credentials, state.inlineError)
            assertResourceEquals(Res.string.error_invalid_credentials, state.passwordError)
            assertTrue(emitted.none { it is LoginEvent.ShowError })

            job.cancel()
        }

    // --- OnLoginClick SERVER_ERROR -------------------------------------------

    @Test
    fun `OnLoginClick SERVER_ERROR emits retryable ShowError`() = runTest {
        val repository = FakeAuthRepository().apply {
            nextLoginResult = Result.Failure(DataError.Remote.SERVER_ERROR)
        }
        val viewModel = createViewModel(authRepository = repository)
        val emitted = mutableListOf<LoginEvent>()
        val job = launch { viewModel.events.toList(emitted) }

        viewModel.onAction(LoginAction.OnEmailChange(validEmail))
        viewModel.onAction(LoginAction.OnPasswordChange(validPassword))
        viewModel.onAction(LoginAction.OnLoginClick)
        runCurrent()

        val errors = emitted.filterIsInstance<LoginEvent.ShowError>()
        assertEquals(1, errors.size)
        assertTrue(errors.first().isRetryable)

        job.cancel()
    }

    // --- OnLoginClick BAD_REQUEST --------------------------------------------

    @Test
    fun `OnLoginClick BAD_REQUEST emits non-retryable ShowError`() = runTest {
        val repository = FakeAuthRepository().apply {
            nextLoginResult = Result.Failure(DataError.Remote.BAD_REQUEST)
        }
        val viewModel = createViewModel(authRepository = repository)
        val emitted = mutableListOf<LoginEvent>()
        val job = launch { viewModel.events.toList(emitted) }

        viewModel.onAction(LoginAction.OnEmailChange(validEmail))
        viewModel.onAction(LoginAction.OnPasswordChange(validPassword))
        viewModel.onAction(LoginAction.OnLoginClick)
        runCurrent()

        val errors = emitted.filterIsInstance<LoginEvent.ShowError>()
        assertEquals(1, errors.size)
        assertFalse(errors.first().isRetryable)

        job.cancel()
    }

    // --- OnDismissInlineError ------------------------------------------------

    @Test
    fun `OnDismissInlineError clears inlineError`() = runTest {
        val repository = FakeAuthRepository().apply {
            nextLoginResult = Result.Failure(DataError.Remote.UNAUTHORIZED)
        }
        val viewModel = createViewModel(authRepository = repository)

        viewModel.onAction(LoginAction.OnEmailChange(validEmail))
        viewModel.onAction(LoginAction.OnPasswordChange(validPassword))
        viewModel.onAction(LoginAction.OnLoginClick)
        runCurrent()
        assertResourceEquals(Res.string.error_invalid_credentials, viewModel.state.value.inlineError)

        viewModel.onAction(LoginAction.OnDismissInlineError)

        assertNull(viewModel.state.value.inlineError)
    }

    // --- NetworkObserver transitions -----------------------------------------

    @Test
    fun `NetworkObserver offline then online updates state isOffline`() = runTest {
        val networkObserver = FakeNetworkObserver(initial = true)
        val viewModel = createViewModel(networkObserver = networkObserver)

        runCurrent()
        assertFalse(viewModel.state.value.isOffline)

        networkObserver.setConnected(false)
        runCurrent()
        assertTrue(viewModel.state.value.isOffline)

        networkObserver.setConnected(true)
        runCurrent()
        assertFalse(viewModel.state.value.isOffline)
    }

    // --- OnRegisterClick / OnForgotPasswordClick -----------------------------

    @Test
    fun `OnRegisterClick emits NavigateToRegister`() = runTest {
        val viewModel = createViewModel()
        val emitted = mutableListOf<LoginEvent>()
        val job = launch { viewModel.events.toList(emitted) }

        viewModel.onAction(LoginAction.OnRegisterClick)
        runCurrent()

        assertEquals(1, emitted.size)
        assertEquals(LoginEvent.NavigateToRegister, emitted.first())

        job.cancel()
    }

    @Test
    fun `OnForgotPasswordClick emits NavigateToForgotPassword`() = runTest {
        val viewModel = createViewModel()
        val emitted = mutableListOf<LoginEvent>()
        val job = launch { viewModel.events.toList(emitted) }

        viewModel.onAction(LoginAction.OnForgotPasswordClick)
        runCurrent()

        assertEquals(1, emitted.size)
        assertEquals(LoginEvent.NavigateToForgotPassword, emitted.first())

        job.cancel()
    }
}
