package com.plcoding.foldio.auth.presentation.emailverify

import com.plcoding.foldio.auth.domain.AuthError
import com.plcoding.foldio.auth.test.FakeAuthRepository
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.Result
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * UPG-001-008 / -009 / -011 / -014 / -015 — pin the email verification state
 * machine and the resend cooldown contract.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class EmailVerifyViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun createViewModel(
        email: String? = "user@example.com",
        token: String? = null,
        repository: FakeAuthRepository = FakeAuthRepository(),
    ) = EmailVerifyViewModel(
        email = email,
        token = token,
        authRepository = repository,
    )

    // --- UPG-001-008: created with email but no token --> Pending stage ----------

    @Test
    fun `constructed with email and no token starts in Pending stage`() {
        val viewModel = createViewModel(email = "user@example.com", token = null)

        val state = viewModel.state.value
        assertEquals("user@example.com", state.email)
        assertEquals(EmailVerifyState.Stage.Pending, state.stage)
    }

    // --- UPG-001-009: token present --> verifying then Success ------------------

    @Test
    fun `onStart with token calls verifyEmail once and transitions Verifying then Success`() =
        runTest(dispatcher) {
            val repository = FakeAuthRepository().apply {
                nextVerifyEmailResult = Result.Success(Unit)
            }
            val viewModel = createViewModel(
                email = "user@example.com",
                token = "verif-token",
                repository = repository,
            )

            // Constructed with token --> initial stage is Verifying.
            assertEquals(EmailVerifyState.Stage.Verifying, viewModel.state.value.stage)

            viewModel.onStart()
            advanceUntilIdle()

            assertEquals(1, repository.verifyEmailCallCount)
            assertEquals("verif-token", repository.lastVerifyEmailToken)
            assertEquals(EmailVerifyState.Stage.Success, viewModel.state.value.stage)
        }

    @Test
    fun `onStart is idempotent so re-fired side effects make no second API call`() = runTest(dispatcher) {
        val repository = FakeAuthRepository().apply {
            nextVerifyEmailResult = Result.Success(Unit)
        }
        val viewModel = createViewModel(token = "tok", repository = repository)

        viewModel.onStart()
        viewModel.onStart()
        viewModel.onStart()
        advanceUntilIdle()

        assertEquals(1, repository.verifyEmailCallCount)
    }

    // --- UPG-001-011: token-invalid --> Error stage ----------------------------

    @Test
    fun `onStart with VerificationTokenInvalid transitions to Error`() = runTest(dispatcher) {
        val repository = FakeAuthRepository().apply {
            nextVerifyEmailResult = Result.Failure(AuthError.VerificationTokenInvalid)
        }
        val viewModel = createViewModel(token = "bad", repository = repository)

        viewModel.onStart()
        advanceUntilIdle()

        assertEquals(EmailVerifyState.Stage.Error, viewModel.state.value.stage)
    }

    @Test
    fun `onStart with non-token-failure also lands in Error and emits ShowError`() =
        runTest(dispatcher) {
            val repository = FakeAuthRepository().apply {
                nextVerifyEmailResult = Result.Failure(DataError.Remote.SERVER_ERROR)
            }
            val viewModel = createViewModel(token = "tok", repository = repository)
            val emitted = mutableListOf<EmailVerifyEvent>()
            val job = launch { viewModel.events.toList(emitted) }

            viewModel.onStart()
            advanceUntilIdle()

            assertEquals(EmailVerifyState.Stage.Error, viewModel.state.value.stage)
            val errors = emitted.filterIsInstance<EmailVerifyEvent.ShowError>()
            assertEquals(1, errors.size)
            assertTrue(errors.first().isRetryable)

            job.cancel()
        }

    // --- UPG-001-014 / FIX-LOOP-2 #2: resend cooldown semantics ---------------
    // Cooldown is 2 minutes (Figma `Verify Email — Pending (Cooldown 2:00)` 455:41).

    @Test
    fun `OnResendClick during cooldown is no-op and after 2 minutes elapses re-fires`() =
        runTest(dispatcher) {
            val repository = FakeAuthRepository().apply {
                nextResendVerificationResult = Result.Success(Unit)
            }
            val viewModel = createViewModel(
                email = "user@example.com",
                token = null,
                repository = repository,
            )

            // First resend goes through.
            viewModel.onAction(EmailVerifyAction.OnResendClick)
            advanceUntilIdle()
            assertEquals(1, repository.resendVerificationCallCount)
            assertTrue(viewModel.state.value.isResendOnCooldown)
            // FIX-LOOP-2 #2: success surfaces an inline banner (not a snackbar).
            assertTrue(viewModel.state.value.showResendBanner)

            // Second resend during cooldown is dropped.
            viewModel.onAction(EmailVerifyAction.OnResendClick)
            advanceTimeBy(1_000)
            assertEquals(1, repository.resendVerificationCallCount)
            assertTrue(viewModel.state.value.isResendOnCooldown)
            // Countdown ticker is updating cooldownRemaining as time elapses.
            assertNotNull(viewModel.state.value.cooldownRemaining)

            // Advance past the 2:00 cooldown.
            advanceTimeBy(2 * 60 * 1_000)
            advanceUntilIdle()
            assertFalse(viewModel.state.value.isResendOnCooldown)
            assertEquals(null, viewModel.state.value.cooldownRemaining)

            // Now resend works again.
            viewModel.onAction(EmailVerifyAction.OnResendClick)
            advanceUntilIdle()
            assertEquals(2, repository.resendVerificationCallCount)
            assertEquals("user@example.com", repository.lastResendVerificationEmail)
        }

    @Test
    fun `OnDismissResendBanner clears banner without ending cooldown`() =
        runTest(dispatcher) {
            val repository = FakeAuthRepository().apply {
                nextResendVerificationResult = Result.Success(Unit)
            }
            val viewModel = createViewModel(repository = repository)

            viewModel.onAction(EmailVerifyAction.OnResendClick)
            advanceUntilIdle()
            assertTrue(viewModel.state.value.showResendBanner)
            assertTrue(viewModel.state.value.isResendOnCooldown)

            // Dismissing the banner only hides the banner — the cooldown timer
            // keeps running so the user can't spam resend.
            viewModel.onAction(EmailVerifyAction.OnDismissResendBanner)
            assertFalse(viewModel.state.value.showResendBanner)
            assertTrue(viewModel.state.value.isResendOnCooldown)
        }

    // --- UPG-001-015: successful resend emits ResendConfirmed ------------------

    @Test
    fun `successful resend emits ResendConfirmed event`() = runTest(dispatcher) {
        val repository = FakeAuthRepository().apply {
            nextResendVerificationResult = Result.Success(Unit)
        }
        val viewModel = createViewModel(repository = repository)
        val emitted = mutableListOf<EmailVerifyEvent>()
        val job = launch { viewModel.events.toList(emitted) }

        viewModel.onAction(EmailVerifyAction.OnResendClick)
        advanceUntilIdle()

        // Capture before the cooldown advance to keep the assertion focused on the
        // confirmation event itself.
        assertTrue(emitted.any { it is EmailVerifyEvent.ResendConfirmed })

        job.cancel()
    }

    @Test
    fun `failed resend emits ShowError and does not enter cooldown`() = runTest(dispatcher) {
        val repository = FakeAuthRepository().apply {
            nextResendVerificationResult = Result.Failure(DataError.Remote.SERVER_ERROR)
        }
        val viewModel = createViewModel(repository = repository)
        val emitted = mutableListOf<EmailVerifyEvent>()
        val job = launch { viewModel.events.toList(emitted) }

        viewModel.onAction(EmailVerifyAction.OnResendClick)
        advanceUntilIdle()

        val errors = emitted.filterIsInstance<EmailVerifyEvent.ShowError>()
        assertEquals(1, errors.size)
        assertTrue(errors.first().isRetryable)
        assertFalse(viewModel.state.value.isResendOnCooldown)

        job.cancel()
    }

    // --- Sign-in / back-to-login navigation ------------------------------------

    @Test
    fun `OnSignInClick emits NavigateToLogin`() = runTest(dispatcher) {
        val viewModel = createViewModel()
        val emitted = mutableListOf<EmailVerifyEvent>()
        val job = launch { viewModel.events.toList(emitted) }

        viewModel.onAction(EmailVerifyAction.OnSignInClick)
        advanceUntilIdle()

        assertEquals(1, emitted.size)
        assertEquals(EmailVerifyEvent.NavigateToLogin, emitted.first())

        job.cancel()
    }

    @Test
    fun `OnResendClick with blank email is no-op`() = runTest(dispatcher) {
        val repository = FakeAuthRepository()
        val viewModel = createViewModel(email = "", repository = repository)

        viewModel.onAction(EmailVerifyAction.OnResendClick)
        advanceUntilIdle()

        assertEquals(0, repository.resendVerificationCallCount)
    }
}
