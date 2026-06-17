package com.plcoding.foldio.filemanagement.di

import com.plcoding.foldio.upload.domain.UploadProgressObserver

import com.plcoding.foldio.core.database.FoldioDatabase
import com.plcoding.foldio.core.presentation.batch.GlobalBatchUploadSheetViewModel
import com.plcoding.foldio.filemanagement.data.FileItemCheckerImpl
import com.plcoding.foldio.filemanagement.data.FileRepositoryImpl
import com.plcoding.foldio.filemanagement.data.FilesApiService
import com.plcoding.foldio.filemanagement.data.ItemPathResolverImpl
import com.plcoding.foldio.filemanagement.data.RecentSearchesRepositoryImpl
import com.plcoding.foldio.filemanagement.domain.FileItemChecker
import com.plcoding.foldio.filemanagement.domain.FileRepository
import com.plcoding.foldio.filemanagement.domain.ItemPathResolver
import com.plcoding.foldio.filemanagement.domain.RecentSearchesRepository
import com.plcoding.foldio.filemanagement.domain.clipboard.CopyClipboard
import com.plcoding.foldio.filemanagement.domain.clipboard.InMemoryCopyClipboard
import com.plcoding.foldio.filemanagement.presentation.browser.BatchUploadAggregator
import com.plcoding.foldio.filemanagement.presentation.browser.FileBrowserViewModel
import com.plcoding.foldio.filemanagement.presentation.move.MovePickerViewModel
import com.plcoding.foldio.filemanagement.presentation.picker.BatchMovePickerViewModel
import com.plcoding.foldio.filemanagement.presentation.recents.RecentsViewModel
import com.plcoding.foldio.filemanagement.presentation.search.SearchViewModel
import org.koin.core.module.dsl.singleOf
import org.koin.core.module.dsl.viewModel
import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.bind
import org.koin.dsl.module

val fileManagementModule = module {
    singleOf(::FilesApiService)
    // EXT-012 — narrow domain probe exposing `GET /files/{id}` to
    // `sync.data.SyncEventDispatcher`'s D2 Path III reconcile without
    // leaking the concrete `FilesApiService` cross-feature.
    singleOf(::FileItemCheckerImpl) bind FileItemChecker::class
    // StorageApiService is bound in CoreModule (shared with Settings + Home —
    // Phase 6c, PR #125 cross-feature-coupling fix).
    singleOf(::FileRepositoryImpl) bind FileRepository::class
    singleOf(::ItemPathResolverImpl) bind ItemPathResolver::class
    single<RecentSearchesRepository> { RecentSearchesRepositoryImpl(recentSearchesDao = get()) }
    single { get<FoldioDatabase>().itemDao() }
    single { get<FoldioDatabase>().recentSearchesDao() }
    // NB: remoteKeysDao is registered in coreModule (it's a core-level DAO used
    // by Paging infrastructure). Do NOT re-register here — Koin with duplicate
    // definition checking would throw at startup (flagged in PR #12 review).

    // R5.2a: FileBrowserViewModel now consumes UploadRepository + SourceFileFactory
    // for the FAB-driven upload path. Both are bound in the upload module
    // (shared-dev owns the SourceFileFactory actuals).
    //
    // R5.2d: BatchUploadAggregator is `single`-scoped so batch upload state
    // survives navigation across the bottom-nav graph — the user can leave
    // Files mid-upload, browse Home / Recents / Sync / Settings, and still
    // see the in-progress sheet via the App-level global mount. A factory
    // scope would have produced a fresh aggregator on every screen
    // re-entry and lost the in-flight rows.
    single { BatchUploadAggregator() }
    // Issue #194 (scope correction) — app-global single-item Copy clipboard.
    // Process-scoped so Home / Recents Copy stages can hand off to the
    // FileBrowser Paste here action across a nav transition. Cleared on
    // successful paste only; no persistence across app restarts.
    single<CopyClipboard> { InMemoryCopyClipboard() }
    viewModelOf(::FileBrowserViewModel)
    // The app-global SYNC PILL host delegates to this ViewModel. It now drives
    // the pill from the COMBINED transfer feed (observeActivity + observeDownloads
    // + observeRefreshing — single uploads, downloads, and pinned refreshes all
    // included), mirroring SyncState.combined* so the pill and the Sync feed
    // agree. It STILL owns the UploadProgressObserver → BatchUploadAggregator
    // feed (init {}) so FileBrowserViewModel's batch-member snackbar suppression
    // keeps working; the aggregator stays a `single` injected only into the
    // ViewModels that need it (here + FileBrowserViewModel). DownloadRepository
    // is bound in DownloadsModule and autowired here.
    viewModelOf(::GlobalBatchUploadSheetViewModel)
    viewModel { params ->
        MovePickerViewModel(itemId = params.get(), fileRepository = get(), networkObserver = get())
    }
    // UPG-013-015: batch picker takes a typed `List<String>` from the
    // nav route. Koin's `parametersOf(route.itemIds)` injects it here.
    viewModel { params ->
        BatchMovePickerViewModel(itemIds = params.get(), fileRepository = get(), networkObserver = get())
    }
    // SearchViewModel takes optional `currentFolderId` + `currentFolderName`
    // primitives passed at navigation time via
    // `parametersOf(route.currentFolderId, route.currentFolderName)`. Per the
    // typed-route pattern (CLAUDE.md presentation rules) the route extraction
    // happens at the `composable<SearchRoute>` layer; here we just thread the
    // primitives into the constructor. Indexed reads via
    // `params.values.getOrNull(i)` are required because both args are
    // `String?` — Koin's by-type `getOrNull<String>()` would return the
    // first match twice (see EmailVerifyViewModel bugfix 2026-05-08).
    viewModel { params ->
        SearchViewModel(
            fileRepository = get(),
            networkObserver = get(),
            itemPathResolver = get(),
            recentSearchesRepository = get(),
            currentFolderId = params.values.getOrNull(0) as? String,
            currentFolderName = params.values.getOrNull(1) as? String,
        )
    }
    // W7: RecentsViewModel needs NetworkObserver for the offline banner
    // (AC-W7-024/-025/-027). Constructor injection — the observer is
    // registered in the core data module.
    viewModelOf(::RecentsViewModel)
}
