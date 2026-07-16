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
import com.plcoding.foldio.core.domain.session.SessionCleanupParticipant
import com.plcoding.foldio.core.presentation.filepicker.PickedUrlSessionCleanup
import com.plcoding.foldio.core.presentation.filepicker.ScopedUrlRegistry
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
import com.plcoding.foldio.core.data.IosAppDirectories
import com.plcoding.foldio.core.data.IosDeviceStorageProvider
import com.plcoding.foldio.core.data.IosDiskSpaceProbe
import com.plcoding.foldio.core.domain.DiskSpaceProbe
import com.plcoding.foldio.core.domain.storage.DeviceStorageProvider
import com.plcoding.foldio.core.data.transfer.IosTransferSession
import com.plcoding.foldio.core.data.transfer.IosTransferNotifier
import com.plcoding.foldio.core.data.transfer.TransferNotifier
import com.plcoding.foldio.downloads.data.IosBackgroundDownloadScheduler
import com.plcoding.foldio.downloads.data.IosDownloadEngine
import com.plcoding.foldio.downloads.data.IosDownloadUrlSession
import com.plcoding.foldio.auth.di.ApplicationScopeQualifier
import com.plcoding.foldio.downloads.data.BgRefreshTaskSubmitter
import com.plcoding.foldio.downloads.data.IosBgRefreshTaskSubmitter
import com.plcoding.foldio.downloads.data.IosBackgroundRefreshScheduler
import com.plcoding.foldio.downloads.data.DownloadRefreshReconciler
import com.plcoding.foldio.downloads.data.NoOpOpenEditGuard
import com.plcoding.foldio.downloads.data.IosFileDownloadCacheStore
import com.plcoding.foldio.downloads.domain.BackgroundDownloadScheduler
import com.plcoding.foldio.downloads.domain.BackgroundRefreshScheduler
import com.plcoding.foldio.downloads.domain.OpenEditGuard
import com.plcoding.foldio.downloads.domain.DownloadCacheStore
import com.plcoding.foldio.sync.data.WifiOnlySyncGate
import com.plcoding.foldio.externaledit.data.IosEditCaptureReconciler
import com.plcoding.foldio.externaledit.data.IosEditEnvelopeBGTaskScheduler
import com.plcoding.foldio.externaledit.data.IosEditEnvelopeCacheStore
import com.plcoding.foldio.externaledit.data.IosEditExchangeStore
import com.plcoding.foldio.externaledit.data.IosFileProviderDomainRegistrar
import com.plcoding.foldio.externaledit.domain.EditEnvelopeCacheStore
import com.plcoding.foldio.core.domain.BackgroundExportScheduler
import com.plcoding.foldio.externaledit.data.IosBackgroundExportScheduler
import com.plcoding.foldio.externaledit.data.IosDownloadsFolderWriter
import com.plcoding.foldio.externaledit.data.IosExportCipherStore
import com.plcoding.foldio.externaledit.data.IosExportEngine
import com.plcoding.foldio.externaledit.data.IosExportNotifier
import com.plcoding.foldio.externaledit.data.IosExportUrlSession
import com.plcoding.foldio.externaledit.domain.ExportCipherStore
import com.plcoding.foldio.externaledit.domain.ExternalEditor
import com.plcoding.foldio.externaledit.domain.IosExternalEditor
import com.plcoding.foldio.auth.data.token.TokenRefresher
import com.plcoding.foldio.auth.domain.SessionManager
import com.plcoding.foldio.core.data.network.ApiKeyProvider
import com.plcoding.foldio.upload.domain.BackgroundUploadScheduler
import com.plcoding.foldio.upload.domain.UploadRepository
import com.plcoding.foldio.upload.data.AuthedChunkRequestFactory
import com.plcoding.foldio.upload.data.ChunkRequestFactory
import com.plcoding.foldio.upload.data.IosBackgroundUploadScheduler
import com.plcoding.foldio.upload.data.IosFileTempCipherStore
import com.plcoding.foldio.upload.data.IosUploadEngine
import com.plcoding.foldio.upload.data.IosUploadHandoffCoordinator
import com.plcoding.foldio.upload.data.UploadHandoffCoordinator
import com.plcoding.foldio.upload.data.IosUploadUrlSession
import com.plcoding.foldio.upload.data.WorkerMasterKeyProvider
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
import kotlinx.coroutines.withContext
import platform.UIKit.UIApplication
import platform.UIKit.UIApplicationState

