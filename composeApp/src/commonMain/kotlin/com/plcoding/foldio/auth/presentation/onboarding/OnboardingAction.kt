package com.plcoding.foldio.auth.presentation.onboarding

sealed interface OnboardingAction {
    data class OnPageChange(val page: Int) : OnboardingAction
    data object OnNextClick : OnboardingAction
    data object OnPreviousClick : OnboardingAction
    data object OnSkipClick : OnboardingAction
    data object OnGetStartedClick : OnboardingAction
}
