package com.plcoding.foldio.settings.domain

import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

/**
 * How long the app may stay backgrounded before it re-locks and requires a
 * biometric / device-credential unlock (Settings → Security · "Auto-lock").
 *
 * Option set per `docs/pending/figma-impl-gaps.md` ("Auto-lock durations"):
 * Immediately / 1 minute / 5 minutes / 15 minutes / Never.
 *
 * Each entry carries a [Duration] so the lock-timer logic can compare elapsed
 * background time without a separate mapping table. [IMMEDIATELY] is
 * [Duration.ZERO] (lock on the first background) and [NEVER] is
 * [Duration.INFINITE] (the session-lock timer never fires; explicit logout is
 * the only re-lock). Persisted via [SettingsPreferences.autoLockTimeout].
 */
enum class AutoLockTimeout(val duration: Duration) {
    IMMEDIATELY(Duration.ZERO),
    ONE_MINUTE(1.minutes),
    FIVE_MINUTES(5.minutes),
    FIFTEEN_MINUTES(15.minutes),
    NEVER(Duration.INFINITE);

    companion object {
        /** Default applied on first launch / when no value has been persisted yet. */
        val DEFAULT: AutoLockTimeout = ONE_MINUTE
    }
}
