package com.plcoding.foldio.settings.presentation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.plcoding.foldio.auth.domain.AuthRepository
import com.plcoding.foldio.core.domain.crypto.EnrolmentKind
import com.plcoding.foldio.core.domain.crypto.MasterKeyStore
import com.plcoding.foldio.core.domain.util.onFailure
import com.plcoding.foldio.core.domain.util.onSuccess
import com.plcoding.foldio.core.presentation.util.UiText
import com.plcoding.foldio.settings.domain.AccountRepository
import com.plcoding.foldio.settings.domain.AutoLockTimeout
import com.plcoding.foldio.settings.domain.CacheManager
import com.plcoding.foldio.settings.domain.DeviceStorageRepository
import com.plcoding.foldio.settings.domain.SettingsPreferences
import com.plcoding.foldio.settings.domain.StorageRepository
import com.plcoding.foldio.settings.domain.ThemeMode
import com.plcoding.foldio.sync.domain.SyncPreferences
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.settings_biometric_disable_failed
import foldio.composeapp.generated.resources.settings_clear_cache_error
import foldio.composeapp.generated.resources.settings_device_storage_error

/**
 * ViewModel for the Settings screen (design cache Row 1.1; spec 011 + 015).
 *
 * Bootstraps on the FIRST collection of [state] via the `_state.onStart {}` operator
 * (the reference VM pattern — `HomeViewModel`/`SyncViewModel`), guarded by
 * [hasLoadedInitialData] so a >5s re-subscribe doesn't launch a duplicate collector
 * set. Durable preference Flows are the single source of truth for the toggles +
 * pickers — flipping a switch writes the DataStore and the change flows back into
 * [SettingsState] (no optimistic local copy), so the UI and the persisted value can
 * never drift.
 *
 * Account + storage usage + cache size are one-shot suspend reads. Sign-out clears
 * the local session unconditionally (even if the server logout fails) so the user is
 * never trapped signed-out — the root gate observes the cleared session and routes to
 * Login (AC-011-114/116).
 *
 * Navigation never leaks in: the VM emits [SettingsEvent] intents and the NavGraph maps
 * them to routes. The biometric toggle is derived from
 * `MasterKeyStore.enrolledKind() == BIOMETRIC` (not a preference). Enrolment / un-enrolment
 * needs the platform prompt + a master key in memory, both of which live OUTSIDE the
 * VM — so flipping the toggle emits [SettingsEvent.RequestBiometricEnrolment] /
 * [SettingsEvent.RequestBiometricDisable] and the host runs the actual
 * `MasterKeyStore.enroll(...)`. After the host completes, it nudges the VM via
 * [refreshBiometricState] so the toggle reflects the new persisted enrolment.
 */
