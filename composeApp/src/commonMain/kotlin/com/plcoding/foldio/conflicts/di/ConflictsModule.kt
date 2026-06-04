package com.plcoding.foldio.conflicts.di

import com.plcoding.foldio.conflicts.data.ConflictRepositoryImpl
import com.plcoding.foldio.conflicts.domain.ConflictRepository
import com.plcoding.foldio.conflicts.presentation.ConflictResolutionSnackbarRelay
import com.plcoding.foldio.conflicts.presentation.ConflictResolutionViewModel
import com.plcoding.foldio.conflicts.presentation.ConflictSnackbarRelay
import com.plcoding.foldio.core.database.FoldioDatabase
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

val conflictsModule = module {
    single { get<FoldioDatabase>().conflictDao() }
    // ADR-025 — `ConflictApiService` has been deleted. Resolution is
    // client-local (Keep Mine / Save As New / Discard) and routes through
    // `/uploads/initiate` (or no server call at all), so no resolve-endpoint
    // Ktor surface exists.
    single<ConflictRepository> {
        ConflictRepositoryImpl(
            dao = get(),
            pendingUploads = get(),
            uploadRepository = get(),
            scheduler = get(),
            // ADR-025 — bound in uploadModule. Recovers plaintext from a
            // preserved temp ciphertext blob for Keep Mine / Save As New.
            preservedTempDecoder = get(),
            // Conflict resolution needs the unwrapped master key to decrypt
            // the preserved temp; the vault returns null when locked, which
            // the impl maps to LocalSourceMissing.
            masterKeyVault = get(),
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
    //
    // Explicit `single<T> { … }` form (not `singleOf(::Impl)`) — the concrete
    // class has a defaulted constructor parameter (`channel: Channel<Event> =
    // Channel(BUFFERED)`, EXT-020 test seam). Koin's `singleOf` reflectively
    // resolves EVERY constructor parameter from the graph and does NOT respect
    // Kotlin default values: a `Channel<Event>` lookup with no binding throws
    // `InstanceCreationException` at first `koinInject<ConflictSnackbarRelay>()`
    // (Sync screen tap). The explicit lambda only resolves what we list, so the
    // defaulted argument applies normally. See [[feedback_koin_singleof_default_params_trap]].
    single<ConflictSnackbarRelay> {
        ConflictResolutionSnackbarRelay(logger = get())
    }
}
