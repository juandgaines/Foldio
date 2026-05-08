package com.plcoding.foldio.auth.presentation.passwordchangeconfirm

import com.plcoding.foldio.auth.domain.AuthError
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
import kotlin.test.assertTrue

/**
 * UPG-001-042 / -043 / -044 — sessionless password change confirm via deep link.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class PasswordChangeConfirmViewModelTest {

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
        token: String?,
        repository: FakeAuthRepository = FakeAuthRepository(),
    ) = PasswordChangeConfirmViewModel(
        token = token,
        authRepository = repository,
    )

    // --- UPG-001-042: token --> auto confirm + Success state ------------------

    @Test
    fun `onStart with token calls confirmPasswordChange exactly once`() = runTest {
        val repository = FakeAuthRepository().apply {
            nextConfirmPasswordChangeResult = Result.Success(Unit)
        }
        val viewModel = createViewModel(token = "tok-1", repository = repository)

        viewModel.onStart()
        runCurrent()

        assertEquals(1, repository.confirmPasswordChangeCallCount)
        assertEquals("tok-1", repository.lastConfirmPasswordChangeToken)
    }

    @Test
    fun `onStart is idempotent across multiple invocations`() = runTest {
        val repository = FakeAuthRepository().apply {
            nextConfirmPasswordChangeResult = Result.Success(Unit)
        }
        val viewModel = createViewModel(token = "tok-1", repository = repository)

        viewModel.onStart()
        viewModel.onStart()
        viewModel.onStart()
        runCurrent()

        assertEquals(1, repository.confirmPasswordChangeCallCount)
    }

    @Test
    fun `success transitions to Success stage and OnSignInClick emits NavigateToLogin`() =
        runTest {
            val repository = FakeAuthRepository().apply {
                nextConfirmPasswordChangeResult = Result.Success(Unit)
            }
            val viewModel = createViewModel(token = "tok-1", repository = repository)
            val emitted = mutableListOf<PasswordChangeConfirmEvent>()
            val job = launch { viewModel.events.toList(emitted) }

            viewModel.onStart()
            runCurrent()

            assertEquals(
                PasswordChangeConfirmState.Stage.Success,
                viewModel.state.value.stage,
            )

            viewModel.onAction(PasswordChangeConfirmAction.OnSignInClick)
            runCurrent()

            assertTrue(emitted.any { it is PasswordChangeConfirmEvent.NavigateToLogin })

            job.cancel()
        }

    // --- UPG-001-043: null/empty token --> InvalidToken without API call ------

    @Test
    fun `onStart with null token shows InvalidToken and skips API call`() = runTest {
        val repository = FakeAuthRepository()
        val viewModel = createViewModel(token = null, repository = repository)

        viewModel.onStart()
        runCurrent()

        assertEquals(0, repository.confirmPasswordChangeCallCount)
        assertEquals(
            PasswordChangeConfirmState.Stage.InvalidToken,
            viewModel.state.value.stage,
        )
    }

    @Test
    fun `onStart with blank token shows InvalidToken and skips API call`() = runTest {
        val repository = FakeAuthRepository()
        val viewModel = createViewModel(token = "   ", repository = repository)

        viewModel.onStart()
        runCurrent()

        assertEquals(0, repository.confirmPasswordChangeCallCount)
        assertEquals(
            PasswordChangeConfirmState.Stage.InvalidToken,
            viewModel.state.value.stage,
        )
    }

    // --- UPG-001-044: InvalidPasswordChangeToken --> InvalidToken state -------

    @Test
    fun `InvalidPasswordChangeToken response transitions to InvalidToken`() = runTest {
        val repository = FakeAuthRepository().apply {
            nextConfirmPasswordChangeResult =
                Result.Failure(AuthError.InvalidPasswordChangeToken)
        }
        val viewModel = createViewModel(token = "bad-token", repository = repository)

        viewModel.onStart()
        runCurrent()

        assertEquals(
            PasswordChangeConfirmState.Stage.InvalidToken,
            viewModel.state.value.stage,
        )
    }

    // --- Generic error: lands in Error stage and emits ShowError --------------

    @Test
    fun `SERVER_ERROR transitions to Error stage and emits retryable ShowError`() = runTest {
        val repository = FakeAuthRepository().apply {
            nextConfirmPasswordChangeResult = Result.Failure(DataError.Remote.SERVER_ERROR)
        }
        val viewModel = createViewModel(token = "tok-1", repository = repository)
        val emitted = mutableListOf<PasswordChangeConfirmEvent>()
        val job = launch { viewModel.events.toList(emitted) }

        viewModel.onStart()
        runCurrent()

        assertEquals(
            PasswordChangeConfirmState.Stage.Error,
            viewModel.state.value.stage,
        )
        val errors = emitted.filterIsInstance<PasswordChangeConfirmEvent.ShowError>()
        assertEquals(1, errors.size)
        assertTrue(errors.first().isRetryable)

        job.cancel()
    }

    // --- Retry restarts the confirm call --------------------------------------

    @Test
    fun `OnRetryClick re-fires confirmPasswordChange`() = runTest {
        val repository = FakeAuthRepository().apply {
            nextConfirmPasswordChangeResult = Result.Failure(DataError.Remote.SERVER_ERROR)
        }
        val viewModel = createViewModel(token = "tok-1", repository = repository)

        viewModel.onStart()
        runCurrent()
        assertEquals(1, repository.confirmPasswordChangeCallCount)

        repository.nextConfirmPasswordChangeResult = Result.Success(Unit)
        viewModel.onAction(PasswordChangeConfirmAction.OnRetryClick)
        runCurrent()

        assertEquals(2, repository.confirmPasswordChangeCallCount)
        assertEquals(
            PasswordChangeConfirmState.Stage.Success,
            viewModel.state.value.stage,
        )
    }

    @Test
    fun `OnRequestNewLinkClick emits NavigateToLogin`() = runTest {
        val viewModel = createViewModel(token = null)
        val emitted = mutableListOf<PasswordChangeConfirmEvent>()
        val job = launch { viewModel.events.toList(emitted) }

        viewModel.onAction(PasswordChangeConfirmAction.OnRequestNewLinkClick)
        runCurrent()

        assertTrue(emitted.any { it is PasswordChangeConfirmEvent.NavigateToLogin })

        job.cancel()
    }
}
