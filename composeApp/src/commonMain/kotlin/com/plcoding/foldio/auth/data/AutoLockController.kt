package com.plcoding.foldio.auth.data

import com.plcoding.foldio.auth.domain.ChooserActivityCoordinator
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
    /**
     * Issue #260 / #275: when the app itself launched an OS chooser/picker OR a
     * fire-and-forget external Intent (upload file picker, SAF save-as/download,
     * external Edit/View, Share), the resulting background→foreground round-trip
     * must NOT re-lock the vault, or the in-flight operation is dropped on
     * return. While [ChooserActivityCoordinator.isChooserInFlight] is `true` we
     * skip both arming a pending lock on background and applying a lock on
     * foreground. The picker lowers the flag via its result callback; the
     * fire-and-forget launches have no callback, so [onForeground] does a
     * one-shot clear of the flag on return (see there).
     */
    private val chooserActivityCoordinator: ChooserActivityCoordinator,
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
                    // `seenForeground` is still false on the cold-start `true`
                    // emission; pass that through so onForeground treats only
                    // genuine background→foreground RETURNS as chooser round-trip
                    // returns (the one-shot flag clear must not fire at launch).
                    onForeground(isReturn = seenForeground)
                    seenForeground = true
                } else if (seenForeground) {
                    onBackground()
                }
            }
            .launchIn(scope)
    }

    private suspend fun onBackground() {
        // Issue #260: an app-initiated chooser (upload picker / SAF save-as)
        // backgrounds the app for its own operation. Do not arm OR immediately
        // apply a lock for that round-trip — clearing the vault here (IMMEDIATE)
        // or arming a pending lock would re-lock on return and drop the pick
        // result. Leave any previously-armed pending lock untouched.
        if (chooserActivityCoordinator.isChooserInFlight) return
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

    private fun onForeground(isReturn: Boolean) {
        // Issue #260: returning from an app-initiated chooser must not lock.
        // Issue #275: this also covers fire-and-forget external launches —
        // external Edit/View (ACTION_EDIT/VIEW), SAF "Save as" download/export,
        // and Share. Those are Intents with NO result callback, so unlike the
        // upload picker (which lowers the flag in its onPickerResult), there is
        // nothing to lower the flag on return. We therefore do a ONE-SHOT clear
        // here: skip the lock for this round-trip AND consume the flag, so the
        // NEXT real background re-locks normally.
        //
        // The one-shot clear only fires on a genuine background→foreground
        // RETURN ([isReturn]); the cold-start `true` emission must not consume a
        // flag (it would prematurely lower a chooser raised just before launch,
        // and there is no real background to skip a lock for yet).
        //
        // This is harmless/idempotent for the picker path: the picker's result
        // handler already lowered the flag early, so by the time we get here the
        // flag is usually already false and onChooserResultConsumed() is a no-op.
        // If the user returns from the picker before the result is delivered
        // (rare), clearing here just means the subsequent picker result lower is
        // also a no-op — the pick result itself is unaffected.
        if (chooserActivityCoordinator.isChooserInFlight) {
            if (isReturn) chooserActivityCoordinator.onChooserResultConsumed()
            return
        }
        val pending = pendingLock ?: return
        pendingLock = null
        val elapsed = (timeProvider.nowMillis() - pending.backgroundedAtMillis).milliseconds
        if (elapsed >= pending.timeout.duration) {
            masterKeyVault.clear()
        }
    }
}
