package com.plcoding.foldio.settings.presentation

import app.cash.turbine.test
import com.plcoding.foldio.auth.domain.AuthRepository
import com.plcoding.foldio.core.domain.crypto.EnrolmentKind
import com.plcoding.foldio.core.domain.crypto.MasterKey
import com.plcoding.foldio.core.domain.crypto.MasterKeyStore
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.EmptyResult
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.core.domain.storage.StorageUsage
import com.plcoding.foldio.settings.domain.Account
import com.plcoding.foldio.settings.domain.AccountRepository
import com.plcoding.foldio.settings.domain.AutoLockTimeout
import com.plcoding.foldio.settings.domain.CacheManager
import com.plcoding.foldio.settings.domain.DeviceStorageReport
import com.plcoding.foldio.settings.domain.DeviceStorageRepository
import com.plcoding.foldio.settings.domain.SettingsPreferences
import com.plcoding.foldio.settings.domain.StorageRepository
import com.plcoding.foldio.settings.domain.ThemeMode
import com.plcoding.foldio.sync.domain.SyncPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun subscribe(vm: SettingsViewModel, scope: CoroutineScope): Job =
        scope.launch { vm.state.collect {} }

    @Test
    fun subscribe_loads_account_storage_and_cache() = runTest {
        val prefs = FakeSettingsPreferences()
        val vm = buildVm(
            settingsPreferences = prefs,
            accountRepository = FakeAccountRepository(
                Result.Success(Account(email = "jane@example.com", createdAt = Instant.DISTANT_PAST)),
            ),
            storageRepository = FakeStorageRepository(usage(used = 5L, total = 10L)),
            cacheManager = FakeCacheManager(size = 1234L),
        )

        val job = subscribe(vm, this)
        advanceUntilIdle()

        val state = vm.state.value
        assertEquals("jane@example.com", state.accountEmail)
        assertEquals("J", state.accountInitial)
        assertFalse(state.isAccountLoading)
        assertEquals(5L, state.usedBytes)
        assertEquals(10L, state.totalBytes)
        assertEquals(1234L, state.cacheSizeBytes)
        job.cancel()
    }

    @Test
    fun account_failure_sets_error_flag() = runTest {
        val vm = buildVm(
            accountRepository = FakeAccountRepository(Result.Failure(DataError.Remote.SERVER_ERROR)),
        )
        val job = subscribe(vm, this)
        advanceUntilIdle()

        assertTrue(vm.state.value.accountError)
        assertFalse(vm.state.value.isAccountLoading)
        job.cancel()
    }

    @Test
    fun wifi_only_toggle_writes_sync_preference() = runTest {
        val sync = FakeSyncPreferences()
        val vm = buildVm(syncPreferences = sync)
        val job = subscribe(vm, this)
        advanceUntilIdle()

        vm.onAction(SettingsAction.OnSyncWifiOnlyChange(true))
        advanceUntilIdle()

        assertTrue(sync.wifiOnly.value)
        assertTrue(vm.state.value.syncWifiOnly)
        job.cancel()
    }


    @Test
    fun theme_select_writes_preference_and_closes_picker() = runTest {
        val prefs = FakeSettingsPreferences()
        val vm = buildVm(settingsPreferences = prefs)
        val job = subscribe(vm, this)
        advanceUntilIdle()

        vm.onAction(SettingsAction.OnThemeClick)
        // stateIn(WhileSubscribed) propagates _state writes on the next dispatcher
        // tick — read state.value only after advancing (matches the other tests).
        advanceUntilIdle()
        assertTrue(vm.state.value.showThemePicker)

        vm.onAction(SettingsAction.OnThemeSelected(ThemeMode.DARK))
        advanceUntilIdle()

        assertEquals(ThemeMode.DARK, prefs.theme.value)
        assertEquals(ThemeMode.DARK, vm.state.value.themeMode)
        assertFalse(vm.state.value.showThemePicker)
        job.cancel()
    }

    @Test
    fun auto_lock_select_writes_preference() = runTest {
        val prefs = FakeSettingsPreferences()
        val vm = buildVm(settingsPreferences = prefs)
        val job = subscribe(vm, this)
        advanceUntilIdle()

        vm.onAction(SettingsAction.OnAutoLockSelected(AutoLockTimeout.FIVE_MINUTES))
        advanceUntilIdle()

        assertEquals(AutoLockTimeout.FIVE_MINUTES, prefs.autoLock.value)
        assertEquals(AutoLockTimeout.FIVE_MINUTES, vm.state.value.autoLockTimeout)
        job.cancel()
    }

    @Test
    fun confirm_sign_out_calls_logout_and_emits_signed_out() = runTest {
        val auth = FakeAuthRepository()
        val vm = buildVm(authRepository = auth)
        val job = subscribe(vm, this)
        advanceUntilIdle()

        vm.events.test {
            vm.onAction(SettingsAction.OnSignOutClick)
            advanceUntilIdle()
            assertTrue(vm.state.value.showSignOutDialog)

            vm.onAction(SettingsAction.OnConfirmSignOut)
            advanceUntilIdle()

            assertEquals(SettingsEvent.SignedOut, awaitItem())
            assertTrue(auth.loggedOut)
            assertFalse(vm.state.value.showSignOutDialog)
            cancelAndIgnoreRemainingEvents()
        }
        job.cancel()
    }

    @Test
    fun confirm_clear_cache_clears_and_refreshes_size() = runTest {
        val cache = FakeCacheManager(size = 5000L)
        val vm = buildVm(cacheManager = cache)
        val job = subscribe(vm, this)
        advanceUntilIdle()
        assertEquals(5000L, vm.state.value.cacheSizeBytes)

        vm.onAction(SettingsAction.OnClearCacheClick)
        advanceUntilIdle()
        assertTrue(vm.state.value.showClearCacheDialog)

        vm.onAction(SettingsAction.OnConfirmClearCache)
        advanceUntilIdle()

        assertTrue(cache.cleared)
        assertEquals(0L, vm.state.value.cacheSizeBytes)
        assertFalse(vm.state.value.clearingCache)
        assertFalse(vm.state.value.showClearCacheDialog)
        job.cancel()
    }

    @Test
    fun subscribe_loads_device_storage_report() = runTest {
        val vm = buildVm()
        val job = subscribe(vm, this)
        advanceUntilIdle()

        val card = vm.state.value.deviceStorageCardData
        assertEquals(128_000_000_000L, card?.totalBytes)
        assertEquals(820_000_000L, card?.foldioCacheBytes)
        assertEquals(1_000_000_000L, vm.state.value.manageOfflineBytes)
        job.cancel()
    }

    @Test
    fun device_storage_failure_keeps_report_null_and_emits_error() = runTest {
        val vm = buildVm(
            deviceStorageRepository = FakeDeviceStorageRepository(
                Result.Failure(DataError.Local.UNKNOWN),
            ),
        )
        val job = subscribe(vm, this)

        vm.events.test {
            advanceUntilIdle()
            assertTrue(awaitItem() is SettingsEvent.ShowError)
        }
        assertNull(vm.state.value.deviceStorageCardData)
        job.cancel()
    }

    @Test
    fun biometric_state_reflects_enrolled_kind() = runTest {
        val store = FakeMasterKeyStore(
            available = true,
            enrolled = EnrolmentKind.BIOMETRIC,
        )
        val vm = buildVm(masterKeyStore = store)
        val job = subscribe(vm, this)
        advanceUntilIdle()

        assertTrue(vm.state.value.biometricAvailable)
        assertTrue(vm.state.value.biometricUnlockEnabled)
        job.cancel()
    }

    @Test
    fun enable_biometric_emits_enrolment_request() = runTest {
        val store = FakeMasterKeyStore(available = true, enrolled = EnrolmentKind.DEVICE_CREDENTIAL)
        val vm = buildVm(masterKeyStore = store)
        val job = subscribe(vm, this)
        advanceUntilIdle()

        vm.events.test {
            vm.onAction(SettingsAction.OnBiometricUnlockChange(true))
            advanceUntilIdle()
            assertEquals(SettingsEvent.RequestBiometricEnrolment, awaitItem())
            cancelAndIgnoreRemainingEvents()
        }
        job.cancel()
    }

    @Test
    fun change_master_password_emits_navigation() = runTest {
        val vm = buildVm()
        val job = subscribe(vm, this)
        advanceUntilIdle()

        vm.events.test {
            vm.onAction(SettingsAction.OnChangeMasterPasswordClick)
            assertEquals(SettingsEvent.NavigateToChangePassword, awaitItem())
            cancelAndIgnoreRemainingEvents()
        }
        job.cancel()
    }

    // ------------------------- builders + fakes -------------------------

    private fun buildVm(
        accountRepository: AccountRepository = FakeAccountRepository(
            Result.Success(Account(email = "user@example.com", createdAt = Instant.DISTANT_PAST)),
        ),
        storageRepository: StorageRepository = FakeStorageRepository(usage(0L, 0L)),
        deviceStorageRepository: DeviceStorageRepository = FakeDeviceStorageRepository(),
        cacheManager: CacheManager = FakeCacheManager(0L),
        settingsPreferences: SettingsPreferences = FakeSettingsPreferences(),
        syncPreferences: SyncPreferences = FakeSyncPreferences(),
        authRepository: AuthRepository = FakeAuthRepository(),
        masterKeyStore: MasterKeyStore = FakeMasterKeyStore(available = false, enrolled = null),
    ) = SettingsViewModel(
        accountRepository = accountRepository,
        storageRepository = storageRepository,
        deviceStorageRepository = deviceStorageRepository,
        cacheManager = cacheManager,
        settingsPreferences = settingsPreferences,
        syncPreferences = syncPreferences,
        authRepository = authRepository,
        masterKeyStore = masterKeyStore,
    )

    private fun usage(used: Long, total: Long) = StorageUsage(
        totalBytes = total,
        usedBytes = used,
        versionHistoryBytes = 0L,
    )

    private class FakeAccountRepository(
        private val result: Result<Account, DataError>,
    ) : AccountRepository {
        override suspend fun getAccount(): Result<Account, DataError> = result
    }

    private class FakeStorageRepository(
        private val usage: StorageUsage,
    ) : StorageRepository {
        override suspend fun getUsage(): Result<StorageUsage, DataError> = Result.Success(usage)
    }

    private class FakeDeviceStorageRepository(
        private val result: Result<DeviceStorageReport, DataError> = Result.Success(
            DeviceStorageReport(
                totalBytes = 128_000_000_000L,
                freeBytes = 84_900_000_000L,
                otherAppsBytes = 38_100_000_000L,
                foldioBytes = 4_200_000_000L,
                foldioCacheBytes = 820_000_000L,
                manageOfflineBytes = 1_000_000_000L,
            ),
        ),
    ) : DeviceStorageRepository {
        override suspend fun getReport(): Result<DeviceStorageReport, DataError> = result
    }

    private class FakeCacheManager(size: Long) : CacheManager {
        val sizeFlow = MutableStateFlow(size)
        var cleared = false
        override val cacheSizeBytes: Flow<Long> = sizeFlow
        override suspend fun refreshSize() { /* fake snapshot is already live */ }
        override suspend fun clearCache(): EmptyResult<DataError> {
            cleared = true
            sizeFlow.value = 0L
            return Result.Success(Unit)
        }
    }

    private class FakeSettingsPreferences : SettingsPreferences {
        val theme = MutableStateFlow(ThemeMode.SYSTEM)
        val autoLock = MutableStateFlow(AutoLockTimeout.DEFAULT)
        val biometricOptedOut = MutableStateFlow(false)
        override val themeMode: Flow<ThemeMode> = theme
        override val autoLockTimeout: Flow<AutoLockTimeout> = autoLock
        override val userOptedOutOfBiometric: Flow<Boolean> = biometricOptedOut
        override suspend fun setThemeMode(mode: ThemeMode) { theme.value = mode }
        override suspend fun setAutoLockTimeout(timeout: AutoLockTimeout) { autoLock.value = timeout }
        override suspend fun setUserOptedOutOfBiometric(optedOut: Boolean) { biometricOptedOut.value = optedOut }
    }

    private class FakeSyncPreferences : SyncPreferences {
        val wifiOnly = MutableStateFlow(false)
        val autoRefresh = MutableStateFlow(true)
        override val lastEventId: Flow<String?> = MutableStateFlow(null)
        override val syncWifiOnly: Flow<Boolean> = wifiOnly
        override val autoRefreshOffline: Flow<Boolean> = autoRefresh
        override suspend fun setLastEventId(eventId: String) = Unit
        override suspend fun clearLastEventId() = Unit
        override suspend fun setSyncWifiOnly(enabled: Boolean) { wifiOnly.value = enabled }
        override suspend fun setAutoRefreshOffline(enabled: Boolean) { autoRefresh.value = enabled }
    }

    private class FakeMasterKeyStore(
        private val available: Boolean,
        private val enrolled: EnrolmentKind?,
    ) : MasterKeyStore {
        override suspend fun isBiometricAvailable(): Boolean = available
        override suspend fun enrolledKind(): EnrolmentKind? = enrolled
        override suspend fun enroll(masterKey: MasterKey, kind: EnrolmentKind) = Unit
        override suspend fun unwrap(): MasterKey = MasterKey(ByteArray(32))
        override suspend fun clear() = Unit
        override suspend fun enrollWorkerKey(masterKey: MasterKey) = Unit
        override suspend fun unwrapWorkerKey(): MasterKey? = null
        override suspend fun clearWorkerKey() = Unit
    }

    private class FakeAuthRepository : AuthRepository {
        var loggedOut = false
        override suspend fun login(email: String, password: String) =
            Result.Failure(DataError.Remote.SERVER_ERROR)
        override suspend fun register(email: String, password: String) =
            Result.Failure(DataError.Remote.SERVER_ERROR)
        override suspend fun verifyEmail(token: String): EmptyResult<DataError> =
            Result.Success(Unit)
        override suspend fun resendVerification(email: String): EmptyResult<DataError> =
            Result.Success(Unit)
        override suspend fun changePassword(
            oldPassword: String,
            newPassword: String,
        ): EmptyResult<DataError> = Result.Success(Unit)
        override suspend fun confirmPasswordChange(token: String): EmptyResult<DataError> =
            Result.Success(Unit)
        override suspend fun logout(): EmptyResult<DataError.Remote> {
            loggedOut = true
            return Result.Success(Unit)
        }
        override suspend fun refreshToken() = Result.Failure(DataError.Remote.SERVER_ERROR)
        override suspend fun unlockWithPassword(password: String): EmptyResult<DataError> =
            Result.Success(Unit)
    }
}
