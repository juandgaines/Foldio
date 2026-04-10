package com.plcoding.foldio.core.preferences

import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import kotlinx.coroutines.withContext
import platform.Foundation.NSUserDefaults

/**
 * iOS implementation of [OnboardingPreferences] backed by `NSUserDefaults`.
 *
 * NSUserDefaults is scoped to the app's bundle identifier and is cleared on uninstall,
 * which satisfies AC-001-060 (device-local flag cleared by uninstall). The flag is a
 * plain boolean with no sensitive material, so the OS-level storage without extra
 * encryption is appropriate here.
 */
class OnboardingPreferencesImpl(
    private val dispatchers: DispatcherProvider,
) : OnboardingPreferences {

    override suspend fun isOnboardingComplete(): Boolean = withContext(dispatchers.io) {
        NSUserDefaults.standardUserDefaults.boolForKey(ONBOARDING_COMPLETE_KEY)
    }

    override suspend fun markOnboardingComplete() {
        withContext(dispatchers.io) {
            NSUserDefaults.standardUserDefaults.setBool(true, ONBOARDING_COMPLETE_KEY)
        }
    }

    companion object {
        private const val ONBOARDING_COMPLETE_KEY = "onboarding_complete"
    }
}
