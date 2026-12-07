package com.plcoding.foldio.core.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.DataStoreFactory
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import com.plcoding.foldio.auth.data.token.EncryptedSessionDataSerializer
import com.plcoding.foldio.auth.data.token.SecureTokenStorage
import com.plcoding.foldio.auth.data.token.SecureTokenStore
import com.plcoding.foldio.auth.di.ApplicationScopeQualifier
import com.plcoding.foldio.auth.data.token.SessionData
import com.plcoding.foldio.auth.data.token.SessionDataStore
import com.plcoding.foldio.auth.platform.AuthDeepLinkRouter
import com.plcoding.foldio.auth.platform.BiometricActivityHolder
import com.plcoding.foldio.core.data.encryption.CryptoProvider
import com.plcoding.foldio.core.data.network.AndroidDeviceIdProvider
import com.plcoding.foldio.core.data.network.DeviceIdProvider
import com.plcoding.foldio.core.data.lifecycle.AppLifecycleObserver
import com.plcoding.foldio.core.data.lifecycle.AppLifecycleObserverImpl
import com.plcoding.foldio.core.data.network.NetworkObserver
import com.plcoding.foldio.core.data.network.NetworkObserverImpl
import com.plcoding.foldio.core.database.DatabaseFactory
import com.plcoding.foldio.core.database.DatabasePassphraseProvider
import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import com.plcoding.foldio.core.domain.crypto.AndroidLocalDekSealer
import com.plcoding.foldio.core.domain.crypto.AndroidMasterKeyStore
import com.plcoding.foldio.core.domain.crypto.LocalDekSealer
import com.plcoding.foldio.core.domain.crypto.MasterKeyStore
import com.plcoding.foldio.deviceinfo.domain.AndroidDeviceInfoProvider
import com.plcoding.foldio.deviceinfo.domain.DeviceInfoProvider
import com.plcoding.foldio.core.preferences.OnboardingPreferences
import com.plcoding.foldio.core.preferences.OnboardingPreferencesImpl
import com.plcoding.foldio.settings.data.AndroidCacheManager
import com.plcoding.foldio.settings.domain.CacheManager
import com.plcoding.foldio.core.data.AndroidDeviceStorageProvider
import com.plcoding.foldio.core.data.AndroidDiskSpaceProbe
import com.plcoding.foldio.core.domain.DiskSpaceProbe
import com.plcoding.foldio.core.domain.storage.DeviceStorageProvider
import com.plcoding.foldio.downloads.data.AndroidBackgroundDownloadScheduler
import com.plcoding.foldio.downloads.data.AndroidBackgroundRefreshScheduler
import com.plcoding.foldio.downloads.data.DownloadRefreshReconciler
import com.plcoding.foldio.downloads.data.AndroidOpenEditGuard
import com.plcoding.foldio.downloads.data.AndroidFileDownloadCacheStore
import com.plcoding.foldio.downloads.domain.BackgroundDownloadScheduler
import com.plcoding.foldio.downloads.domain.BackgroundRefreshScheduler
import com.plcoding.foldio.downloads.domain.OpenEditGuard
import com.plcoding.foldio.downloads.domain.DownloadCacheStore
import com.plcoding.foldio.core.domain.BackgroundExportScheduler
import com.plcoding.foldio.downloads.data.AndroidBackgroundExportScheduler
import com.plcoding.foldio.downloads.data.ExportDekPreparer
import com.plcoding.foldio.downloads.data.AndroidExportCipherStore
import com.plcoding.foldio.downloads.data.DownloadsFolderWriter
import com.plcoding.foldio.externaledit.domain.ExportCipherStore
import com.plcoding.foldio.externaledit.data.AndroidEditEnvelopeCacheStore
import com.plcoding.foldio.externaledit.domain.EditEnvelopeCacheStore
import com.plcoding.foldio.externaledit.data.EditEnvelopeSweeperScheduler
import com.plcoding.foldio.externaledit.data.EditTempStore
import com.plcoding.foldio.externaledit.domain.EditTempCleaner
import com.plcoding.foldio.externaledit.data.EditTempSweeper
import com.plcoding.foldio.externaledit.data.ExternalEditCoordinator
import com.plcoding.foldio.externaledit.domain.AndroidExternalEditor
import com.plcoding.foldio.externaledit.domain.ExternalEditor
import com.plcoding.foldio.upload.data.AndroidBackgroundUploadScheduler
import com.plcoding.foldio.upload.data.AndroidFileTempCipherStore
import com.plcoding.foldio.upload.data.AndroidSourceFileFactory
import com.plcoding.foldio.upload.domain.BackgroundUploadScheduler
import com.plcoding.foldio.upload.data.TempCipherStore
import com.plcoding.foldio.upload.domain.UploadProgressObserver
import com.plcoding.foldio.upload.domain.UploadProgressSource
import com.plcoding.foldio.upload.data.WorkManagerUploadProgressSource
import com.plcoding.foldio.upload.domain.SourceFileFactory
import okio.Path.Companion.toPath
import org.koin.android.ext.koin.androidContext
import org.koin.core.module.Module
import org.koin.dsl.bind
import org.koin.dsl.binds
import org.koin.dsl.module

