package com.plcoding.foldio.versioning.di

import com.plcoding.foldio.auth.di.ApplicationScopeQualifier
import com.plcoding.foldio.core.database.FoldioDatabase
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
 * The repository depends on [com.plcoding.foldio.filemanagement.domain.FileRepository]
 * for the post-restore `refreshItem` signal (AC-005-016). The shared
 * application scope + DispatcherProvider are retained as constructor
 * dependencies for DI/test-construction stability; the initial cache-revalidate
 * that previously used them now lives in the ViewModel (issue 1 — the VM owns
 * the first fetch), and SSE-driven refreshes flow through `onItemUpdated`.
 */
val versioningModule = module {
    singleOf(::VersionsApiService)

    // VersionDao surfaced from the shared FoldioDatabase (Room v7).
    single { get<FoldioDatabase>().versionDao() }

    single<VersionRepository> {
        VersionRepositoryImpl(
            apiService = get(),
            versionDao = get(),
            fileRepository = get(),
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
            chooserActivityCoordinator = get(),
        )
    }
}
