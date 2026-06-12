package com.plcoding.foldio.auth.data

import com.plcoding.foldio.auth.domain.ChooserActivityCoordinator
import com.plcoding.foldio.auth.test.FakeAppLifecycleObserver
import com.plcoding.foldio.auth.test.FakeMasterKeyVault
import com.plcoding.foldio.core.domain.crypto.MasterKey
import com.plcoding.foldio.core.domain.time.TimeProvider
import com.plcoding.foldio.settings.domain.AutoLockTimeout
import com.plcoding.foldio.settings.domain.SettingsPreferences
import com.plcoding.foldio.settings.domain.ThemeMode
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalCoroutinesApi::class)
class AutoLockControllerTest {

    private fun masterKey() = MasterKey(ByteArray(MasterKey.BYTES) { it.toByte() })

    @Test
    fun `IMMEDIATE locks the vault as soon as the app backgrounds`() = runTest {
        val lifecycle = FakeAppLifecycleObserver(initial = true)
        val vault = FakeMasterKeyVault().apply { set(masterKey()) }
        controller(lifecycle, vault, AutoLockTimeout.IMMEDIATE, now = { 0L })
        runCurrent()

        lifecycle.setInForeground(false)
        runCurrent()

        assertEquals(1, vault.clearCallCount)
    }

    @Test
    fun `NEVER never locks the vault`() = runTest {
        val lifecycle = FakeAppLifecycleObserver(initial = true)
        val vault = FakeMasterKeyVault().apply { set(masterKey()) }
        controller(lifecycle, vault, AutoLockTimeout.NEVER, now = { 0L })
        runCurrent()

        lifecycle.setInForeground(false)
        runCurrent()
        lifecycle.setInForeground(true)
        runCurrent()

        assertEquals(0, vault.clearCallCount)
    }

    @Test
    fun `timed window locks on return when elapsed exceeds the timeout`() = runTest {
        val lifecycle = FakeAppLifecycleObserver(initial = true)
        val vault = FakeMasterKeyVault().apply { set(masterKey()) }
        var now = 0L
        controller(lifecycle, vault, AutoLockTimeout.ONE_MINUTE, now = { now })
        runCurrent()

        now = 0L
        lifecycle.setInForeground(false) // backgrounded at t=0
        runCurrent()

        now = 2 * 60_000L // 2 minutes later
        lifecycle.setInForeground(true) // returns to foreground
        runCurrent()

        assertEquals(1, vault.clearCallCount)
    }

    @Test
    fun `timed window does NOT lock when elapsed is within the timeout`() = runTest {
        val lifecycle = FakeAppLifecycleObserver(initial = true)
        val vault = FakeMasterKeyVault().apply { set(masterKey()) }
        var now = 0L
        controller(lifecycle, vault, AutoLockTimeout.ONE_MINUTE, now = { now })
        runCurrent()

        now = 0L
        lifecycle.setInForeground(false)
        runCurrent()

        now = 30_000L // 30s < 1min
        lifecycle.setInForeground(true)
        runCurrent()

        assertEquals(0, vault.clearCallCount)
    }

    @Test
    fun `IMMEDIATE does not lock while an app-initiated chooser is in flight`() = runTest {
        // Issue #260: the upload picker backgrounds the app for its own
        // operation. With the chooser flag raised, the IMMEDIATE background
        // must NOT clear the vault, and the return-to-foreground must NOT lock.
        val lifecycle = FakeAppLifecycleObserver(initial = true)
        val vault = FakeMasterKeyVault().apply { set(masterKey()) }
        val coordinator = ChooserActivityCoordinator().apply { onChooserLaunched() }
        controller(lifecycle, vault, AutoLockTimeout.IMMEDIATE, now = { 0L }, coordinator = coordinator)
        runCurrent()

        lifecycle.setInForeground(false) // chooser opens → app backgrounds
        runCurrent()
        lifecycle.setInForeground(true) // user picks a file → app returns
        runCurrent()

        assertEquals(0, vault.clearCallCount)
    }

