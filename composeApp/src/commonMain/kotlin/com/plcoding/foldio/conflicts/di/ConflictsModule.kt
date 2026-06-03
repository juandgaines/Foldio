package com.plcoding.foldio.conflicts.di

import com.plcoding.foldio.conflicts.data.ConflictApiService
import com.plcoding.foldio.conflicts.data.ConflictRepositoryImpl
import com.plcoding.foldio.conflicts.domain.ConflictRepository
import com.plcoding.foldio.conflicts.presentation.ConflictResolutionSnackbarRelay
import com.plcoding.foldio.conflicts.presentation.ConflictResolutionViewModel
import com.plcoding.foldio.conflicts.presentation.ConflictSnackbarRelay
import com.plcoding.foldio.core.database.FoldioDatabase
import org.koin.core.module.dsl.singleOf
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.bind
import org.koin.dsl.module

val conflictsModule = module {
    single { get<FoldioDatabase>().conflictDao() }
    single { ConflictApiService(httpClient = get()) }
    single<ConflictRepository> {
        ConflictRepositoryImpl(
            dao = get(),
            conflictApiService = get(),
            pendingUploads = get(),
            uploadRepository = get(),
            scheduler = get(),
            fileContentResolver = get(),
            downloadCacheStore = get(),
            fileRepository = get(),
            // Sourced from `coreModule` — used to derive the "mine" device
            // label inside synthesizeDeletedElsewhere (D2 Paths X / II / III).
            deviceIdProvider = get(),
            logger = get(),
        )
    }

    // W5' modal dialog. The VM takes a primitive `fileId` (extracted at the
    // nav `dialog<ConflictResolutionRoute>` layer per
    // [[feedback_presentation_patterns]]), and reads the record + version
    // metadata via ConflictRepository + FileRepository.
    viewModel { (fileId: String) ->
        ConflictResolutionViewModel(
            fileId = fileId,
            conflictRepository = get(),
            fileRepository = get(),
            networkObserver = get(),
        )
    }

    // W5' snackbar relay — process-singleton bridge between the dialog and
    // the Sync tab's SnackbarHost. Bound under the [ConflictSnackbarRelay]
    // interface so cross-feature consumers (HomeNavGraph) inject the
    // contract, not the concrete `internal` impl. See EXT-010 in
    // docs/reviews/w5-prime-conflicts-external-review.md.
    singleOf(::ConflictResolutionSnackbarRelay) bind ConflictSnackbarRelay::class
}
