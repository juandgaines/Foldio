package com.plcoding.foldio.externaledit.di

import com.plcoding.foldio.core.database.FoldioDatabase
import org.koin.core.module.Module
import org.koin.dsl.module

/**
 * Program-scaffold stub. The External-Edit feature (D) fills this with the
 * edit-orchestration ViewModel + common-side wiring; the Android
 * `DocumentsProvider` + actuals are bound in `platformModule.android`
 * (ADR-020). Registered in [com.plcoding.foldio.core.di.initKoin] up front so
 * D only edits this file (commonMain side).
 *
 * Warm-cache wiring (ADR-026): exposes the `EditEnvelopeDao` for the
 * `ExternalEditCoordinator` to read at decrypt-time + write to as the
 * side-effect of the network leg. The `EditEnvelopeCacheStore` itself is
 * bound platform-side (`AndroidEditEnvelopeCacheStore` /
 * `IosEditEnvelopeCacheStore`) because the cache dir is a platform concept.
 */
val externalEditModule: Module = module {
    single { get<FoldioDatabase>().editEnvelopeDao() }
}