    @Test
    fun `timed window does not lock on return from an app-initiated chooser even past timeout`() = runTest {
        // Even if the user lingers in the chooser past the timeout, returning
        // from the app's own chooser must not drop the pick/upload.
        val lifecycle = FakeAppLifecycleObserver(initial = true)
        val vault = FakeMasterKeyVault().apply { set(masterKey()) }
        var now = 0L
        val coordinator = ChooserActivityCoordinator().apply { onChooserLaunched() }
        controller(lifecycle, vault, AutoLockTimeout.ONE_MINUTE, now = { now }, coordinator = coordinator)
        runCurrent()

        now = 0L
        lifecycle.setInForeground(false)
        runCurrent()

        now = 5 * 60_000L // 5 minutes in the chooser, well past 1 min
        lifecycle.setInForeground(true)
        runCurrent()

        assertEquals(0, vault.clearCallCount)
    }

    @Test
    fun `lock resumes after the chooser result is consumed`() = runTest {
        // Once the pick is consumed (flag lowered), a subsequent real
        // background locks normally under IMMEDIATE.
        val lifecycle = FakeAppLifecycleObserver(initial = true)
        val vault = FakeMasterKeyVault().apply { set(masterKey()) }
        val coordinator = ChooserActivityCoordinator().apply { onChooserLaunched() }
        controller(lifecycle, vault, AutoLockTimeout.IMMEDIATE, now = { 0L }, coordinator = coordinator)
        runCurrent()

        lifecycle.setInForeground(false) // chooser round-trip, suppressed
        runCurrent()
        lifecycle.setInForeground(true)
        runCurrent()
        assertEquals(0, vault.clearCallCount)

        // Pick consumed → flag lowered → next background locks.
        coordinator.onChooserResultConsumed()
        lifecycle.setInForeground(false)
        runCurrent()

        assertEquals(1, vault.clearCallCount)
    }

    @Test
    fun `fire-and-forget external launch clears the flag on return without a result callback`() = runTest {
        // Issue #275: external Edit/View, SAF download, Share are fire-and-forget
        // Intents with NO result callback to lower the flag. The one-shot clear
        // in onForeground must lower the flag on return so the NEXT real
        // background re-locks — WITHOUT the caller ever invoking
        // onChooserResultConsumed().
        val lifecycle = FakeAppLifecycleObserver(initial = true)
        val vault = FakeMasterKeyVault().apply { set(masterKey()) }
        val coordinator = ChooserActivityCoordinator()
        controller(lifecycle, vault, AutoLockTimeout.IMMEDIATE, now = { 0L }, coordinator = coordinator)
        runCurrent()

        // App-initiated external launch raises the flag (e.g. externalEditor.edit).
        coordinator.onChooserLaunched()
        lifecycle.setInForeground(false) // external app takes foreground → suppressed
        runCurrent()
        lifecycle.setInForeground(true) // user returns to Foldio → one-shot clear
        runCurrent()
        assertEquals(0, vault.clearCallCount) // the handoff round-trip did NOT lock
        assertEquals(false, coordinator.isChooserInFlight) // flag lowered without a callback

        // A subsequent REAL background (Home button) re-locks under IMMEDIATE.
        lifecycle.setInForeground(false)
        runCurrent()
        assertEquals(1, vault.clearCallCount)
    }

    @Test
    fun `external launch that does not hand off clears the flag so a later real background still locks`() = runTest {
        // #279 review: at every external-launch site the flag is raised BEFORE
        // the call. When the launch returns NO_APP/FAILED (no installed app to
        // handle the Intent), NO Intent launches and the app never backgrounds —
        // so neither the picker result callback nor the one-shot onForeground
        // clear ever fires. The call site must lower the flag itself on a
        // non-LAUNCHED outcome, otherwise the flag stays raised forever and the
        // NEXT real background/foreground cycle silently bypasses the auto-lock.
        val lifecycle = FakeAppLifecycleObserver(initial = true)
        val vault = FakeMasterKeyVault().apply { set(masterKey()) }
        val coordinator = ChooserActivityCoordinator()
        controller(lifecycle, vault, AutoLockTimeout.IMMEDIATE, now = { 0L }, coordinator = coordinator)
        runCurrent()

        // App raises the flag before launching, but the launch returns NO_APP:
        // the app never backgrounds, and the call site lowers the flag itself.
        coordinator.onChooserLaunched()
        coordinator.onChooserResultConsumed() // the #279 fix at the call site
        assertEquals(false, coordinator.isChooserInFlight)
        runCurrent()

        // No background ever happened from the failed launch, so nothing locked.
        assertEquals(0, vault.clearCallCount)

        // Now a REAL background/foreground cycle (Home press then return) must
        // re-lock under IMMEDIATE — the stale flag would have suppressed this.
        lifecycle.setInForeground(false)
        runCurrent()
        assertEquals(1, vault.clearCallCount)

        lifecycle.setInForeground(true)
        runCurrent()
        // Return after a genuine lock does not double-clear; the invariant held.
        assertEquals(1, vault.clearCallCount)
    }

