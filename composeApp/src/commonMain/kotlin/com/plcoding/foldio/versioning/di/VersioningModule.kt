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
 * for the post-restore `refreshItem` signal (AC-005-016) and on the shared
 * application scope so the cache-revalidate fire-and-forget launched from
 * `observeVersions` outlives the subscribing ViewModel.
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
            applicationScope = get(qualifier = ApplicationScopeQualifier),
            // Project-wide repository pattern (ext-review item J): the
            // shared core DispatcherProvider so the fire-and-forget
            // revalidate-on-subscribe launch is observable in tests.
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
