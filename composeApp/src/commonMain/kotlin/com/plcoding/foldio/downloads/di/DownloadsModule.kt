package com.plcoding.foldio.downloads.di

import com.plcoding.foldio.core.data.crypto.DefaultFileDecryptor
import com.plcoding.foldio.core.database.FoldioDatabase
import com.plcoding.foldio.core.domain.crypto.FileDecryptor
import com.plcoding.foldio.core.domain.session.SessionCleanupParticipant
import com.plcoding.foldio.downloads.data.DefaultFileContentResolver
import com.plcoding.foldio.downloads.data.DownloadApiService
import com.plcoding.foldio.downloads.data.DownloadRepositoryImpl
import com.plcoding.foldio.downloads.data.DownloadSessionCleanup
import com.plcoding.foldio.downloads.data.RefreshBandwidthStore
import com.plcoding.foldio.downloads.domain.DownloadRepository
import com.plcoding.foldio.downloads.domain.FileContentResolver
import com.plcoding.foldio.downloads.presentation.offline.OfflineFilesViewModel
import org.koin.core.module.Module
import org.koin.core.module.dsl.singleOf
import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.bind
import org.koin.dsl.module

/**
 * Decrypt-on-access foundation (R5.4 / ADR-019) lives here rather than in
 * `coreModule` because every binding below is part of the download data path
 * the Downloads (W5b) and External-Edit (D) features consume — `coreModule`
 * stays limited to cross-feature infrastructure (HttpClient, DB, dispatchers).
 * The scaffold registers this empty module up front, so Downloads (C) only
 * extends this file (DownloadRepository impl, v6 DAO, ViewModels) without
 * touching `initKoin`.
 *
 * [FileDecryptor] is a `core/domain/crypto` interface (it's master-key crypto,
 * symmetric with the upload-side `ChunkCipher`); the implementation
 * [DefaultFileDecryptor] lives in `core/data/crypto` per Clean Architecture
 * layering. The Koin binding belongs to the download flow that introduced
 * the need — keeping core's module free of download-specific wiring.
 */
val downloadsModule: Module = module {
    single<FileDecryptor> {
        DefaultFileDecryptor(
            chunkCipher = get(),
            masterKeyVault = get(),
            dispatchers = get(),
        )
    }
    single { DownloadApiService(httpClient = get()) }
    singleOf(::DownloadSessionCleanup) bind SessionCleanupParticipant::class

    // W5b PR2 — BackgroundDownloadScheduler is a platform-only binding, bound in
    // PlatformModule.android/ios (same convention as BackgroundUploadScheduler /
    // DiskSpaceProbe — no commonMain default, which would collide with the
    // platform binding under Koin's allowOverride=false). PR2 binds the no-op
    // placeholder on both platforms; PR3/PR4 EDIT that line to the real scheduler.
    single<FileContentResolver> {
        DefaultFileContentResolver(
            apiService = get(),
            fileDecryptor = get(),
            logger = get(),
        )
    }

    // W5b — DownloadDao surfaced from the shared FoldioDatabase (Room v6).
    single { get<FoldioDatabase>().downloadDao() }

    // Phase J (issue #199) — RefreshBudgetDao surfaced from the shared
    // FoldioDatabase (Room v15). Backs the proactive-refresh queue the Slice 2
    // gate writes and the platform runners (Slices 3/4) drain. OpenEditGuard is
    // bound platform-side (AndroidOpenEditGuard / NoOpOpenEditGuard) since the
    // Android actual delegates to the androidMain-only ExternalEditCoordinator —
    // same convention as DownloadCacheStore / BackgroundDownloadScheduler.
    single { get<FoldioDatabase>().refreshBudgetDao() }

    // W5b — foreground offline-download repository. DownloadCacheStore is bound
    // platform-side (AndroidFileDownloadCacheStore / IosFileDownloadCacheStore)
    // since the actuals need Context / NSDocumentDirectory.
    single<DownloadRepository> {
        DownloadRepositoryImpl(
            apiService = get(),
            downloadDao = get(),
            // #162 Unit 4 — resolves the cached version's display number (v{N})
            // for the Offline Files row label at the COMPLETED transition. Bound
            // in VersioningModule from the shared FoldioDatabase.
            versionDao = get(),
            // Issue #281 — observe the proactive-refresh queue so a pinned file
            // refreshing to a new version surfaces a SYNCING badge while its
            // `downloads` row stays COMPLETED (old version readable offline).
            refreshBudgetDao = get(),
            cacheStore = get(),
            // ADR-026 Phase E — pin elevation: a queueDownload that finds
            // the requested (fileId, versionId) already in the warm cache
            // promotes those bytes to persistent storage instead of
            // re-fetching from the server.
            editEnvelopeCacheStore = get(),
            editEnvelopeDao = get(),
            scheduler = get(),
            diskSpaceProbe = get(),
            dispatchers = get(),
            logger = get(),
        )
    }

    // W5b presentation — Offline Files screen VM (Settings → Manage offline
    // files). Consumes DownloadRepository only; navigation Route types never
    // reach it (the route carries no args).
    viewModelOf(::OfflineFilesViewModel)

    // Phase J (issue #199) — BackgroundRefreshScheduler is a PLATFORM-ONLY
    // binding, bound in PlatformModule.android/ios (Android WorkManager
    // AndroidBackgroundRefreshScheduler / iOS BGProcessingTask
    // IosBackgroundRefreshScheduler) — same convention as
    // BackgroundDownloadScheduler (see the comment at the FileContentResolver
    // binding above). No commonMain default is bound: a commonMain
    // single + a platform single would collide under Koin's allowOverride=false.
    // Slices 1-2 bound the NoOpBackgroundRefreshScheduler object here as a
    // placeholder; Slices 3/4 land both real actuals, so it is no longer bound
    // in production DI (the object stays in the domain package, mirroring the
    // W5b NoOpBackgroundDownloadScheduler sibling).

    // Durable daily bandwidth counter (500 MB/day cap) backing the refresh
    // budget gate. Reuses the shared session DataStore<Preferences> (same one
    // DataStoreSyncPreferences uses) and the codebase-default Clock.System.
    single { RefreshBandwidthStore(dataStore = get()) }

    // Phase 6c device triage (issue #150) — keeps the `downloads` table aligned
    // with item-lifecycle SSE events. Injected into SyncEventDispatcher. Phase J
    // (issue #199) extends it into the proactive offline-refresh trigger: it
    // runs the budget gate and enqueues PENDING refresh_budget rows but NEVER
    // mutates the live downloads row (the Slice 3/4 runner does that).
    single {
        com.plcoding.foldio.downloads.data.DownloadsAligner(
            downloadDao = get(),
            downloadRepository = get(),
            refreshBudgetDao = get(),
            openEditGuard = get(),
            // Issue #1 — pending-upload guard skips proactive refresh while an
            // unresolved local edit is queued (PendingUploadQuery bound in UploadModule).
            pendingUploads = get(),
            syncPreferences = get(),
            scheduler = get(),
            bandwidthStore = get(),
            fileRepository = get(),
            logger = get(),
        )
    }
}