class SettingsViewModel(
    private val accountRepository: AccountRepository,
    private val storageRepository: StorageRepository,
    private val deviceStorageRepository: DeviceStorageRepository,
    private val cacheManager: CacheManager,
    private val settingsPreferences: SettingsPreferences,
    private val syncPreferences: SyncPreferences,
    private val authRepository: AuthRepository,
    private val masterKeyStore: MasterKeyStore,
) : ViewModel() {

    private val _state = MutableStateFlow(SettingsState())

    private var hasLoadedInitialData = false

    val state: StateFlow<SettingsState> = _state
        .onStart {
            if (!hasLoadedInitialData) {
                loadAccount()
                loadStorage()
                loadDeviceStorage()
                observeCacheSize()
                observeSyncWifiOnly()
                observeSettingsPreferences()
                refreshBiometricState()
                hasLoadedInitialData = true
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(SUBSCRIPTION_TIMEOUT_MS),
            initialValue = _state.value,
        )

    private val eventChannel = Channel<SettingsEvent>()
    val events = eventChannel.receiveAsFlow()

    fun onAction(action: SettingsAction) {
        when (action) {
            SettingsAction.OnRetryAccount -> loadAccount()
            SettingsAction.OnChangeMasterPasswordClick ->
                sendEvent(SettingsEvent.NavigateToChangePassword)
            SettingsAction.OnSignOutClick ->
                _state.update { it.copy(showSignOutDialog = true) }
            SettingsAction.OnDismissSignOutDialog ->
                _state.update { it.copy(showSignOutDialog = false) }
            SettingsAction.OnConfirmSignOut -> signOut()

            is SettingsAction.OnSyncWifiOnlyChange -> setSyncWifiOnly(action.enabled)

            SettingsAction.OnManageOfflineFilesClick ->
                sendEvent(SettingsEvent.NavigateToOfflineFiles)
            SettingsAction.OnClearCacheClick ->
                _state.update { it.copy(showClearCacheDialog = true) }
            SettingsAction.OnDismissClearCacheDialog ->
                _state.update { it.copy(showClearCacheDialog = false) }
            SettingsAction.OnConfirmClearCache -> clearCache()

            is SettingsAction.OnBiometricUnlockChange -> setBiometricUnlock(action.enabled)
            SettingsAction.OnAutoLockClick ->
                _state.update { it.copy(showAutoLockPicker = true) }
            is SettingsAction.OnAutoLockSelected -> setAutoLock(action.timeout)
            SettingsAction.OnDismissAutoLockPicker ->
                _state.update { it.copy(showAutoLockPicker = false) }

            SettingsAction.OnThemeClick ->
                _state.update { it.copy(showThemePicker = true) }
            is SettingsAction.OnThemeSelected -> setTheme(action.mode)
            SettingsAction.OnDismissThemePicker ->
                _state.update { it.copy(showThemePicker = false) }
        }
    }

    // ---------------- Account ----------------

    private fun loadAccount() {
        _state.update { it.copy(isAccountLoading = true, accountError = false) }
        viewModelScope.launch {
            accountRepository.getAccount()
                .onSuccess { account ->
                    _state.update {
                        it.copy(
                            accountEmail = account.email,
                            isAccountLoading = false,
                            accountError = false,
                        )
                    }
                }
                .onFailure {
                    _state.update {
                        it.copy(isAccountLoading = false, accountError = true)
                    }
                }
        }
    }

    private fun signOut() {
        _state.update { it.copy(signingOut = true, showSignOutDialog = false) }
        viewModelScope.launch {
            // Always attempt the server logout, but the local session is cleared
            // by AuthRepository regardless of the result so the user is never
            // trapped signed-out (AC-011-116). The root gate routes to Login.
            authRepository.logout()
            eventChannel.send(SettingsEvent.SignedOut)
        }
    }

    // ---------------- Sync ----------------

    private fun setSyncWifiOnly(enabled: Boolean) {
        viewModelScope.launch { syncPreferences.setSyncWifiOnly(enabled) }
    }

    // ---------------- Storage ----------------

    private fun loadStorage() {
        viewModelScope.launch {
            storageRepository.getUsage().onSuccess { usage ->
                _state.update {
                    it.copy(usedBytes = usage.usedBytes, totalBytes = usage.totalBytes)
                }
            }
        }
    }

    /**
     * One-shot device-storage breakdown read (#162, Unit 2). On the IO-bound
     * repository read failing, the report stays null (card keeps its skeleton —
     * REL-001/U2-ERR-001) and a recoverable snackbar fires; the screen never blanks.
     */
    private fun loadDeviceStorage() {
        viewModelScope.launch {
            deviceStorageRepository.getReport()
                .onSuccess { report ->
                    // Map the domain report to presentation view-data here so the
                    // composable stays a pure function of state (no mapping in the UI).
                    _state.update {
                        it.copy(
                            deviceStorageCardData = DeviceStorageCardData(
                                totalBytes = report.totalBytes,
                                freeBytes = report.freeBytes,
                                otherAppsBytes = report.otherAppsBytes,
                                foldioBytes = report.foldioBytes,
                                foldioCacheBytes = report.foldioCacheBytes,
                            ),
                            manageOfflineBytes = report.manageOfflineBytes,
                        )
                    }
                }
                .onFailure {
                    eventChannel.send(
                        SettingsEvent.ShowError(
                            UiText.Resource(Res.string.settings_device_storage_error),
                        ),
                    )
                }
        }
    }

    /**
     * Re-measures the device-storage breakdown + evictable cache size. Called by
     * the host on screen resume (returning from opening/editing a file, which
     * grows the warm cache): neither figure has a filesystem watcher, so without
     * this the "Foldio cache" segment and the "Clear cache (X)" row stay frozen
     * at their first-load snapshot.
     */
    fun refresh() {
        loadDeviceStorage()
        viewModelScope.launch { cacheManager.refreshSize() }
    }

    private fun clearCache() {
        _state.update { it.copy(clearingCache = true, showClearCacheDialog = false) }
        viewModelScope.launch {
            // clearCache() re-emits the new (0) size on `cacheSizeBytes`, which the
            // observer mirrors into state — so on success we only drop the spinner.
            // The failure arm surfaces a recoverable snackbar rather than swallowing
            // the error (REL — actionable recovery).
            cacheManager.clearCache()
                .onSuccess { _state.update { it.copy(clearingCache = false) } }
                .onFailure {
                    _state.update { it.copy(clearingCache = false) }
                    eventChannel.send(
                        SettingsEvent.ShowError(
                            UiText.Resource(Res.string.settings_clear_cache_error),
                        ),
                    )
                }
        }
    }

    // ---------------- Security ----------------

    /**
     * The biometric toggle reflects whether a BIOMETRIC enrolment is persisted.
     * Enabling/disabling needs the platform prompt + a master key in memory, so the
     * VM does NOT call `enroll`/`clear` itself — it emits a request and the host runs
     * the actual enrolment, then calls [refreshBiometricState]. The optimistic state
     * flip is intentionally omitted: the toggle only moves once the enrolment
     * actually changed, so a cancelled prompt leaves it where it was.
     */
    private fun setBiometricUnlock(enabled: Boolean) {
        // Persist the user's explicit choice so the post-login biometric offer
        // (LoginViewModel.canOfferBiometric) can suppress itself for users who
        // said NO. Without this flag, the offer fires on every login because
        // disabling biometric re-enrols as DEVICE_CREDENTIAL — `enrolledKind`
        // alone can't distinguish "user said no" from "user never chose".
        // (Phase 6c device triage, issue #1.)
        //
        // Write → emit ordering matters: the host runs the platform prompt the
        // emitted event triggers, and if that round-trip is fast enough the
        // next LoginViewModel observation could race the DataStore write. Doing
        // the suspend write FIRST inside the same launch block makes the flag
        // durable before the event is sent. `sendEvent` itself launches on
        // viewModelScope so there's no deadlock risk in calling it here.
        viewModelScope.launch {
            settingsPreferences.setUserOptedOutOfBiometric(optedOut = !enabled)
            if (enabled) {
                sendEvent(SettingsEvent.RequestBiometricEnrolment)
            } else {
                sendEvent(SettingsEvent.RequestBiometricDisable)
            }
        }
    }

    /**
     * Re-reads the persisted enrolment kind + biometric availability into the state.
     * Called on first load and again by the host after an enrolment prompt completes
     * so the toggle settles on the true persisted value.
     */
    fun refreshBiometricState() {
        viewModelScope.launch {
            val available = masterKeyStore.isBiometricAvailable()
            val enrolledBiometric = masterKeyStore.enrolledKind() == EnrolmentKind.BIOMETRIC
            _state.update {
                it.copy(
                    biometricAvailable = available,
                    biometricUnlockEnabled = enrolledBiometric,
                )
            }
        }
    }

    private fun setAutoLock(timeout: AutoLockTimeout) {
        _state.update { it.copy(showAutoLockPicker = false) }
        viewModelScope.launch { settingsPreferences.setAutoLockTimeout(timeout) }
    }

    // ---------------- Appearance ----------------

    private fun setTheme(mode: ThemeMode) {
        _state.update { it.copy(showThemePicker = false) }
        viewModelScope.launch { settingsPreferences.setThemeMode(mode) }
    }

    // ---------------- Observers ----------------

    private fun observeCacheSize(): Job =
        cacheManager.cacheSizeBytes
            .catch { /* REL-002 — a failing cache-size read must not blank the screen. */ }
            .onEach { bytes -> _state.update { it.copy(cacheSizeBytes = bytes) } }
            .launchIn(viewModelScope)

    private fun observeSyncWifiOnly(): Job =
        syncPreferences.syncWifiOnly
            .onEach { wifiOnly -> _state.update { it.copy(syncWifiOnly = wifiOnly) } }
            .launchIn(viewModelScope)

    private fun observeSettingsPreferences() {
        settingsPreferences.autoLockTimeout
            .onEach { timeout -> _state.update { it.copy(autoLockTimeout = timeout) } }
            .launchIn(viewModelScope)
        settingsPreferences.themeMode
            .onEach { mode -> _state.update { it.copy(themeMode = mode) } }
            .launchIn(viewModelScope)
    }

    private fun sendEvent(event: SettingsEvent) {
        viewModelScope.launch { eventChannel.send(event) }
    }

    /**
     * Called by [com.plcoding.foldio.navigation.HomeNavGraph] when a
     * [SettingsEvent.RequestBiometricDisable] reaches the host but
     * `masterKeyVault.get()` returns `null` — meaning the on-disk
     * `EnrolmentKind.BIOMETRIC` cannot be flipped to `DEVICE_CREDENTIAL`. Without
     * an explicit error signal, [refreshBiometricState] re-reads the unchanged
     * persisted kind, the toggle snaps back to ON, and the user has no idea
     * why. Phase 6c review finding on PR #125 (HomeNavGraph.kt:505).
     */
    fun notifyBiometricDisableFailed() {
        sendEvent(
            SettingsEvent.ShowError(
                UiText.Resource(Res.string.settings_biometric_disable_failed),
            ),
        )
    }

    companion object {
        const val SUBSCRIPTION_TIMEOUT_MS = 5_000L
    }
}