private const val SESSION_DATASTORE_FILE = "session.preferences_pb"

/**
 * iOS counterpart to Android's `provideSessionDataStore`. Creates the same
 * `DataStore<Preferences>` instance the rest of the KMP code expects (used by
 * `DataStoreSyncPreferences` + the new `DataStoreKdfParamsCache`). Backed by an
 * okio file under [IosAppDirectories.appSupport] — sandboxed to Foldio and, unlike
 * Documents, not browsable in Files (ADR-036), wiped on uninstall like every other
 * auth-relevant artifact.
 */
private fun provideSessionDataStore(): DataStore<Preferences> {
    return PreferenceDataStoreFactory.createWithPath(
        produceFile = {
            "${IosAppDirectories.appSupport()}/$SESSION_DATASTORE_FILE".toPath()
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
    single { AppLifecycleObserverImpl(get(), get()) } bind AppLifecycleObserver::class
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

    // Hands back ScopedUrlRegistry.shared rather than constructing one: the
    // picker delegates reach it statically (see its KDoc), so a fresh instance
    // here would resolve none of their tokens.
    single { ScopedUrlRegistry.shared }
    single<SourceFileFactory> { IosSourceFileFactory(dispatchers = get(), registry = get()) }
    // Picked URLs point into other apps' sandboxes — drop them on logout.
    single { PickedUrlSessionCleanup(registry = get()) } bind SessionCleanupParticipant::class

    // R5.2c — BGTaskScheduler-backed background upload scheduler. The
    // launch handler is registered on the Swift side in `iosApp/iosApp/
    // iOSApp.swift` and calls back into Kotlin via
    // `UploadBGTaskHandlerKt.handleUploadBackgroundTask`.
    single<BackgroundUploadScheduler> {
        IosBackgroundUploadScheduler(
            appLifecycleObserver = get(),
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
    // AppSupport/<bundle-id>/upload_temp_cipher/<uploadId>.bin so the BGTask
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
            // Reaps orphaned export staging ciphertext. Same sweeper the boot
            // sweep uses, so Clear cache inherits its live-export guards.
            exportCipherSweeper = get(),
            dispatchers = get(),
        )
    }

    // R5.4 (ADR-019) — DownloadCacheStore iOS binding. File-backed under
    // AppSupport/<bundle-id>/download_cipher_cache (NOT caches/temp — an offline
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

    // Terminal OS notifications for background download + upload transfers. Reads the current foreground
    // state on the main thread (UIApplication.applicationState) to suppress banners while the app is on
    // screen (the in-app snackbar already shows the result); posts only for suspended-then-completed ones.
    single<TransferNotifier> {
        val dispatchers = get<DispatcherProvider>()
        IosTransferNotifier(
            isForeground = {
                withContext(dispatchers.main) {
                    val s = UIApplication.sharedApplication.applicationState
                    s == UIApplicationState.UIApplicationStateActive ||
                        s == UIApplicationState.UIApplicationStateInactive
                }
            },
            logger = get(),
        )
    }

    // PR2 — offline-download background URLSession (com.plcoding.foldio.download), replacing the
    // in-process Ktor drain. Bound ALSO as IosTransferSession so the generic handleEvents bridge
    // (ARCH-001) resolves it via getAll. The engine is createdAtStart so it eagerly recreates the
    // same-identifier session BEFORE iOS delivers a finished download's events.
    single { IosDownloadUrlSession(logger = get()) } bind IosTransferSession::class
    single(createdAtStart = true) {
        IosDownloadEngine(
            downloadDao = get(),
            cacheStore = get(),
            apiService = get(),
            diskSpaceProbe = get(),
            urlSession = get<IosDownloadUrlSession>().also { it.ensureSession() },
            notifier = get(),
            applicationScope = get(qualifier = ApplicationScopeQualifier),
            dispatchers = get(),
            logger = get(),
        )
    }

    // Starts the URLSession task (foreground/reject) + submits the silent BGProcessingTask wake.
    single<BackgroundDownloadScheduler> {
        IosBackgroundDownloadScheduler(
            engine = get(),
            dispatchers = get(),
            logger = get(),
            appLifecycleObserver = get(),
            wifiOnlySyncGate = get<WifiOnlySyncGate>(),
            applicationScope = get(qualifier = ApplicationScopeQualifier),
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
    // Named submission seam over BGTaskScheduler (replaces the former submitTaskRequest
    // constructor lambda — maintainer review: no lambdas as constructor args).
    single<BgRefreshTaskSubmitter> { IosBgRefreshTaskSubmitter(logger = get()) }

    // createdAtStart so the single reactive drain collector is alive from launch,
    // ready to receive the first foreground refresh trigger.
    single<BackgroundRefreshScheduler>(createdAtStart = true) {
        IosBackgroundRefreshScheduler(
            dispatchers = get(),
            logger = get(),
            // Route by foreground state: an SSE update to a pinned file while the app
            // is OPEN refreshes immediately over URLSession (no wait for a BGTask
            // window). Reuses the shared AppLifecycleObserver abstraction (its cold
            // callbackFlow reads UIApplication.applicationState fresh, so the
            // scheduler's `.first()` is a true point-in-time foreground read).
            appLifecycleObserver = get(),
            submitter = get(),
            applicationScope = get(qualifier = ApplicationScopeQualifier),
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
    // NSCachesDirectory/edit_envelope_cache (NOT AppSupport —
    // warm-cache bytes are re-derivable and SHOULD be OS-reclaimable).
    single<EditEnvelopeCacheStore> { IosEditEnvelopeCacheStore(get()) }

    // Reap-side view of ApplicationSupport/export_cipher for ExportCipherSweeper.
    // Bound platform-side because the staging dir is a platform concept; the
    // writer (IosExportEngine) still owns allocation + happy-path deletion.
    single<ExportCipherStore> { IosExportCipherStore(dispatchers = get()) }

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
            backgroundExportScheduler = get(),
            backgroundUploadScheduler = get(),
            editExchangeStore = get(),
            applicationScope = get(qualifier = ApplicationScopeQualifier),
            dispatchers = get(),
            logger = get(),
        )
    }

    // ─── #298 — background-URLSession Files-Downloads export ──────────────────
    // iOS parity for Android's DownloadExportWorker. A background NSURLSession
    // downloads the ciphertext out of process (survives suspend/terminate/
    // relaunch); the engine stream-decrypts with the ADR-011 worker key and
    // writes the plaintext to Documents/Downloads (Files → On My iPhone →
    // Foldio → Downloads, via UIFileSharingEnabled + LSSupportsOpeningDocumentsInPlace).

    // The background NSURLSession + its delegate. Created at app start so the
    // SAME-identifier session is eagerly recreated before iOS can deliver a
    // finished background transfer's events (the canonical background-session
    // bug). The Swift AppDelegate routes relaunch events through the identifier-keyed
    // IosBackgroundTransferBridge.handleEvents, which resolves the owning session
    // generically via getAll<IosTransferSession> — hence the IosTransferSession bind (ARCH-001).
    single { IosExportUrlSession(logger = get()) } bind IosTransferSession::class

    // Completion / progress / failure local notifications (UNUserNotificationCenter).
    single { IosExportNotifier(logger = get()) }

    // Streams ONLY finished plaintext into Documents/Downloads (Files-exposed);
    // de-duplicates name collisions to "name (1).ext". Never the encrypted temp.
    single { IosDownloadsFolderWriter(dispatchers = get(), logger = get()) }

    // The engine: durable export_jobs state machine + stream-decrypt-and-write +
    // the foreground resume scan; also the URLSession delegate's target (resolved
    // lazily from Koin to break the engine ⇄ session cycle). Injects MasterKeyStore
    // from core (ADR-011 worker key), not the upload feature. createdAtStart so its
    // construction eagerly builds IosExportUrlSession (session recreation).
    single(createdAtStart = true) {
        IosExportEngine(
            exportJobDao = get(),
            downloadDao = get(),
            downloadCacheStore = get(),
            apiService = get(),
            fileDecryptor = get(),
            masterKeyStore = get(),
            downloadsFolderWriter = get<IosDownloadsFolderWriter>(),
            notifier = get<IosExportNotifier>(),
            urlSession = get<IosExportUrlSession>().also { it.ensureSession() },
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

    // #298 — real BackgroundExportScheduler (replaces the prior no-op). Thin
    // adapter over the engine; also submits the iOS-26 BGContinuedProcessingTask
    // progress pill (id com.plcoding.foldio.exportPill) on the foreground enqueue
    // path (parity with the available-offline download pill). The pill's Swift-side
    // launch handler is registered in iOSApp.swift against
    // IosBackgroundExportScheduler.PILL_TASK_IDENTIFIER →
    // IosExportPillBGTaskHandlerKt.handleExportPillBackgroundTask.
    single<BackgroundExportScheduler> {
        IosBackgroundExportScheduler(
            engine = get(),
            appLifecycleObserver = get(),
            dispatchers = get(),
            logger = get(),
        )
    }

    // ─── PR4a — upload chunk transfer background URLSession (com.plcoding.foldio.upload.transfer) ──
    // Replaces the in-process Ktor chunk PUT loop. Bound ALSO as IosTransferSession so the generic
    // handleEvents bridge (ARCH-001) resolves it via getAll on background relaunch.
    single { IosUploadUrlSession(logger = get()) } bind IosTransferSession::class

    // HYBRID auth seam (PR4b): builds the authed chunk PUT request from the SAME token/api-key/device
    // sources Ktor uses, refreshable via TokenRefresher. Swappable for a future
    // PresignedChunkRequestFactory with zero engine change.
    single<ChunkRequestFactory> {
        AuthedChunkRequestFactory(
            sessionManager = get<SessionManager>(),
            apiKeyProvider = get<ApiKeyProvider>(),
            deviceIdProvider = get<DeviceIdProvider>(),
            tokenRefresher = get<TokenRefresher>(),
            logger = get(),
        )
    }

    // Guards the delegate -> chunk-N+1 handoff (UIApplication background-execution assertion + deferred
    // completion-handler release) so a suspended app hands N+1 to nsurlsessiond before it can re-suspend.
    single<UploadHandoffCoordinator> { IosUploadHandoffCoordinator(logger = get()) }

    // Durable ordered-chunk state machine for the URLSession path. createdAtStart so it eagerly
    // recreates the same-identifier session BEFORE iOS delivers a finished chunk's events. Reuses
    // UploadRepository.resumeUpload for /complete + Phase-E promotion + terminal mapping.
    single(createdAtStart = true) {
        IosUploadEngine(
            pendingUploadDao = get(),
            tempCipherStore = get(),
            uploadRepository = get<UploadRepository>(),
            workerMasterKeyProvider = get<WorkerMasterKeyProvider>(),
            uploadTransfer = get<IosUploadUrlSession>().also { it.ensureSession() },
            chunkRequestFactory = get(),
            handoffCoordinator = get(),
            notifier = get(),
            wifiOnlySyncGate = get<WifiOnlySyncGate>(),
            applicationScope = get(qualifier = ApplicationScopeQualifier),
            dispatchers = get(),
            logger = get(),
        )
    }

    // ADR-030 Track B — drains DIRTY exchange items into new versions (foreground
    // didBecomeActive + launch). The com.plcoding.foldio.fileProviderCapture
    // BGTask is the backstop.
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
