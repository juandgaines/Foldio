package com.plcoding.foldio.auth.presentation.onboarding

sealed interface OnboardingEvent {
    data object NavigateToLogin : OnboardingEvent
    data class GoToPage(val page: Int) : OnboardingEvent
}
