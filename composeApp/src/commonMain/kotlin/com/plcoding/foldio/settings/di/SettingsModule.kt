package com.plcoding.foldio.settings.di

import com.plcoding.foldio.settings.data.AccountApiService
import com.plcoding.foldio.settings.data.AccountRepositoryImpl
import com.plcoding.foldio.settings.data.DataStoreSettingsPreferences
import com.plcoding.foldio.settings.data.DeviceStorageRepositoryImpl
import com.plcoding.foldio.settings.data.StorageRepositoryImpl
import com.plcoding.foldio.settings.domain.AccountRepository
import com.plcoding.foldio.settings.domain.DeviceStorageRepository
import com.plcoding.foldio.settings.domain.SettingsPreferences
import com.plcoding.foldio.settings.domain.StorageRepository
import com.plcoding.foldio.settings.presentation.SettingsViewModel
import org.koin.core.module.Module
import org.koin.core.module.dsl.singleOf
import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.bind
import org.koin.dsl.module

/**
 * Koin module for the Settings feature (Wave 6, spec `011-user-settings`).
 *
 * Registered up front in [com.plcoding.foldio.core.di.initKoin] so this is the
 * only commonMain DI file the Settings track edits.
 *
 * - [SettingsPreferences] — DataStore-backed, reuses the shared
 *   `DataStore<Preferences>` bound in `PlatformModule`.
 * - [AccountRepository] / [StorageRepository] — read-only REST wrappers.
 *   `StorageRepositoryImpl` delegates to the file-management `FileRepository`
 *   rather than owning a second `/storage/usage` service.
 * - [com.plcoding.foldio.settings.domain.CacheManager] — bound platform-side
 *   (`AndroidCacheManager` / `IosCacheManager` in `PlatformModule.*`) because it
 *   touches platform cache directories. Autowired into the ViewModel from here.
 *
 * The `SettingsViewModel` (track B / dev-b-ui) is registered here too once it
 * lands.
 */
val settingsModule: Module = module {
    singleOf(::DataStoreSettingsPreferences) bind SettingsPreferences::class

    singleOf(::AccountApiService)
    singleOf(::AccountRepositoryImpl) bind AccountRepository::class

    singleOf(::StorageRepositoryImpl) bind StorageRepository::class

    // Unit 2 (#162) — physical device-storage breakdown. The DeviceStorageProvider
    // actual (AndroidDeviceStorageProvider / IosDeviceStorageProvider) is bound in
    // the platform modules; DownloadDao + DispatcherProvider are autowired.
    singleOf(::DeviceStorageRepositoryImpl) bind DeviceStorageRepository::class

    // Track B / dev-b-ui — Settings ViewModel. AuthRepository, MasterKeyStore and
    // SyncPreferences are autowired from their own modules.
    viewModelOf(::SettingsViewModel)
}
