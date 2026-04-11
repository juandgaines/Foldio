package com.plcoding.foldio.auth.test

import com.plcoding.foldio.core.preferences.OnboardingPreferences

/**
 * In-memory [OnboardingPreferences] for unit tests.
 *
 * Records whether [markOnboardingComplete] was invoked so tests can assert that
 * completing or skipping onboarding actually persisted the flag (AC-001-057 / 059).
 */
class FakeOnboardingPreferences(
    initialValue: Boolean = false,
) : OnboardingPreferences {

    private var flag: Boolean = initialValue
    var markCallCount: Int = 0
        private set

    override suspend fun isOnboardingComplete(): Boolean = flag

    override suspend fun markOnboardingComplete() {
        markCallCount++
        flag = true
    }
}
