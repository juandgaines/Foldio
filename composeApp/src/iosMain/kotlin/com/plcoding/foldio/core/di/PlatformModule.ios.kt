package com.plcoding.foldio.core.di

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.plcoding.foldio.auth.data.token.SecureTokenStorage
import com.plcoding.foldio.auth.data.token.SecureTokenStore
import com.plcoding.foldio.auth.platform.AuthDeepLinkRouter
import com.plcoding.foldio.core.data.encryption.CryptoProvider
import com.plcoding.foldio.core.data.network.DeviceIdProvider
import com.plcoding.foldio.core.data.network.IosDeviceIdProvider
import com.plcoding.foldio.core.data.lifecycle.AppLifecycleObserver
import com.plcoding.foldio.core.data.lifecycle.AppLifecycleObserverImpl
import com.plcoding.foldio.core.data.network.NetworkObserver
import com.plcoding.foldio.core.data.network.NetworkObserverImpl
import com.plcoding.foldio.core.database.DatabaseFactory
import com.plcoding.foldio.core.database.DatabasePassphraseProvider
import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import com.plcoding.foldio.core.domain.crypto.IosMasterKeyStore
import com.plcoding.foldio.core.domain.crypto.MasterKeyStore
import com.plcoding.foldio.deviceinfo.domain.DeviceInfoProvider
import com.plcoding.foldio.deviceinfo.domain.IosDeviceInfoProvider
import com.plcoding.foldio.core.preferences.OnboardingPreferences
import com.plcoding.foldio.core.preferences.OnboardingPreferencesImpl
import com.plcoding.foldio.settings.data.IosCacheManager
import com.plcoding.foldio.settings.domain.CacheManager
import com.plcoding.foldio.core.data.IosDeviceStorageProvider
import com.plcoding.foldio.core.data.IosDiskSpaceProbe
import com.plcoding.foldio.core.domain.DiskSpaceProbe
import com.plcoding.foldio.core.domain.storage.DeviceStorageProvider
import com.plcoding.foldio.downloads.data.IosBackgroundDownloadScheduler
import com.plcoding.foldio.auth.di.ApplicationScopeQualifier
import com.plcoding.foldio.downloads.data.IosBackgroundRefreshScheduler
import com.plcoding.foldio.downloads.data.DownloadRefreshReconciler
import com.plcoding.foldio.downloads.data.NoOpOpenEditGuard
import com.plcoding.foldio.downloads.data.IosFileDownloadCacheStore
import com.plcoding.foldio.downloads.domain.BackgroundDownloadScheduler
import com.plcoding.foldio.downloads.domain.BackgroundRefreshScheduler
import com.plcoding.foldio.downloads.domain.OpenEditGuard
import com.plcoding.foldio.downloads.domain.DownloadCacheStore
import com.plcoding.foldio.externaledit.data.IosEditCaptureReconciler
import com.plcoding.foldio.externaledit.data.IosEditEnvelopeBGTaskScheduler
import com.plcoding.foldio.externaledit.data.IosEditEnvelopeCacheStore
import com.plcoding.foldio.externaledit.data.IosEditExchangeStore
import com.plcoding.foldio.externaledit.data.IosFileProviderDomainRegistrar
import com.plcoding.foldio.externaledit.domain.EditEnvelopeCacheStore
import com.plcoding.foldio.externaledit.domain.ExternalEditor
import com.plcoding.foldio.externaledit.domain.IosExternalEditor
import com.plcoding.foldio.upload.domain.BackgroundUploadScheduler
import com.plcoding.foldio.upload.data.IosBackgroundUploadScheduler
import com.plcoding.foldio.upload.data.IosFileTempCipherStore
import com.plcoding.foldio.upload.data.IosSourceFileFactory
import com.plcoding.foldio.upload.data.IosUploadProgressSource
import com.plcoding.foldio.upload.data.TempCipherStore
import com.plcoding.foldio.upload.domain.UploadProgressObserver
import com.plcoding.foldio.upload.domain.UploadProgressSource
import com.plcoding.foldio.upload.domain.SourceFileFactory
import okio.Path.Companion.toPath
import org.koin.core.module.Module
import org.koin.dsl.bind
import org.koin.dsl.module
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSUserDomainMask

