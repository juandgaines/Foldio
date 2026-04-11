package com.plcoding.foldio

import com.plcoding.foldio.auth.test.FakeOnboardingPreferences
import com.plcoding.foldio.auth.test.FakeSessionManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * Regression tests for BUG-001. Pin the [MainViewModel] contract so the root session
 * gate can never silently regress to composable-local `remember { mutableStateOf(...) }`
 * state owned by [App] — the existence of a unit-testable ViewModel IS the regression
 * guard.
 *
 * These tests use the shared auth test fakes ([FakeSessionManager] with its
 * BUG-001-added `initialIsHydrated` / `setLoggedIn` hooks, and [FakeOnboardingPreferences])
 * rather than mocks so the same file compiles for both Android and iOS commonTest.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModelTest {

    private val dispatcher = UnconfinedTestDispatcher()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `initial state is Loading`() = runTest {
        // Session manager reports NOT yet hydrated — the gate cannot decide routing
        // until SessionManagerImpl finishes its encrypted-storage read.
        val sessionManager = FakeSessionManager(initialIsHydrated = false)
        val prefs = FakeOnboardingPreferences(initialValue = false)

        val viewModel = MainViewModel(sessionManager, prefs)

        // `stateIn(WhileSubscribed)` returns `initialValue` until someone actively
        // collects — and we want that exact behavior here: a freshly-constructed
        // ViewModel, with no subscribers yet, must expose `Loading` via `.value` so
        // the root composable renders the loading indicator on first composition.
        assertEquals(MainUiState.Loading, viewModel.uiState.value)
    }

    @Test
    fun `ready state emits once both onboarding and session are hydrated`() = runTest {
        val sessionManager = FakeSessionManager(initialIsHydrated = true)
        val prefs = FakeOnboardingPreferences(initialValue = true)

        val viewModel = MainViewModel(sessionManager, prefs)

        val state = viewModel.uiState.first { it is MainUiState.Ready }

        assertIs<MainUiState.Ready>(state)
        assertFalse(state.isLoggedIn)
        assertTrue(state.isOnboardingComplete)
    }

    @Test
    fun `ready state reflects isLoggedIn from SessionManager`() = runTest {
        // Seed the fake with an access token so `isLoggedIn` starts as true.
        val sessionManager = FakeSessionManager(
            initialAccessToken = "access-token",
            initialIsHydrated = true,
        )
        val prefs = FakeOnboardingPreferences(initialValue = true)

        val viewModel = MainViewModel(sessionManager, prefs)

        val state = viewModel.uiState.first { it is MainUiState.Ready }

        assertIs<MainUiState.Ready>(state)
        assertTrue(state.isLoggedIn)
    }

    @Test
    fun `ready state reflects isOnboardingComplete from preferences`() = runTest {
        val sessionManager = FakeSessionManager(initialIsHydrated = true)
        val prefs = FakeOnboardingPreferences(initialValue = false)

        val viewModel = MainViewModel(sessionManager, prefs)

        val state = viewModel.uiState.first { it is MainUiState.Ready }

        assertIs<MainUiState.Ready>(state)
        assertFalse(state.isOnboardingComplete)
    }

    @Test
    fun `ready state updates when session flips from logged-in to logged-out`() = runTest {
        val sessionManager = FakeSessionManager(
            initialAccessToken = "access-token",
            initialIsHydrated = true,
        )
        val prefs = FakeOnboardingPreferences(initialValue = true)

        val viewModel = MainViewModel(sessionManager, prefs)

        // First settle: wait for the initial Ready emission with isLoggedIn = true.
        val loggedInState = viewModel.uiState.first { it is MainUiState.Ready }
        assertIs<MainUiState.Ready>(loggedInState)
        assertTrue(loggedInState.isLoggedIn)

        // Flip the session to logged-out. The combine upstream should re-emit a new
        // Ready state with isLoggedIn = false.
        sessionManager.setLoggedIn(false)

        val loggedOutState = viewModel.uiState.first {
            it is MainUiState.Ready && !it.isLoggedIn
        }
        assertIs<MainUiState.Ready>(loggedOutState)
        assertFalse(loggedOutState.isLoggedIn)
        assertTrue(loggedOutState.isOnboardingComplete)
    }
}
