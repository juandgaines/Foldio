package com.plcoding.foldio.auth.presentation.onboarding

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.plcoding.foldio.core.preferences.OnboardingPreferences
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Drives the 3-page onboarding carousel and persists the device-local onboarding flag
 * when the user completes or skips the flow (AC-001-057, AC-001-059).
 *
 * The ViewModel depends only on the [OnboardingPreferences] domain interface — the
 * actual DataStore / NSUserDefaults backed implementation is supplied by platform DI.
 */
class OnboardingViewModel(
    private val onboardingPreferences: OnboardingPreferences,
) : ViewModel() {

    private val _state = MutableStateFlow(OnboardingState())
    val state = _state.asStateFlow()

    private val eventChannel = Channel<OnboardingEvent>()
    val events = eventChannel.receiveAsFlow()

    fun onAction(action: OnboardingAction) {
        when (action) {
            is OnboardingAction.OnPageChange -> {
                _state.update { it.copy(currentPage = action.page) }
            }

            OnboardingAction.OnNextClick -> goToNextPage()
            OnboardingAction.OnPreviousClick -> goToPreviousPage()
            OnboardingAction.OnSkipClick -> completeOnboarding()
            OnboardingAction.OnGetStartedClick -> completeOnboarding()
        }
    }

    private fun goToNextPage() {
        val current = _state.value
        if (current.isLastPage) {
            completeOnboarding()
            return
        }
        val next = current.currentPage + 1
        _state.update { it.copy(currentPage = next) }
        viewModelScope.launch {
            eventChannel.send(OnboardingEvent.GoToPage(next))
        }
    }

    private fun goToPreviousPage() {
        val current = _state.value
        if (current.currentPage == 0) return
        val previous = current.currentPage - 1
        _state.update { it.copy(currentPage = previous) }
        viewModelScope.launch {
            eventChannel.send(OnboardingEvent.GoToPage(previous))
        }
    }

    private fun completeOnboarding() {
        viewModelScope.launch {
            onboardingPreferences.markOnboardingComplete()
            eventChannel.send(OnboardingEvent.NavigateToLogin)
        }
    }
}
