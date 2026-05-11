package com.plcoding.foldio.core.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.DataStoreFactory
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import com.plcoding.foldio.auth.data.token.EncryptedSessionDataSerializer
import com.plcoding.foldio.auth.data.token.SecureTokenStorage
import com.plcoding.foldio.auth.data.token.SecureTokenStore
import com.plcoding.foldio.auth.data.token.SessionData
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

// Legacy DataStore file (per-field encrypted Preferences). FIX-LOOP-7 (2b)
// replaced it with [SESSION_V2_DATASTORE_FILE]. Kept as a binding only so
// other consumers (e.g. onboarding flag) can keep using a Preferences-backed
// store on the same file without contention from SecureTokenStorage writes.
private const val ONBOARDING_DATASTORE_FILE = "foldio_session.preferences_pb"

// New single-blob DataStore<SessionData> file. Different filename so the
// legacy per-field Preferences file becomes inert — no migration needed
// (the previous schema never shipped to production).
private const val SESSION_V2_DATASTORE_FILE = "foldio_session_v2.pb"

/**
 * Onboarding-flag DataStore (Preferences-backed). The session token store
 * moved to a typed `DataStore<SessionData>` in FIX-LOOP-7 (2b); this file
 * now only holds the device-local onboarding flag (AC-001-059).
 */
private fun provideOnboardingDataStore(context: Context): DataStore<Preferences> {
    return PreferenceDataStoreFactory.createWithPath(
        produceFile = {
            context.filesDir
                .resolve(ONBOARDING_DATASTORE_FILE)
                .absolutePath
                .toPath()
        },
    )
}

/**
 * Single-blob session DataStore. The whole [SessionData] is JSON-encoded
 * then wrapped in [CryptoProvider]'s AES-256-CBC envelope via
 * [EncryptedSessionDataSerializer] before being written — one encrypt +
 * one write per save instead of four.
 */
private fun provideSessionV2DataStore(
    context: Context,
    cryptoProvider: CryptoProvider,
): DataStore<SessionData> {
    return DataStoreFactory.create(
        serializer = EncryptedSessionDataSerializer(cryptoProvider),
        produceFile = { context.filesDir.resolve(SESSION_V2_DATASTORE_FILE) },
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

    single<DataStore<Preferences>> { provideOnboardingDataStore(androidContext()) }
    single<DataStore<SessionData>> { provideSessionV2DataStore(androidContext(), get()) }

    single {
        SecureTokenStorage(
            dataStore = get(),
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
