package com.plcoding.foldio.core.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import com.plcoding.foldio.auth.data.token.SecureTokenStorage
import com.plcoding.foldio.auth.data.token.SecureTokenStore
import com.plcoding.foldio.auth.platform.AuthDeepLinkRouter
import com.plcoding.foldio.auth.platform.BiometricActivityHolder
import com.plcoding.foldio.core.data.encryption.CryptoProvider
import com.plcoding.foldio.core.data.network.NetworkObserver
import com.plcoding.foldio.core.data.network.NetworkObserverImpl
import com.plcoding.foldio.core.database.DatabaseFactory
import com.plcoding.foldio.core.database.DatabasePassphraseProvider
import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import com.plcoding.foldio.core.domain.crypto.AndroidMasterKeyStore
import com.plcoding.foldio.core.domain.crypto.MasterKeyStore
import com.plcoding.foldio.core.preferences.OnboardingPreferences
import com.plcoding.foldio.core.preferences.OnboardingPreferencesImpl
import okio.Path.Companion.toPath
import org.koin.android.ext.koin.androidContext
import org.koin.core.module.Module
import org.koin.dsl.bind
import org.koin.dsl.module

private const val SESSION_DATASTORE_FILE = "foldio_session.preferences_pb"

/**
 * Creates the app-wide [DataStore] that [SecureTokenStorage] writes encrypted tokens
 * to. The file lives in the app's private files directory so it is sandboxed to
 * Foldio; the data stored there is additionally AES-256 encrypted via
 * [CryptoProvider] before being written.
 */
private fun provideSessionDataStore(context: Context): DataStore<Preferences> {
    return PreferenceDataStoreFactory.createWithPath(
        produceFile = {
            context.filesDir
                .resolve(SESSION_DATASTORE_FILE)
                .absolutePath
                .toPath()
        },
    )
}

actual val platformModule: Module = module {
    single { CryptoProvider() }
    single { DatabasePassphraseProvider(androidContext(), get()) }
    single { DatabaseFactory(androidContext(), get()) }
    single { NetworkObserverImpl(androidContext()) } bind NetworkObserver::class
    single { AuthDeepLinkRouter() }
    single { BiometricActivityHolder() }
    // PasswordKdf is bound once in authModule (commonMain) — its no-arg `expect`
    // constructor resolves to the Android actual via expect/actual at runtime, so
    // this platform module does NOT bind it (would be a duplicate definition).
    // MasterKeyStore IS bound here because the Android actual takes (Context, CryptoProvider).
    single<MasterKeyStore> { AndroidMasterKeyStore(androidContext(), get(), get()) }

    single<DataStore<Preferences>> { provideSessionDataStore(androidContext()) }

    single {
        SecureTokenStorage(
            dataStore = get(),
            cryptoProvider = get(),
            dispatchers = get<DispatcherProvider>(),
        )
    } bind SecureTokenStore::class

    // Onboarding flag is device-local (AC-001-059). Reuses the existing session
    // DataStore file — Preferences DataStore is keyed by String, so the unencrypted
    // boolean onboarding flag cannot collide with the encrypted token entries.
    single {
        OnboardingPreferencesImpl(
            dataStore = get(),
            dispatchers = get<DispatcherProvider>(),
        )
    } bind OnboardingPreferences::class

    // FIX-LOOP-5 — notifications rationale (Figma 1:1387). The actual
    // OS-level permission flow is owned by MoKo Permissions inside
    // NotificationsRationaleScreen — no platform binding needed here.
}
