package com.plcoding.foldio.auth.presentation.onboarding

import com.plcoding.foldio.auth.test.FakeOnboardingPreferences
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
class OnboardingViewModelTest {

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
        preferences: FakeOnboardingPreferences = FakeOnboardingPreferences(),
    ) = OnboardingViewModel(onboardingPreferences = preferences)

    @Test
    fun `initial state has currentPage 0 totalPages 3 and not last page`() = runTest {
        val viewModel = createViewModel()

        val state = viewModel.state.value

        assertEquals(0, state.currentPage)
        assertEquals(3, state.totalPages)
        assertFalse(state.isLastPage)
    }

    @Test
    fun `OnNextClick increments currentPage and emits GoToPage event when not on last page`() =
        runTest {
            val viewModel = createViewModel()
            val emitted = mutableListOf<OnboardingEvent>()
            val job = launch { viewModel.events.toList(emitted) }

            viewModel.onAction(OnboardingAction.OnNextClick)
            runCurrent()

            assertEquals(1, viewModel.state.value.currentPage)
            assertFalse(viewModel.state.value.isLastPage)
            assertEquals(1, emitted.size)
            assertEquals(OnboardingEvent.GoToPage(1), emitted.first())

            job.cancel()
        }

    @Test
    fun `OnPageChange to last page sets currentPage and isLastPage true`() = runTest {
        val viewModel = createViewModel()

        viewModel.onAction(OnboardingAction.OnPageChange(2))

        assertEquals(2, viewModel.state.value.currentPage)
        assertTrue(viewModel.state.value.isLastPage)
    }

    @Test
    fun `OnGetStartedClick persists onboarding flag and emits NavigateToLogin`() = runTest {
        val preferences = FakeOnboardingPreferences()
        val viewModel = createViewModel(preferences)
        val emitted = mutableListOf<OnboardingEvent>()
        val job = launch { viewModel.events.toList(emitted) }

        viewModel.onAction(OnboardingAction.OnGetStartedClick)
        runCurrent()

        assertEquals(1, preferences.markCallCount)
        assertTrue(preferences.isOnboardingComplete())
        assertEquals(1, emitted.size)
        assertEquals(OnboardingEvent.NavigateToLogin, emitted.first())

        job.cancel()
    }

    @Test
    fun `OnSkipClick persists onboarding flag and emits NavigateToLogin AC-001-056-and-057`() =
        runTest {
            val preferences = FakeOnboardingPreferences()
            val viewModel = createViewModel(preferences)
            val emitted = mutableListOf<OnboardingEvent>()
            val job = launch { viewModel.events.toList(emitted) }

            viewModel.onAction(OnboardingAction.OnSkipClick)
            runCurrent()

            assertEquals(1, preferences.markCallCount)
            assertTrue(preferences.isOnboardingComplete())
            assertEquals(1, emitted.size)
            assertEquals(OnboardingEvent.NavigateToLogin, emitted.first())

            job.cancel()
        }
}
