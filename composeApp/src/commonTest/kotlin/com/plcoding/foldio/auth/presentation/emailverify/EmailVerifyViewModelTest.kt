package com.plcoding.foldio.auth.presentation.emailverify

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
import kotlinx.coroutines.test.runCurrent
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
 * UPG-001-008 / -014 / -015 — pin the post-register Pending state + resend
 * cooldown contract. (The deep-link verify result is no longer a stage of this
 * screen; it surfaces as a Login banner — see LoginViewModelTest.)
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
        repository: FakeAuthRepository = FakeAuthRepository(),
    ) = EmailVerifyViewModel(
        email = email,
        authRepository = repository,
    )

    // --- UPG-001-008: created with email --> Pending copy carries the email ----

    @Test
    fun `constructed with email exposes it in state`() {
        val viewModel = createViewModel(email = "user@example.com")

        assertEquals("user@example.com", viewModel.state.value.email)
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
                repository = repository,
            )
            // Drain events — ResendConfirmed is sent on a rendezvous channel, so
            // without a receiver the resend coroutine suspends before it starts
            // the cooldown ticker.
            val job = launch { viewModel.events.toList(mutableListOf()) }

            // First resend goes through. runCurrent (not advanceUntilIdle) so the
            // cooldown ticker starts but virtual time doesn't skip past it.
            viewModel.onAction(EmailVerifyAction.OnResendClick)
            runCurrent()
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
            runCurrent()
            assertEquals(2, repository.resendVerificationCallCount)
            assertEquals("user@example.com", repository.lastResendVerificationEmail)

            job.cancel()
        }

    @Test
    fun `OnDismissResendBanner clears banner without ending cooldown`() =
        runTest(dispatcher) {
            val repository = FakeAuthRepository().apply {
                nextResendVerificationResult = Result.Success(Unit)
            }
            val viewModel = createViewModel(repository = repository)
            val job = launch { viewModel.events.toList(mutableListOf()) }

            viewModel.onAction(EmailVerifyAction.OnResendClick)
            runCurrent()
            assertTrue(viewModel.state.value.showResendBanner)
            assertTrue(viewModel.state.value.isResendOnCooldown)

            // Dismissing the banner only hides the banner — the cooldown timer
            // keeps running so the user can't spam resend.
            viewModel.onAction(EmailVerifyAction.OnDismissResendBanner)
            assertFalse(viewModel.state.value.showResendBanner)
            assertTrue(viewModel.state.value.isResendOnCooldown)

            job.cancel()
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

    // --- Back-to-login navigation ----------------------------------------------

    @Test
    fun `OnBackToLoginClick emits NavigateToLogin`() = runTest(dispatcher) {
        val viewModel = createViewModel()
        val emitted = mutableListOf<EmailVerifyEvent>()
        val job = launch { viewModel.events.toList(emitted) }

        viewModel.onAction(EmailVerifyAction.OnBackToLoginClick)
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
