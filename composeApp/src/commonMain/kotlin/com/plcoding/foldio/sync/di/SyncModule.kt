package com.plcoding.foldio.sync.di

import com.plcoding.foldio.upload.domain.UploadProgressObserver

import com.plcoding.foldio.upload.domain.BackgroundUploadScheduler

import com.plcoding.foldio.auth.di.ApplicationScopeQualifier
import com.plcoding.foldio.sync.data.DataStoreSyncPreferences
import com.plcoding.foldio.sync.data.KtorSyncRepository
import com.plcoding.foldio.sync.data.SyncApiService
import com.plcoding.foldio.sync.data.SyncEventDispatcher
import com.plcoding.foldio.sync.data.WifiOnlyRequeueCoordinator
import com.plcoding.foldio.downloads.domain.BackgroundDownloadScheduler
import com.plcoding.foldio.sync.domain.SyncDispatcher
import com.plcoding.foldio.sync.domain.SyncPreferences
import com.plcoding.foldio.sync.data.WifiOnlySyncGate
import com.plcoding.foldio.sync.domain.SyncRepository
import com.plcoding.foldio.sync.presentation.SyncActivityAggregator
import com.plcoding.foldio.sync.presentation.SyncViewModel
import org.koin.core.module.dsl.singleOf
import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.bind
import org.koin.dsl.module

/**
 * Koin module for the multi-device sync feature (Wave 3).
 *
 * Wired into [com.plcoding.foldio.core.di.initKoin] alongside `SyncEventDispatcher`,
 * which consumes `SyncRepository.events` and invalidates the Wave 2 `FileRepository`.
 *
 * Uses [ApplicationScopeQualifier] for the coroutine scope so the SSE connection
 * and event dispatcher both survive ViewModel teardown and only stop on explicit
 * logout or app process death — matching the lifetime of the session itself.
 */
val syncModule = module {
    // Domain-layer preferences (DataStore-backed), commonMain impl.
    singleOf(::DataStoreSyncPreferences) bind SyncPreferences::class

    // REST status endpoint (GET /sync/status) — used by SyncEventDispatcher's
    // FULL_SYNC_REQUIRED flow (AC-006-120..123).
    singleOf(::SyncApiService)

    // #145 — runtime Wi-Fi-only gate consulted by the iOS BGTask drain
    // (BGProcessingTask has no metered flag; Android enforces at the WorkManager
    // constraint level and never consults this). Reads syncWifiOnly + the
    // NWPathMonitor-backed NetworkObserver.isOnWifi.
    singleOf(::WifiOnlySyncGate)

    // Repository: SSE connection manager. Subscription-driven — `events` is a
    // SharedFlow with `WhileSubscribed`; nothing here imperatively connects.
    single<SyncRepository> {
        KtorSyncRepository(
            httpClient = get(),
            payloadJson = get(),
            syncPreferences = get(),
            networkObserver = get(),
            appLifecycleObserver = get(),
            sessionManager = get(),
            sessionEventBus = get(),
            tokenRefresher = get(),
            forcedSessionTeardown = get(),
            applicationScope = get(qualifier = ApplicationScopeQualifier),
            dispatchers = get(),
            logger = get(),
        )
    }

    // Long-lived dispatcher: the always-on subscriber to `SyncRepository.events`,
    // which both drives FileRepository cache invalidation + auth teardown AND
    // keeps the SSE socket open via the repository's `WhileSubscribed` policy.
    //
    // `createdAtStart = true` so Koin constructs the dispatcher (and starts its
    // `init {}` collector) at module-load time — preserving the previous "explicit
    // start() from initKoin" behavior without an imperative call.
    //
    // Bound as SyncDispatcher (domain interface) so presentation can inject the
    // interface without crossing layer boundaries (ARCH-002).
    single<SyncDispatcher>(createdAtStart = true) {
        SyncEventDispatcher(
            syncRepository = get(),
            syncApiService = get(),
            // D2 Path III reconcile probes per pending fileId via the narrow
            // FileItemChecker domain contract (EXT-012). Bound in
            // FileManagementModule; concrete `FilesApiService` is no longer
            // crossed cross-feature from sync.data.
            fileItemChecker = get(),
            syncPreferences = get(),
            fileRepository = get(),
            forcedSessionTeardown = get(),
            conflictRepository = get(),
            downloadsAligner = get(),
            // ADR-026 §7 — warm-cache item-lifecycle alignment (drop on
            // ITEM_DELETED + on version advance). Sibling to
            // downloadsAligner above.
            editEnvelopeAligner = get(),
            versionRepository = get(),
            pendingUploads = get(),
            // #299 — halt a local in-flight upload on a cross-device
            // UPLOAD_CANCELLED. Platform-bound (Android WorkManager / iOS
            // BGTask); acyclic — no sync dependency.
            backgroundUploadScheduler = get(),
            applicationScope = get(qualifier = ApplicationScopeQualifier),
            dispatchers = get(),
            logger = get(),
        )
    }

    // #145 — re-drives active upload/download work when the Wi-Fi-only sync
    // preference flips so the new NetworkType constraint takes effect on work
    // already in flight (WorkManager freezes constraints at enqueue time).
    // `createdAtStart = true` so its init {} collector attaches at initKoin —
    // matching DownloadRefreshReconciler's app-start-singleton pattern.
    single(createdAtStart = true) {
        WifiOnlyRequeueCoordinator(
            syncPreferences = get(),
            uploadScheduler = get<BackgroundUploadScheduler>(),
            downloadScheduler = get<BackgroundDownloadScheduler>(),
            applicationScope = get(qualifier = ApplicationScopeQualifier),
            logger = get(),
        )
    }

    // W5a-2: active-transfers aggregator. `single`-scoped (mirrors
    // BatchUploadAggregator) so the transfer feed survives Sync-tab re-entry
    // and keeps accruing while the screen is gone — a fast local upload can
    // complete during the WhileSubscribed grace window (REL-004). A factory
    // scope would drop the in-flight rows on every tab switch. Injected only
    // into the SyncViewModel, never into a composable.
    single { SyncActivityAggregator() }

    // W5a-1 shell + W5a-2 transfers feed + W5a-3 Failed section: Sync tab
    // ViewModel. Pure consumer of SyncRepository.status/events +
    // SyncPreferences.syncWifiOnly + UploadProgressObserver — it does NOT own
    // the SSE lifecycle (that belongs to the SyncDispatcher single above).
    // W5a-3 retry re-enqueues failed uploads via BackgroundUploadScheduler
    // (bound platform-side, autowired here). Recreated on tab re-entry; re-reads
    // the hot status StateFlow immediately (ERR-W5a-004) and re-attaches to the
    // shared aggregator's live state.
    viewModelOf(::SyncViewModel)
}
