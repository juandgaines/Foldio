package com.plcoding.foldio.externaledit.di

import com.plcoding.foldio.auth.di.ApplicationScopeQualifier
import com.plcoding.foldio.core.database.FoldioDatabase
import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import com.plcoding.foldio.externaledit.data.EditEnvelopeAligner
import com.plcoding.foldio.externaledit.data.EditEnvelopeSweeper
import com.plcoding.foldio.externaledit.data.ExportCipherSweeper
import com.plcoding.foldio.externaledit.data.ExternalEditKeyStore
import com.plcoding.foldio.externaledit.data.ExternalEditSaveBack
import com.plcoding.foldio.externaledit.presentation.ExternalEditErrorSignal
import org.koin.core.module.Module
import org.koin.dsl.module

/**
 * Program-scaffold stub. The External-Edit feature (D) fills this with the
 * edit-orchestration ViewModel + common-side wiring; the Android
 * `DocumentsProvider` + actuals are bound in `platformModule.android`
 * (ADR-020). Registered in [com.plcoding.foldio.core.di.initKoin] up front so
 * D only edits this file (commonMain side).
 *
 * Warm-cache wiring (ADR-026):
 *  - Exposes the `EditEnvelopeDao` for the `ExternalEditCoordinator` to read
 *    at decrypt-time + write to as the side-effect of the network leg.
 *  - Binds [EditEnvelopeSweeper] as a `createdAtStart` single so the
 *    cold-start orphan + TTL + LRU sweep fires at app boot on both platforms.
 *
 * The `EditEnvelopeCacheStore` itself is bound platform-side
 * (`AndroidEditEnvelopeCacheStore` / `IosEditEnvelopeCacheStore`) because
 * the cache dir is a platform concept.
 */
val externalEditModule: Module = module {
    single { get<FoldioDatabase>().editEnvelopeDao() }

    // #298 — iOS background-URLSession export queue DAO. iOS-only consumer
    // (IosBackgroundExportScheduler / its URLSession delegate / the foreground
    // resume scan); Android's export uses WorkManager's own durable queue and
    // never reads it. Bound here (commonMain) because the DAO + entity are
    // common (Room KMP code-gen requirement); the binding is harmless on Android.
    single { get<FoldioDatabase>().exportJobDao() }

    // ADR-038 §4 — per-document save-back key, prepared at edit-open and opened by the
    // save-back Worker. Explicit lambda, not singleOf: `clock` has a default.
    single { get<FoldioDatabase>().externalEditKeyDao() }
    single {
        ExternalEditKeyStore(
            dao = get(),
            preparer = get(),
            sealer = get(),
            logger = get(),
        )
    }
    single { ExternalEditSaveBack(keyStore = get(), uploadRepository = get()) }

    // #323 review — process-wide signal for "couldn't open for editing" (raised by
    // the coordinator on the SAF binder thread, shown by GlobalExternalEditErrorHost).
    single { ExternalEditErrorSignal() }

    // ADR-026 §7 — cold-start sweep. `createdAtStart` constructs the sweeper
    // during initKoin; its init launches the orphan + TTL + LRU pass on the
    // process-lifetime application scope (WARN-002 — structured, not a
    // floating scope). Daily and opportunistic triggers wire from
    // platform-side workers / write call sites.
    single(createdAtStart = true) {
        EditEnvelopeSweeper(
            dao = get(),
            store = get(),
            applicationScope = get(qualifier = ApplicationScopeQualifier),
            dispatchers = get<DispatcherProvider>(),
            logger = get(),
        )
    }

    // Cold-start orphan sweep for export_cipher/ (mirrors the EditEnvelopeSweeper
    // + UploadTempCipherSweeper triggers). createdAtStart so the init-block sweep
    // fires once at boot on both platforms. Explicit lambda, not singleOf: the
    // `clock` param has a default and singleOf would ignore it.
    // AndroidCacheManager / IosCacheManager also resolve this to reap on Clear
    // cache — no cycle, the sweeper depends only on the DAO + platform store.
    single(createdAtStart = true) {
        ExportCipherSweeper(
            exportJobDao = get(),
            exportCipherStore = get(),
            applicationScope = get(qualifier = ApplicationScopeQualifier),
            dispatchers = get<DispatcherProvider>(),
            logger = get(),
        )
    }

    // ADR-026 §7 — item-lifecycle alignment. Sibling to `DownloadsAligner`;
    // drops warm-cache entries (file + Room rows) on SSE ITEM_DELETED + on
    // version advance. Injected into SyncEventDispatcher.
    single {
        EditEnvelopeAligner(
            cacheStore = get(),
            dao = get(),
            logger = get(),
        )
    }
}