// Onboarding flag (Preferences-backed). Separate file from the session
// blob so SecureTokenStorage writes don't contend with onboarding flag
// reads.
private const val ONBOARDING_DATASTORE_FILE = "foldio_onboarding.preferences_pb"

// Single-blob DataStore<SessionData> file. JSON-encoded then wrapped in
// CryptoProvider's AES-256-CBC envelope before writing.
private const val SESSION_DATASTORE_FILE = "foldio_session.pb"

/**
 * Onboarding-flag DataStore (Preferences-backed). Holds the device-local
 * onboarding flag (AC-001-059) only.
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
 *
 * Returned wrapped in [SessionDataStore] so Koin can resolve it without
 * colliding with the `DataStore<Preferences>` binding (both erase to the
 * same `DataStore` class on the JVM).
 */
private fun provideSessionDataStore(
    context: Context,
    cryptoProvider: CryptoProvider,
): SessionDataStore {
    val delegate: DataStore<SessionData> = DataStoreFactory.create(
        serializer = EncryptedSessionDataSerializer(cryptoProvider),
        produceFile = { context.filesDir.resolve(SESSION_DATASTORE_FILE) },
    )
    return SessionDataStore(delegate)
}

actual val platformModule: Module = module {
    single { CryptoProvider() }
    single { DatabasePassphraseProvider(androidContext(), get()) }
    single { DatabaseFactory(androidContext(), get()) }
    single {
        NetworkObserverImpl(
            context = androidContext(),
            scope = get(qualifier = ApplicationScopeQualifier),
        )
    } bind NetworkObserver::class
    single { AppLifecycleObserverImpl(get()) } bind AppLifecycleObserver::class
    single<DeviceIdProvider> { AndroidDeviceIdProvider(androidContext()) }
    single<DeviceInfoProvider> { AndroidDeviceInfoProvider() }
    single { AuthDeepLinkRouter() }
    single { BiometricActivityHolder() }
    // PasswordKdf is bound once in authModule (commonMain) — its no-arg `expect`
    // constructor resolves to the Android actual via expect/actual at runtime, so
    // this platform module does NOT bind it (would be a duplicate definition).
    // MasterKeyStore IS bound here because the Android actual takes (Context, CryptoProvider).
    single<MasterKeyStore> { AndroidMasterKeyStore(androidContext(), get(), get(), get()) }
    // ADR-038: device key that seals per-file DEKs for Workers.
    single<LocalDekSealer> { AndroidLocalDekSealer(get()) }

    single<DataStore<Preferences>> { provideOnboardingDataStore(androidContext()) }
    single { provideSessionDataStore(androidContext(), get()) }

    single {
        SecureTokenStorage(
            sessionDataStore = get(),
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

    single<SourceFileFactory> { AndroidSourceFileFactory(androidContext().contentResolver, get()) }

    // R5.2c — BackgroundUploadScheduler Android binding. Bound here (not in
    // uploadModule) because the actual takes the Android Context.
    single<BackgroundUploadScheduler> {
        AndroidBackgroundUploadScheduler(
            context = androidContext(),
            dispatchers = get(),
            syncPreferences = get(),
            pendingUploadDao = get(),
        )
    }

    // R5.2c — TempCipherStore Android binding. File-backed, replaces R5.1's
    // InMemoryTempCipherStore. Required for resume-after-process-death per
    // ADR-011: in-memory chunks vanish on `am force-stop`, surfacing as
    // `unknown handle: mem://...` and `Result.failure()` on Worker resume
    // (observed in PR #105 user testing).
    single<TempCipherStore> { AndroidFileTempCipherStore(androidContext(), get()) }

    // R5.4 (ADR-019) — DownloadCacheStore Android binding. File-backed under
    // filesDir/download_cipher_cache (NOT cacheDir — an offline file must not
    // be OS-reclaimable). Stores the encrypted-at-rest download envelope.
    single<DownloadCacheStore> { AndroidFileDownloadCacheStore(androidContext(), get()) }

    // W5b — free-disk probe for the resumable-download pre-flight space check.
    single<DiskSpaceProbe> { AndroidDiskSpaceProbe(androidContext(), get()) }

    // Unit 2 (#162) — DeviceStorageProvider Android binding. Reads StatFs +
    // StorageStatsManager (own uid only) for the Settings → Storage breakdown.
    // Bound here (not in settingsModule) because the actual takes the Android
    // Context — same convention as DiskSpaceProbe. settingsModule's
    // DeviceStorageRepository autowires this provider.
    single<DeviceStorageProvider> { AndroidDeviceStorageProvider(androidContext(), get()) }

    // W5b PR3 — BackgroundDownloadScheduler Android binding (WorkManager).
    // Replaced the PR2 NoOp placeholder. Bound here (not in downloadsModule)
    // because the actual takes the Android Context — same convention as
    // BackgroundUploadScheduler.
    single<BackgroundDownloadScheduler> {
        AndroidBackgroundDownloadScheduler(
            context = androidContext(),
            dispatchers = get(),
            syncPreferences = get(),
            downloadDao = get(),
        )
    }

    // Phase J (issue #199) — BackgroundRefreshScheduler Android binding
    // (WorkManager). Replaces the commonMain NoOpBackgroundRefreshScheduler
    // placeholder (left bound until the iOS actual lands as the coordinated
    // final step). Bound here (not in downloadsModule) because the actual takes
    // the Android Context — same convention as BackgroundDownloadScheduler. The
    // unique-work key is `refresh-$fileId` (versionless), which can NEVER collide
    // with the W5b `download-$fileId-$versionId` key.
    single<BackgroundRefreshScheduler> {
        AndroidBackgroundRefreshScheduler(
            context = androidContext(),
            logger = get(),
            syncPreferences = get(),
        )
    }

    // Phase J (issue #199) — OpenEditGuard Android binding. Delegates to the
    // process-heap pin map in ExternalEditCoordinator so a proactive background
    // refresh skips a file the user has open in a SAF external editor. Bound
    // platform-side because the Android actual depends on the androidMain-only
    // ExternalEditCoordinator.
    single<OpenEditGuard> { AndroidOpenEditGuard(coordinator = get()) }

    // ADR-026 — EditEnvelopeCacheStore Android binding. File-backed under
    // cacheDir/edit_envelope_cache (NOT filesDir — warm-cache bytes are
    // re-derivable from /download-url and SHOULD be OS-reclaimable under
    // storage pressure). Sibling to DownloadCacheStore with deliberately
    // transient semantics — populated as a side-effect of every successful
    // ExternalEditCoordinator.resolvePlaintext network leg.
    single<EditEnvelopeCacheStore> {
        AndroidEditEnvelopeCacheStore(androidContext(), get())
    }

    // Reap-side view of filesDir/export_cipher for ExportCipherSweeper. Bound
    // platform-side because the staging dir is a platform concept; the writer
    // (DownloadExportWorker) still owns allocation + happy-path deletion.
    single<ExportCipherStore> {
        AndroidExportCipherStore(context = androidContext(), dispatchers = get())
    }

    // R5.2c — Worker terminal-state observer. ViewModel collects this in
    // onStart() to fire the post-Worker terminal snackbars
    // (UploadCompleted / UploadFailed) per AC-R5-2c-037. The Android
    // source wraps WorkManager.getWorkInfosByTagFlow; the observer wrapper
    // lives in commonMain so the ViewModel binding doesn't need to know
    // about platform actuals.
    single<UploadProgressSource> { WorkManagerUploadProgressSource(androidContext(), get()) }
    single { UploadProgressObserver(get()) }

    // Settings (Wave 6) — CacheManager Android binding. Bound here (not in
    // settingsModule) because the actual takes the Android Context to reach
    // `cacheDir`. Operates only on the evictable decrypt-on-access cache.
    single<CacheManager> {
        AndroidCacheManager(
            context = androidContext(),
            // ADR-026 Phase F — Clear cache also drops the warm-cache so
            // the Settings affordance gives a single knob for ALL transient
            // caches. Persistent downloads are still managed from Offline
            // Files only.
            editEnvelopeCacheStore = get(),
            editEnvelopeDao = get(),
            // U5-FUNC-007 — clear cache also drops the transient decrypted
            // plaintext temp (noBackupFilesDir/edit_temp) so the device-storage
            // "Foldio cache" bar drops to ~0 after a clear. Injected via the
            // narrow EditTempCleaner seam (not the concrete sibling-feature class).
            editTempCleaner = get(),
            // Reaps orphaned export staging ciphertext. Same sweeper the boot
            // sweep uses, so Clear cache inherits its live-export guards.
            exportCipherSweeper = get(),
            dispatchers = get(),
        )
    }

    // External-Edit (track D, ADR-020). The DocumentsProvider is OS-instantiated
    // and pulls these from the global Koin context; the ExternalEditor impl
    // takes the Context + the shared BiometricActivityHolder to reach the
    // foreground Activity.
    single {
        EditTempStore(
            context = androidContext(),
            backgroundUploadScheduler = get<BackgroundUploadScheduler>(),
            editKeyStore = get(),
            logger = get(),
        )
    }
    // Narrow seam for Settings "Clear cache" (constitution §II — no settings/data
    // → externaledit/data dependency); same singleton instance, interface key.
    single<EditTempCleaner> { get<EditTempStore>() }
    single {
        ExternalEditCoordinator(
            fileRepository = get(),
            // VersionRepository drives the past-version View/Download path
            // (W5' preview pivot — #165 / #172): docIds like
            // "$fileId#$versionId" resolve plaintext for the requested
            // historical version, not always currentVersionId.
            versionRepository = get(),
            downloadCacheStore = get(),
            downloadDao = get(),
            // ADR-026 Phase I — lazy refresh of pinned files on Edit-open
            // (pinned + online + server ahead → refresh persistent cache).
            downloadRepository = get(),
            networkObserver = get(),
            fileDecryptor = get(),
            fileContentResolver = get(),
            backgroundUploadScheduler = get(),
            // Issue 1 — pending-local-edit priority on edit-open. Both bound in
            // UploadModule (PendingUploadQuery / PreservedTempDecoder); MasterKeyVault
            // is the same in-memory foreground key DefaultFileDecryptor reads.
            pendingUploads = get(),
            preservedTempDecoder = get(),
            masterKeyVault = get(),
            editTempStore = get(),
            // ADR-026 Phase C — warm-cache leg between persistent cache
            // and network. Side-effect write on every successful network
            // fetch + opportunistic post-write sweep.
            editEnvelopeCacheStore = get(),
            editEnvelopeDao = get(),
            editEnvelopeSweeper = get(),
            editErrorSignal = get(),
            editKeyStore = get(),
            applicationScope = get(qualifier = ApplicationScopeQualifier),
            dispatchers = get<DispatcherProvider>(),
            logger = get(),
        )
    }
    // #298: AndroidExternalEditor.download enqueues a foreground export Worker
    // (DownloadExportWorker) that writes the decrypted plaintext directly into
    // the public Download/Foldio/ folder via MediaStore. The Worker — not the
    // editor — owns the DownloadsFolderWriter now (it does the MediaStore write
    // on its own thread, surviving app-kill). The writer is process-scoped (no
    // Activity reference).
    single { DownloadsFolderWriter(androidContext()) }
    single<BackgroundExportScheduler> {
        AndroidBackgroundExportScheduler(
            context = androidContext(),
            dispatchers = get(),
            syncPreferences = get(),
            exportDekPreparer = ExportDekPreparer(
                downloadDao = get(),
                apiService = get(),
                dekPreparer = get(),
            ),
        )
    }
    single<ExternalEditor> {
        AndroidExternalEditor(
            context = androidContext(),
            activityHolder = get<BiometricActivityHolder>(),
            backgroundExportScheduler = get(),
            logger = get(),
        )
    }

    // Orphan-temp sweep runs at boot: createdAtStart constructs the sweeper
    // during initKoin, whose init launches the directory walk off the main
    // thread on the process-lifetime application scope (WARN-002 — structured,
    // not a floating scope). Keeps EditTempStore internal to this module.
    single(createdAtStart = true) {
        EditTempSweeper(
            editTempStore = get(),
            applicationScope = get(qualifier = ApplicationScopeQualifier),
            dispatchers = get<DispatcherProvider>(),
        )
    }

    // ADR-026 §7 — daily periodic Worker that runs the warm-cache sweep on a
    // 24 h cadence. The scheduler enqueues a `PeriodicWorkRequest` with
    // `ExistingPeriodicWorkPolicy.KEEP` so re-launches don't churn the
    // schedule. Bound as `createdAtStart` so registration happens once at
    // boot — keeps the Worker class `internal` to composeApp (same
    // visibility discipline as UploadWorker / ExternalEditUploadWorker).
    single(createdAtStart = true) {
        EditEnvelopeSweeperScheduler(context = androidContext())
    }

    // Phase J (issue #199) — app-start catch-up reconcile. createdAtStart
    // constructs this during initKoin; its init launches a SINGLE
    // DownloadsAligner.reconcileAll() pass on the process-lifetime application
    // scope (structured, not a floating scope — same discipline as
    // EditTempSweeper). reconcileAll iterates COMPLETED pins, compares the
    // freshly-synced currentVersionId, and funnels stale ones through the SAME
    // budget gate as the live SSE path — covering events missed while the app
    // was killed beyond SSE Last-Event-ID replay. Fire-and-forget: the aligner
    // absorbs its own failures and never blocks boot. Fires once per launch.
    single(createdAtStart = true) {
        DownloadRefreshReconciler(
            aligner = get(),
            scheduler = get(),
            applicationScope = get(qualifier = ApplicationScopeQualifier),
            dispatchers = get(),
        )
    }
}
