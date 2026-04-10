package com.plcoding.foldio.core.preferences

/**
 * Device-local onboarding flag storage.
 *
 * SPEC CRITICAL (AC-001-059): This flag is intentionally NOT tied to the server's
 * `onboardingCompleted` field on TokenDto. After an uninstall + reinstall, onboarding
 * must be shown again even if the server reports the user has already completed it,
 * so this flag lives in DataStore (Android) / NSUserDefaults (iOS) — both of which
 * are cleared by uninstall on each platform.
 *
 * Implementations live in the platform source sets and are wired in the platform
 * Koin modules (see `core/di/PlatformModule.android.kt` and `PlatformModule.ios.kt`).
 */
interface OnboardingPreferences {
    /**
     * Returns `true` if the user has already completed or skipped onboarding on this
     * device, `false` otherwise (first launch after install).
     */
    suspend fun isOnboardingComplete(): Boolean

    /**
     * Persists the device-local "onboarding done" flag. Called when the user completes
     * or skips onboarding.
     */
    suspend fun markOnboardingComplete()
}
