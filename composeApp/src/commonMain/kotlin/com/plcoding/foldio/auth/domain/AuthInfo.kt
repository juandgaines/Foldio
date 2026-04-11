package com.plcoding.foldio.auth.domain

/**
 * Authenticated session payload returned by login / register / refresh.
 *
 * Note: the server also returns an `onboardingCompleted` boolean on `TokenDto`, but the
 * client deliberately ignores it. Onboarding is gated by a device-local flag in
 * [com.plcoding.foldio.core.preferences.OnboardingPreferences] so a fresh install
 * always shows onboarding even for an existing account (AC-001-059).
 */
data class AuthInfo(
    val accessToken: String,
    val refreshToken: String,
    val userId: String,
)
