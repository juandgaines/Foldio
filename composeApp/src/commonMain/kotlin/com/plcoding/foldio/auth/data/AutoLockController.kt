package com.plcoding.foldio.auth.data

import com.plcoding.foldio.core.data.lifecycle.AppLifecycleObserver
import com.plcoding.foldio.core.domain.crypto.MasterKeyVault
import com.plcoding.foldio.core.domain.time.TimeProvider
import com.plcoding.foldio.settings.domain.AutoLockTimeout
import com.plcoding.foldio.settings.domain.SettingsPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

/** Re-locks the vault after the configured background window; the root session gate then re-prompts. Timed modes lock lazily on return (robust to OS process freezing). */
class AutoLockController(
    appLifecycleObserver: AppLifecycleObserver,
    private val settingsPreferences: SettingsPreferences,
    private val masterKeyVault: MasterKeyVault,
    private val timeProvider: TimeProvider,
    scope: CoroutineScope,
) {
    private data class PendingLock(
        val backgroundedAtMillis: Long,
        val timeout: AutoLockTimeout,
    )

    private var pendingLock: PendingLock? = null

    // Only react to a background after the first foreground — the cold-start emission is `false` and would otherwise be treated as a background.
    private var seenForeground = false

    init {
        appLifecycleObserver.isInForeground
            .distinctUntilChanged()
            .onEach { inForeground ->
                if (inForeground) {
                    onForeground()
                    seenForeground = true
                } else if (seenForeground) {
                    onBackground()
                }
            }
            .launchIn(scope)
    }

    private suspend fun onBackground() {
        val timeout = settingsPreferences.autoLockTimeout.first()
        pendingLock = when {
            timeout == AutoLockTimeout.NEVER -> null
            timeout.duration == Duration.ZERO -> {
                masterKeyVault.clear()
                null
            }
            else -> PendingLock(timeProvider.nowMillis(), timeout)
        }
    }

    private fun onForeground() {
        val pending = pendingLock ?: return
        pendingLock = null
        val elapsed = (timeProvider.nowMillis() - pending.backgroundedAtMillis).milliseconds
        if (elapsed >= pending.timeout.duration) {
            masterKeyVault.clear()
        }
    }
}