    @Test
    fun `without the fix a stale chooser flag bypasses the lock for one full cycle`() = runTest {
        // Documents the bug the #279 fix prevents: if the call site does NOT
        // lower the flag after a NO_APP/FAILED launch, the next real background
        // is suppressed (onBackground early-returns) and the return consumes the
        // stale flag without locking — one full cycle bypasses auto-lock.
        val lifecycle = FakeAppLifecycleObserver(initial = true)
        val vault = FakeMasterKeyVault().apply { set(masterKey()) }
        val coordinator = ChooserActivityCoordinator()
        controller(lifecycle, vault, AutoLockTimeout.IMMEDIATE, now = { 0L }, coordinator = coordinator)
        runCurrent()

        // Flag raised, launch fails, but the (buggy) call site never lowers it.
        coordinator.onChooserLaunched()
        runCurrent()

        // A real background/foreground cycle is now incorrectly treated as the
        // chooser round-trip: no lock fires, and the one-shot clear consumes it.
        lifecycle.setInForeground(false)
        runCurrent()
        lifecycle.setInForeground(true)
        runCurrent()
        assertEquals(0, vault.clearCallCount) // the bypassed cycle
        assertEquals(false, coordinator.isChooserInFlight) // flag finally cleared here

        // The cycle AFTER the bypass locks normally again.
        lifecycle.setInForeground(false)
        runCurrent()
        assertEquals(1, vault.clearCallCount)
    }

    @Test
    fun `cold-start initial background does not lock before any foreground`() = runTest {
        // Lifecycle starts backgrounded (no scene shown yet). The seenForeground
        // guard must prevent treating process launch as a background even under
        // IMMEDIATE.
        val lifecycle = FakeAppLifecycleObserver(initial = false)
        val vault = FakeMasterKeyVault()
        controller(lifecycle, vault, AutoLockTimeout.IMMEDIATE, now = { 0L })
        runCurrent()

        assertEquals(0, vault.clearCallCount)
    }

    // region helpers

    private fun kotlinx.coroutines.test.TestScope.controller(
        lifecycle: FakeAppLifecycleObserver,
        vault: FakeMasterKeyVault,
        timeout: AutoLockTimeout,
        now: () -> Long,
        coordinator: ChooserActivityCoordinator = ChooserActivityCoordinator(),
    ) = AutoLockController(
        appLifecycleObserver = lifecycle,
        settingsPreferences = FakeSettingsPreferences(timeout),
        masterKeyVault = vault,
        timeProvider = TimeProvider { now() },
        chooserActivityCoordinator = coordinator,
        scope = backgroundScope,
    )

    private class FakeSettingsPreferences(
        timeout: AutoLockTimeout,
    ) : SettingsPreferences {
        private val autoLock = MutableStateFlow(timeout)
        override val themeMode: Flow<ThemeMode> = MutableStateFlow(ThemeMode.SYSTEM)
        override val autoLockTimeout: Flow<AutoLockTimeout> = autoLock.asStateFlow()
        override val userOptedOutOfBiometric: Flow<Boolean> = MutableStateFlow(false)
        override suspend fun setThemeMode(mode: ThemeMode) = Unit
        override suspend fun setAutoLockTimeout(timeout: AutoLockTimeout) {
            autoLock.value = timeout
        }
        override suspend fun setUserOptedOutOfBiometric(optedOut: Boolean) = Unit
    }

    // endregion
}
