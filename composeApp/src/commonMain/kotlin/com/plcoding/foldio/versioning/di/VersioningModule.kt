package com.plcoding.foldio.versioning.di

import com.plcoding.foldio.auth.di.ApplicationScopeQualifier
import com.plcoding.foldio.core.database.FoldioDatabase
import com.plcoding.foldio.core.domain.FileRowRefresher
import com.plcoding.foldio.core.domain.util.map
import com.plcoding.foldio.filemanagement.domain.FileRepository
import com.plcoding.foldio.versioning.data.VersionRepositoryImpl
import com.plcoding.foldio.versioning.data.VersionsApiService
import com.plcoding.foldio.versioning.domain.VersionRepository
import com.plcoding.foldio.versioning.presentation.FileVersionsViewModel
import org.koin.core.module.dsl.singleOf
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

/**
 * Koin module for the file-versioning feature. Wired into
 * `com.plcoding.foldio.core.di.initKoin` alongside the other feature modules.
 *
 * The repository depends on a core [FileRowRefresher] port (not the
 * filemanagement feature's FileRepository directly — Clean-Arch boundary,
 * GitHub #173) for the post-restore `refreshItem` signal (AC-005-016); the
 * port is bound below to a FileRepository-backed adapter. The shared
 * application scope + DispatcherProvider are retained as constructor
 * dependencies for DI/test-construction stability; the initial cache-revalidate
 * that previously used them now lives in the ViewModel (issue 1 — the VM owns
 * the first fetch), and SSE-driven refreshes flow through `onItemUpdated`.
 */
val versioningModule = module {
    singleOf(::VersionsApiService)

    // VersionDao surfaced from the shared FoldioDatabase (Room v7).
    single { get<FoldioDatabase>().versionDao() }

    // Adapter: narrow the filemanagement FileRepository.refreshItem
    // (Result<Item, …>) down to the core FileRowRefresher port
    // (Result<Unit, …>) — versioning depends only on core (GitHub #173).
    single<FileRowRefresher> {
        val repo = get<FileRepository>()
        FileRowRefresher { itemId -> repo.refreshItem(itemId).map { } }
    }

    single<VersionRepository> {
        VersionRepositoryImpl(
            apiService = get(),
            versionDao = get(),
            fileRowRefresher = get(),
            // Retained for DI/test-construction stability (issue 1 moved the
            // initial revalidate to the ViewModel; these are no longer used by
            // the repository body but kept to avoid churning the test ctor).
            applicationScope = get(qualifier = ApplicationScopeQualifier),
            dispatchers = get(),
            logger = get(),
        )
    }

    viewModel { (fileId: String, fileName: String) ->
        FileVersionsViewModel(
            fileId = fileId,
            fileName = fileName,
            versionRepository = get(),
            networkObserver = get(),
            externalEditor = get(),
            fileRepository = get(),
            downloadRepository = get(),
            chooserActivityCoordinator = get(),
            logger = get(),
        )
    }
}