private const val SESSION_DATASTORE_FILE = "session.preferences_pb"

@OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
private fun documentDirectory(): String {
    val url = NSFileManager.defaultManager.URLForDirectory(
        directory = NSDocumentDirectory,
        inDomain = NSUserDomainMask,
        appropriateForURL = null,
        create = false,
        error = null,
    )?.path
    return requireNotNull(url) { "iOS NSDocumentDirectory unavailable" }
}

/**
 * iOS counterpart to Android's `provideSessionDataStore`. Creates the same
 * `DataStore<Preferences>` instance the rest of the KMP code expects (used by
 * `DataStoreSyncPreferences` + the new `DataStoreKdfParamsCache`). Backed by an
 * okio file in the app's `NSDocumentDirectory` — sandboxed to Foldio, wiped on
 * uninstall like every other auth-relevant artifact.
 */
private fun provideSessionDataStore(): DataStore<Preferences> {
    return PreferenceDataStoreFactory.createWithPath(
        produceFile = {
            "${documentDirectory()}/$SESSION_DATASTORE_FILE".toPath()
        },
    )
}

actual val platformModule: Module = module {
    single { CryptoProvider() }
    single { DatabasePassphraseProvider(get()) }
    single { DatabaseFactory(get()) }
    single {
        NetworkObserverImpl(scope = get(qualifier = ApplicationScopeQualifier))
    } bind NetworkObserver::class
    single { AppLifecycleObserverImpl(get()) } bind AppLifecycleObserver::class
    single<DeviceIdProvider> { IosDeviceIdProvider() }
    single<DeviceInfoProvider> { IosDeviceInfoProvider() }

    single { AuthDeepLinkRouter() }
    // PasswordKdf is bound once in authModule (commonMain) — its no-arg `expect`
    // constructor resolves to the iOS actual via expect/actual at runtime, so this
    // platform module does NOT bind it (would be a duplicate definition).
    // MasterKeyStore IS bound here because the iOS actual takes no constructor args
    // but needs platform-specific selection (IosMasterKeyStore vs AndroidMasterKeyStore).
    single<MasterKeyStore> { IosMasterKeyStore(get(), get()) }

    // iOS SecureTokenStorage uses Keychain directly — no DataStore or CryptoProvider
    // needed, since Keychain entries are already encrypted at rest by the OS.
    single {
        SecureTokenStorage(
            dispatchers = get<DispatcherProvider>(),
            logger = get(),
        )
    } bind SecureTokenStore::class

    // Shared session DataStore for KMP-ported code that wants a `DataStore<Preferences>`
    // — non-sensitive only (sync cursor, KDF params cache). Sensitive bytes go through
    // SecureTokenStorage / MasterKeyStore (Keychain-backed) instead. EXT-004.
    single<DataStore<Preferences>> { provideSessionDataStore() }

    // Onboarding flag is device-local (AC-001-059). NSUserDefaults is scoped to the
    // app bundle and cleared on uninstall, satisfying AC-001-060.
    single {
        OnboardingPreferencesImpl(dispatchers = get<DispatcherProvider>())
    } bind OnboardingPreferences::class

    // FIX-LOOP-5 — notifications rationale (Figma 1:1387). MoKo Permissions
    // owns the OS-level prompt inside NotificationsRationaleScreen; no
    // platform binding needed here.

    single<SourceFileFactory> { IosSourceFileFactory(get()) }

    // R5.2c — BGTaskScheduler-backed background upload scheduler. The
    // launch handler is registered on the Swift side in `iosApp/iosApp/
    // iOSApp.swift` and calls back into Kotlin via
    // `UploadBGTaskHandlerKt.handleUploadBackgroundTask`.
    single<BackgroundUploadScheduler> {
        IosBackgroundUploadScheduler(
            dispatchers = get(),
            logger = get(),
        )
    }

    // R5.2c — Worker terminal-state observer; W5a (ADR-017) adds the durable
    // `observeActivity()` feed (combines `pendingUploadDao.observeAll()` with
    // the single-active BGTask run-state from `IosUploadRunningProgressBus`),
    // hence the DAO dependency. Bound here so the ViewModel can resolve it
    // platform-neutrally.
    single<UploadProgressSource> { IosUploadProgressSource(pendingUploadDao = get()) }
    single { UploadProgressObserver(get()) }

    // R5.2c — TempCipherStore iOS binding. File-backed under
    // NSDocumentDirectory/upload_temp_cipher/<uploadId>.bin so the BGTask
    // handler can read previously-written chunks after the app process
    // exits. Matches AndroidFileTempCipherStore's contract — same handle
    // shape (`file://<absolute path>`) keeps UploadRepositoryImpl
    // platform-agnostic.
    single<TempCipherStore> { IosFileTempCipherStore(get()) }

    // Settings (Wave 6) — CacheManager iOS binding. Operates on the evictable
    // decrypt-on-access cache under NSCachesDirectory + the ADR-026 warm
    // cache. Bound here for symmetry with the Android binding and because
    // it touches platform directories.
    single<CacheManager> {
        IosCacheManager(
            // ADR-026 Phase F — Clear cache also drops the warm-cache so
            // the Settings affordance gives a single knob for ALL transient
            // caches.
            editEnvelopeCacheStore = get(),
            editEnvelopeDao = get(),
            dispatchers = get(),
        )
    }

    // R5.4 (ADR-019) — DownloadCacheStore iOS binding. File-backed under
    // NSDocumentDirectory/download_cipher_cache (NOT caches/temp — an offline
    // file must survive storage-pressure reclamation). Same file:// handle
    // shape as Android so DownloadRepositoryImpl stays platform-agnostic.
    single<DownloadCacheStore> { IosFileDownloadCacheStore(get()) }

    // W5b — free-disk probe for the resumable-download pre-flight space check.
    single<DiskSpaceProbe> { IosDiskSpaceProbe(get()) }

    // Settings Storage redesign (#162, Unit 2) — device-storage breakdown.
    // Reports raw volume size/free + Foldio app-data/cache footprint; the
    // commonMain DeviceStorageRepository derives otherApps/foldio segments.
    // appCacheBytes sums the SAME NSCachesDirectory dirs IosCacheManager clears.
    single<DeviceStorageProvider> { IosDeviceStorageProvider(get()) }

    // W5b PR4 — silent BGProcessingTask-backed download scheduler. The launch
    // handler is registered on the Swift side in `iosApp/iosApp/iOSApp.swift`
    // against `IosBackgroundDownloadScheduler.TASK_IDENTIFIER` and calls back
    // into Kotlin via `IosDownloadBGTaskHandlerKt.handleDownloadBackgroundTask`.
    // Platform-only binding (no commonMain default — same convention as
    // BackgroundUploadScheduler).
    single<BackgroundDownloadScheduler> {
        IosBackgroundDownloadScheduler(
            dispatchers = get(),
            logger = get(),
        )
    }

    // Phase J (issue #199) — BackgroundRefreshScheduler iOS binding
    // (BGProcessingTask, identifier `com.plcoding.foldio.downloadRefresh`).
    // Platform-only binding — the commonMain NoOp placeholder is removed in the
    // same Slice 4 change so each platform has exactly ONE binding (its actual),
    // matching the BackgroundDownloadScheduler convention. The launch handler is
    // registered Swift-side in `iosApp/iosApp/iOSApp.swift` against
    // `IosBackgroundRefreshScheduler.TASK_IDENTIFIER` and calls back via
    // `IosDownloadRefreshBGTaskHandlerKt.handleDownloadRefreshBackgroundTask`.
    single<BackgroundRefreshScheduler> {
        IosBackgroundRefreshScheduler(
            dispatchers = get(),
            logger = get(),
        )
    }

    // Phase J (issue #199) — app-start catch-up reconcile (shared commonMain
    // DownloadRefreshReconciler, bound per-platform). createdAtStart constructs this
    // during initKoin; its init launches a SINGLE DownloadsAligner.reconcileAll()
    // pass on the process-lifetime application scope (structured, not a floating
    // scope). Covers versions advanced while the app was killed beyond SSE
    // Last-Event-ID replay — funnelled through the SAME budget gate as the live
    // SSE path. Complements (does not double-fire with) the granted-BG-window
    // reconcile in IosDownloadRefreshBGTaskHandler — that one runs in background,
    // this on foreground launch; the gate's 5-min rate limit dedups any overlap.
    single(createdAtStart = true) {
        DownloadRefreshReconciler(
            aligner = get(),
            scheduler = get(),
            applicationScope = get(qualifier = ApplicationScopeQualifier),
            dispatchers = get(),
        )
    }

    // Phase J (issue #199) — OpenEditGuard iOS binding. No-op: iOS has no SAF
    // external-edit surface today (IosExternalEditor is a no-op), so there is
    // never an open editing session for a proactive refresh to race.
    single<OpenEditGuard> { NoOpOpenEditGuard() }

    // ADR-026 — EditEnvelopeCacheStore iOS binding. File-backed under
    // NSCachesDirectory/edit_envelope_cache (NOT NSDocumentDirectory —
    // warm-cache bytes are re-derivable and SHOULD be OS-reclaimable).
    single<EditEnvelopeCacheStore> { IosEditEnvelopeCacheStore(get()) }

    // ADR-026 §7 — daily BGAppRefreshTask submission. createdAtStart so the
    // BGAppRefreshTaskRequest is enqueued at app launch; the Swift side in
    // iosApp/iosApp/iOSApp.swift registers the launch handler against
    // `EditEnvelopeBGTaskHandler.TASK_IDENTIFIER` and delegates to its
    // `handle(task:)` entry point.
    single(createdAtStart = true) {
        IosEditEnvelopeBGTaskScheduler(logger = get())
    }

    // External-Edit (issue #153, ADR-030). iOS has no system ACTION_EDIT, so:
    //   - view()     → QLPreviewController (QuickLook) read-only preview
    //   - download() → UIActivityViewController (share sheet) save-as/open-with
    //   - edit()     → image/pdf: QuickLook in-place (Track A, done);
    //                  else: File Provider domain in-place edit (Track B), with a
    //                  share-sheet fallback when the App Group/extension isn't ready.
    single<ExternalEditor> {
        IosExternalEditor(
            fileContentResolver = get(),
            backgroundUploadScheduler = get(),
            editExchangeStore = get(),
            applicationScope = get(qualifier = ApplicationScopeQualifier),
            dispatchers = get(),
            logger = get(),
        )
    }

    // ADR-030 Track B — File Provider edit round-trip (text/markdown/docs).
    // App-Group byte shuttle between the main app and the FoldioFileProvider
    // extension; degrades gracefully (no-ops) until the App Group is configured.
    single { IosEditExchangeStore(dispatchers = get(), logger = get()) }

    // Registers the NSFileProviderDomain once at launch so an editor can open a
    // staged doc in-place. createdAtStart; benign if the extension isn't configured.
    single(createdAtStart = true) {
        IosFileProviderDomainRegistrar(
            applicationScope = get(qualifier = ApplicationScopeQualifier),
            dispatchers = get(),
            logger = get(),
        )
    }

    // Drains DIRTY exchange items into new versions (foreground didBecomeActive +
    // launch). The com.plcoding.foldio.fileProviderCapture BGTask is the backstop.
    single(createdAtStart = true) {
        IosEditCaptureReconciler(
            exchangeStore = get(),
            uploadRepository = get(),
            fileRepository = get(),
            workerMasterKeyProvider = get(),
            applicationScope = get(qualifier = ApplicationScopeQualifier),
            dispatchers = get(),
            logger = get(),
        )
    }
}
