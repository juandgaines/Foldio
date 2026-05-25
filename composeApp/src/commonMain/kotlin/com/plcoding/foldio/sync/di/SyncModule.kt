package com.plcoding.foldio.sync.di

import com.plcoding.foldio.auth.di.ApplicationScopeQualifier
import com.plcoding.foldio.sync.data.DataStoreSyncPreferences
import com.plcoding.foldio.sync.data.KtorSyncRepository
import com.plcoding.foldio.sync.data.SyncApiService
import com.plcoding.foldio.sync.data.SyncEventDispatcher
import com.plcoding.foldio.sync.domain.SyncDispatcher
import com.plcoding.foldio.sync.domain.SyncPreferences
import com.plcoding.foldio.sync.domain.SyncRepository
import com.plcoding.foldio.sync.presentation.SyncViewModel
import org.koin.core.module.dsl.singleOf
import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.bind
import org.koin.dsl.module

/**
 * Koin module for the multi-device sync feature (Wave 3).
 *
 * Wired into [com.plcoding.foldio.core.di.initKoin] alongside `SyncEventDispatcher`,
 * which consumes `SyncRepository.events` and invalidates the Wave 2 `FileRepository`.
 *
 * Uses [ApplicationScopeQualifier] for the coroutine scope so the SSE connection
 * and event dispatcher both survive ViewModel teardown and only stop on explicit
 * logout or app process death — matching the lifetime of the session itself.
 */
val syncModule = module {
    // Domain-layer preferences (DataStore-backed), commonMain impl.
    singleOf(::DataStoreSyncPreferences) bind SyncPreferences::class

    // REST status endpoint (GET /sync/status) — used by SyncEventDispatcher's
    // FULL_SYNC_REQUIRED flow (AC-006-120..123).
    singleOf(::SyncApiService)

    // Repository: SSE connection manager. Subscription-driven — `events` is a
    // SharedFlow with `WhileSubscribed`; nothing here imperatively connects.
    single<SyncRepository> {
        KtorSyncRepository(
            httpClient = get(),
            payloadJson = get(),
            syncPreferences = get(),
            networkObserver = get(),
            sessionManager = get(),
            sessionEventBus = get(),
            tokenRefresher = get(),
            applicationScope = get(qualifier = ApplicationScopeQualifier),
            dispatchers = get(),
            logger = get(),
        )
    }

    // Long-lived dispatcher: the always-on subscriber to `SyncRepository.events`,
    // which both drives FileRepository cache invalidation + auth teardown AND
    // keeps the SSE socket open via the repository's `WhileSubscribed` policy.
    //
    // `createdAtStart = true` so Koin constructs the dispatcher (and starts its
    // `init {}` collector) at module-load time — preserving the previous "explicit
    // start() from initKoin" behavior without an imperative call.
    //
    // Bound as SyncDispatcher (domain interface) so presentation can inject the
    // interface without crossing layer boundaries (ARCH-002).
    single<SyncDispatcher>(createdAtStart = true) {
        SyncEventDispatcher(
            syncRepository = get(),
            syncApiService = get(),
            syncPreferences = get(),
            fileRepository = get(),
            sessionManager = get(),
            conflictRepository = get(),
            applicationScope = get(qualifier = ApplicationScopeQualifier),
            dispatchers = get(),
            logger = get(),
        )
    }

    // W5a-1: Sync tab ViewModel. Pure consumer of SyncRepository.status +
    // SyncPreferences.syncWifiOnly — it does NOT own the SSE lifecycle (that
    // belongs to the SyncDispatcher single above). Scoped to the Sync nav
    // back-stack entry; recreated on tab re-entry, re-reads the hot status
    // StateFlow immediately (ERR-W5a-004).
    viewModelOf(::SyncViewModel)
}
