package com.plcoding.foldio.versioning.di

import com.plcoding.foldio.versioning.data.VersionRepositoryImpl
import com.plcoding.foldio.versioning.data.VersionsApiService
import com.plcoding.foldio.versioning.domain.VersionRepository
import com.plcoding.foldio.versioning.presentation.FileVersionsViewModel
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

/**
 * [FUTURE-PHASE] STUB — scaffold registration so DI compiles today.
 *
 * Wired into `initKoin` alongside `settingsModule`, `downloadsModule`,
 * `externalEditModule`. Every binding here is a placeholder; consumers
 * must not inject from this module until the Versioning feature pipeline
 * fills in real implementations (see `docs/plans/file-versioning.md`).
 */
val versioningModule = module {
    single { VersionsApiService(httpClient = get()) }

    single<VersionRepository> {
        VersionRepositoryImpl(apiService = get())
    }

    viewModel { (fileId: String, fileName: String) ->
        FileVersionsViewModel(
            fileId = fileId,
            fileName = fileName,
            versionRepository = get(),
        )
    }
}
