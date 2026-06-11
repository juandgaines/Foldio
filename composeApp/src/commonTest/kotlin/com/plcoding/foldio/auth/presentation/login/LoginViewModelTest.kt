package com.plcoding.foldio.auth.presentation.login

import com.plcoding.foldio.auth.domain.AuthInfo
import com.plcoding.foldio.auth.domain.EmailVerificationSignal
import com.plcoding.foldio.auth.domain.EmailVerifyOutcome
import com.plcoding.foldio.auth.test.FakeAuthRepository
import com.plcoding.foldio.auth.test.FakeNetworkObserver
import com.plcoding.foldio.auth.test.assertResourceEquals
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.settings.domain.AutoLockTimeout
import com.plcoding.foldio.settings.domain.SettingsPreferences
import com.plcoding.foldio.settings.domain.ThemeMode
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.error_invalid_credentials
import foldio.composeapp.generated.resources.error_invalid_email
import foldio.composeapp.generated.resources.error_password_requirements
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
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
        masterKeyStore: com.plcoding.foldio.auth.test.FakeMasterKeyStore =
            com.plcoding.foldio.auth.test.FakeMasterKeyStore(biometricAvailable = false),
        masterKeyVault: com.plcoding.foldio.auth.test.FakeMasterKeyVault =
            com.plcoding.foldio.auth.test.FakeMasterKeyVault(),
        biometricEnrolmentSignal: com.plcoding.foldio.auth.domain.BiometricEnrolmentSignal =
            com.plcoding.foldio.auth.domain.BiometricEnrolmentSignal(
                masterKeyVault,
                masterKeyStore,
                com.plcoding.foldio.core.logging.KermitFoldioLogger(),
            ),
        emailVerificationSignal: EmailVerificationSignal = EmailVerificationSignal(authRepository),
        settingsPreferences: SettingsPreferences = FakeSettingsPreferencesForLogin(),
    ) = LoginViewModel(
        authRepository = authRepository,
        masterKeyStore = masterKeyStore,
        masterKeyVault = masterKeyVault,
        biometricEnrolmentSignal = biometricEnrolmentSignal,
        emailVerificationSignal = emailVerificationSignal,
        settingsPreferences = settingsPreferences,
        networkObserver = networkObserver,
    )

    /**
     * Minimal in-test [SettingsPreferences] — only the `userOptedOutOfBiometric`
     * flow is exercised by the LoginViewModel under test; the other fields are
     * stubbed to their defaults to keep the fake co-located with the test.
     */
    private class FakeSettingsPreferencesForLogin(
        biometricOptedOut: Boolean = false,
    ) : SettingsPreferences {
        private val biometricOptedOutFlow = MutableStateFlow(biometricOptedOut)
        override val themeMode: Flow<ThemeMode> = MutableStateFlow(ThemeMode.SYSTEM)
        override val autoLockTimeout: Flow<AutoLockTimeout> = MutableStateFlow(AutoLockTimeout.DEFAULT)
        override val userOptedOutOfBiometric: Flow<Boolean> = biometricOptedOutFlow
        override suspend fun setThemeMode(mode: ThemeMode) = Unit
        override suspend fun setAutoLockTimeout(timeout: AutoLockTimeout) = Unit
        override suspend fun setUserOptedOutOfBiometric(optedOut: Boolean) {
            biometricOptedOutFlow.value = optedOut
        }
    }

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
        assertNull(state.emailVerifyOutcome)
    }

    // --- Email-verification banner (from EmailVerificationSignal) -------------

    @Test
    fun `signal Success surfaces a Success verify outcome in state`() = runTest {
        val signal = EmailVerificationSignal(FakeAuthRepository())
        signal.set(EmailVerifyOutcome.Success)

        val viewModel = createViewModel(emailVerificationSignal = signal)
        runCurrent()

        assertEquals(EmailVerifyOutcome.Success, viewModel.state.value.emailVerifyOutcome)
    }

    @Test
    fun `signal Pending surfaces a Pending verify outcome carrying the email`() = runTest {
        val signal = EmailVerificationSignal(FakeAuthRepository())
        signal.set(EmailVerifyOutcome.Pending("new@example.com"))

        val viewModel = createViewModel(emailVerificationSignal = signal)
        runCurrent()

        assertEquals(
            EmailVerifyOutcome.Pending("new@example.com"),
            viewModel.state.value.emailVerifyOutcome,
        )
    }

    @Test
    fun `OnDismissVerifyBanner clears the outcome and consumes the signal`() = runTest {
        val signal = EmailVerificationSignal(FakeAuthRepository())
        signal.set(EmailVerifyOutcome.Failure)
        val viewModel = createViewModel(emailVerificationSignal = signal)
        runCurrent()
        assertEquals(EmailVerifyOutcome.Failure, viewModel.state.value.emailVerifyOutcome)

        viewModel.onAction(LoginAction.OnDismissVerifyBanner)
        runCurrent()

        assertNull(viewModel.state.value.emailVerifyOutcome)
        assertNull(signal.outcome.value)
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

    // UPG-001-066/-067: ForgotPassword flow removed; the corresponding
    // OnForgotPasswordClick / NavigateToForgotPassword test is intentionally
    // dropped — the password-change flow lives behind an authenticated session
    // (PasswordChangeScreen) and is covered by PasswordChangeViewModelTest.

    // --- isLoading is cleared after the login call completes -----------------

    @Test
    fun `OnLoginClick clears isLoading after the login call`() = runTest {
        val repository = FakeAuthRepository().apply {
            nextLoginResult = Result.Success(
                AuthInfo("acc", "ref", "u1"),
            )
        }
        val viewModel = createViewModel(authRepository = repository)

        viewModel.onAction(LoginAction.OnEmailChange(validEmail))
        viewModel.onAction(LoginAction.OnPasswordChange(validPassword))
        viewModel.onAction(LoginAction.OnLoginClick)
        runCurrent()

        assertFalse(viewModel.state.value.isLoading)
    }

    // --- FIX-LOOP-4 #28: biometric prompt is now a root-level overlay ---------
    //
    // The prompt used to live on LoginScreen, gated by a state flag on
    // LoginViewModel. After fix-loop-2, AuthRepositoryImpl's login() already
    // populates the vault + sets the session, so MainViewModel reactively
    // navigates to HomeGraph before LoginViewModel.handleLoginSuccess() can
    // set its old visibility flag. The fix is a process-wide
    // BiometricEnrolmentSignal that App.kt observes; LoginViewModel just
    // calls signal.requestOffer().

    @Test
    fun `successful login with biometric available and not enrolled requests offer on signal`() =
        runTest {
            val repository = FakeAuthRepository().apply {
                nextLoginResult = Result.Success(AuthInfo("acc", "ref", "u1"))
            }
            val masterKeyVault = com.plcoding.foldio.auth.test.FakeMasterKeyVault(
                initial = com.plcoding.foldio.core.domain.crypto.MasterKey(
                    ByteArray(com.plcoding.foldio.core.domain.crypto.MasterKey.BYTES) { 7 },
                ),
            )
            val store = com.plcoding.foldio.auth.test.FakeMasterKeyStore(
                biometricAvailable = true,
                enrolled = null,
            )
            val signal = com.plcoding.foldio.auth.domain.BiometricEnrolmentSignal(
                masterKeyVault,
                store,
                com.plcoding.foldio.core.logging.KermitFoldioLogger(),
            )
            val viewModel = createViewModel(
                authRepository = repository,
                masterKeyStore = store,
                masterKeyVault = masterKeyVault,
                biometricEnrolmentSignal = signal,
            )
            val emitted = mutableListOf<LoginEvent>()
            val job = launch { viewModel.events.toList(emitted) }

            viewModel.onAction(LoginAction.OnEmailChange(validEmail))
            viewModel.onAction(LoginAction.OnPasswordChange(validPassword))
            viewModel.onAction(LoginAction.OnLoginClick)
            runCurrent()

            assertTrue(signal.pending.value, "signal must be pending after successful login")
            // FIX-LOOP-4 #28: LoginSuccess is emitted unconditionally — App.kt
            // navigates to HomeGraph and the dialog overlays it.
            assertTrue(emitted.any { it is LoginEvent.LoginSuccess })

            job.cancel()
        }

    @Test
    fun `successful login without biometric available does not request offer`() = runTest {
        val repository = FakeAuthRepository().apply {
            nextLoginResult = Result.Success(AuthInfo("acc", "ref", "u1"))
        }
        val store = com.plcoding.foldio.auth.test.FakeMasterKeyStore(
            biometricAvailable = false,
            enrolled = null,
        )
        val vault = com.plcoding.foldio.auth.test.FakeMasterKeyVault(
            initial = com.plcoding.foldio.core.domain.crypto.MasterKey(
                ByteArray(com.plcoding.foldio.core.domain.crypto.MasterKey.BYTES) { 7 },
            ),
        )
        val signal = com.plcoding.foldio.auth.domain.BiometricEnrolmentSignal(
            vault,
            store,
            com.plcoding.foldio.core.logging.KermitFoldioLogger(),
        )
        val viewModel = createViewModel(
            authRepository = repository,
            masterKeyStore = store,
            masterKeyVault = vault,
            biometricEnrolmentSignal = signal,
        )
        val emitted = mutableListOf<LoginEvent>()
        val job = launch { viewModel.events.toList(emitted) }

        viewModel.onAction(LoginAction.OnEmailChange(validEmail))
        viewModel.onAction(LoginAction.OnPasswordChange(validPassword))
        viewModel.onAction(LoginAction.OnLoginClick)
        runCurrent()

        assertFalse(signal.pending.value, "signal must NOT be pending without biometric hw")
        assertTrue(emitted.any { it is LoginEvent.LoginSuccess })

        job.cancel()
    }

    // --- Phase 6c device triage — issue #1 ----------------------------------
    //
    // REGRESSION: before the fix, disabling biometric in Settings re-enrolled
    // the user as DEVICE_CREDENTIAL. The existing canOfferBiometric check
    // (`enrolledKind != BIOMETRIC`) then evaluated TRUE on the next login, so
    // the biometric prompt fired AGAIN despite the user's explicit "no" in
    // Settings. The fix added a `userOptedOutOfBiometric` preference; the
    // LoginViewModel must consult it before requesting the offer.

    @Test
    fun `successful login with biometric available but user opted out in settings does NOT request offer`() = runTest {
        val repository = FakeAuthRepository().apply {
            nextLoginResult = Result.Success(AuthInfo("acc", "ref", "u1"))
        }
        // Mirrors the post-Settings-disable state: BIOMETRIC hardware exists,
        // the persisted enrolment was flipped from BIOMETRIC → DEVICE_CREDENTIAL
        // so `enrolledKind != BIOMETRIC` is TRUE — the OLD `canOfferBiometric`
        // would have requested the offer in this configuration.
        val store = com.plcoding.foldio.auth.test.FakeMasterKeyStore(
            biometricAvailable = true,
            // Persisted enrolment kind after the user disables biometric in
            // Settings — re-enrolment as DEVICE_CREDENTIAL is what created the
            // bug, since `enrolledKind != BIOMETRIC` then evaluated TRUE.
            enrolledKindValue = com.plcoding.foldio.core.domain.crypto.EnrolmentKind.DEVICE_CREDENTIAL,
        )
        val vault = com.plcoding.foldio.auth.test.FakeMasterKeyVault(
            initial = com.plcoding.foldio.core.domain.crypto.MasterKey(
                ByteArray(com.plcoding.foldio.core.domain.crypto.MasterKey.BYTES) { 7 },
            ),
        )
        val signal = com.plcoding.foldio.auth.domain.BiometricEnrolmentSignal(
            vault,
            store,
            com.plcoding.foldio.core.logging.KermitFoldioLogger(),
        )
        val prefs = FakeSettingsPreferencesForLogin(biometricOptedOut = true)
        val viewModel = createViewModel(
            authRepository = repository,
            masterKeyStore = store,
            masterKeyVault = vault,
            biometricEnrolmentSignal = signal,
            settingsPreferences = prefs,
        )
        val emitted = mutableListOf<LoginEvent>()
        val job = launch { viewModel.events.toList(emitted) }

        viewModel.onAction(LoginAction.OnEmailChange(validEmail))
        viewModel.onAction(LoginAction.OnPasswordChange(validPassword))
        viewModel.onAction(LoginAction.OnLoginClick)
        runCurrent()

        // The decisive assertion: the signal must NOT be pending, because the
        // user has opted out in Settings. Without the fix this would be true.
        assertFalse(
            signal.pending.value,
            "biometric offer must NOT fire when the user opted out in Settings",
        )
        assertTrue(emitted.any { it is LoginEvent.LoginSuccess })

        job.cancel()
    }

    @Test
    fun `successful login with biometric available and user NOT opted out still requests offer`() = runTest {
        // Coverage for the happy path AFTER the fix — verifies that adding
        // the opt-out preference didn't suppress the offer for users who
        // never disabled it.
        val repository = FakeAuthRepository().apply {
            nextLoginResult = Result.Success(AuthInfo("acc", "ref", "u1"))
        }
        val store = com.plcoding.foldio.auth.test.FakeMasterKeyStore(
            biometricAvailable = true,
            enrolled = null,
        )
        val vault = com.plcoding.foldio.auth.test.FakeMasterKeyVault(
            initial = com.plcoding.foldio.core.domain.crypto.MasterKey(
                ByteArray(com.plcoding.foldio.core.domain.crypto.MasterKey.BYTES) { 7 },
            ),
        )
        val signal = com.plcoding.foldio.auth.domain.BiometricEnrolmentSignal(
            vault,
            store,
            com.plcoding.foldio.core.logging.KermitFoldioLogger(),
        )
        val prefs = FakeSettingsPreferencesForLogin(biometricOptedOut = false)
        val viewModel = createViewModel(
            authRepository = repository,
            masterKeyStore = store,
            masterKeyVault = vault,
            biometricEnrolmentSignal = signal,
            settingsPreferences = prefs,
        )
        val emitted = mutableListOf<LoginEvent>()
        val job = launch { viewModel.events.toList(emitted) }

        viewModel.onAction(LoginAction.OnEmailChange(validEmail))
        viewModel.onAction(LoginAction.OnPasswordChange(validPassword))
        viewModel.onAction(LoginAction.OnLoginClick)
        runCurrent()

        assertTrue(
            signal.pending.value,
            "biometric offer must still fire when biometric is available and not opted out",
        )
        assertTrue(emitted.any { it is LoginEvent.LoginSuccess })

        job.cancel()
    }
}
