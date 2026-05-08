package com.plcoding.foldio.core.di

import com.plcoding.foldio.auth.data.token.SecureTokenStorage
import com.plcoding.foldio.auth.data.token.SecureTokenStore
import com.plcoding.foldio.auth.platform.AuthDeepLinkRouter
import com.plcoding.foldio.core.data.encryption.CryptoProvider
import com.plcoding.foldio.core.data.network.NetworkObserver
import com.plcoding.foldio.core.data.network.NetworkObserverImpl
import com.plcoding.foldio.core.database.DatabaseFactory
import com.plcoding.foldio.core.database.DatabasePassphraseProvider
import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import com.plcoding.foldio.core.domain.crypto.IosMasterKeyStore
import com.plcoding.foldio.core.domain.crypto.MasterKeyStore
import com.plcoding.foldio.core.preferences.OnboardingPreferences
import com.plcoding.foldio.core.preferences.OnboardingPreferencesImpl
import org.koin.core.module.Module
import org.koin.dsl.bind
import org.koin.dsl.module

actual val platformModule: Module = module {
    single { CryptoProvider() }
    single { DatabasePassphraseProvider(get()) }
    single { DatabaseFactory(get()) }
    single { NetworkObserverImpl() } bind NetworkObserver::class

    single { AuthDeepLinkRouter() }
    // PasswordKdf is bound once in authModule (commonMain) — its no-arg `expect`
    // constructor resolves to the iOS actual via expect/actual at runtime, so this
    // platform module does NOT bind it (would be a duplicate definition).
    // MasterKeyStore IS bound here because the iOS actual takes no constructor args
    // but needs platform-specific selection (IosMasterKeyStore vs AndroidMasterKeyStore).
    single<MasterKeyStore> { IosMasterKeyStore() }

    // iOS SecureTokenStorage uses Keychain directly — no DataStore or CryptoProvider
    // needed, since Keychain entries are already encrypted at rest by the OS.
    single {
        SecureTokenStorage(dispatchers = get<DispatcherProvider>())
    } bind SecureTokenStore::class

    // Onboarding flag is device-local (AC-001-059). NSUserDefaults is scoped to the
    // app bundle and cleared on uninstall, satisfying AC-001-060.
    single {
        OnboardingPreferencesImpl(dispatchers = get<DispatcherProvider>())
    } bind OnboardingPreferences::class
}
