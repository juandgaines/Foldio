package com.plcoding.foldio.auth.presentation.onboarding

data class OnboardingState(
    val currentPage: Int = 0,
    val totalPages: Int = 3,
) {
    val isLastPage: Boolean get() = currentPage == totalPages - 1
}
