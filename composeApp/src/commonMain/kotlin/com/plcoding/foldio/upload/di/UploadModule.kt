package com.plcoding.foldio.upload.di

import com.plcoding.foldio.upload.domain.BackgroundUploadScheduler

import com.plcoding.foldio.core.database.FoldioDatabase
import com.plcoding.foldio.core.domain.crypto.ChunkCipher
import com.plcoding.foldio.core.domain.crypto.defaultChunkCipher
import com.plcoding.foldio.upload.data.PendingUploadQueryImpl
import com.plcoding.foldio.auth.di.ApplicationScopeQualifier
import com.plcoding.foldio.upload.data.UploadApiService
import com.plcoding.foldio.core.domain.session.SessionCleanupParticipant
import com.plcoding.foldio.upload.data.UploadSessionCleanup
import com.plcoding.foldio.upload.data.UploadRepositoryImpl
import com.plcoding.foldio.upload.data.UploadTempCipherSweeper
import com.plcoding.foldio.upload.data.WorkerMasterKeyProvider
import com.plcoding.foldio.upload.data.PreservedTempDecryptor
import com.plcoding.foldio.upload.domain.PendingUploadQuery
import com.plcoding.foldio.upload.domain.PreservedTempDecoder
import com.plcoding.foldio.upload.domain.UploadRepository
import org.koin.core.module.dsl.singleOf
import org.koin.dsl.bind
import org.koin.dsl.module

/**
 * Koin module for the encrypted-upload pipeline (R5.1 + R5.2c).
 *
 * Bindings:
 *  - [ChunkCipher] — platform-backed AEAD codec (Android JCE / iOS libsodium)
 *  - `TempCipherStore` — bound platform-side now (Android
 *    `AndroidFileTempCipherStore` in `PlatformModule.android.kt`, iOS
 *    `IosFileTempCipherStore` in `PlatformModule.ios.kt`). The R5.1
 *    `InMemoryTempCipherStore` is no longer wired into production because
 *    R5.2c's Worker-driven resume requires chunks to survive process death
 *    — observed in PR #105 user testing: in-memory chunks vanished on
 *    `am force-stop`, surfacing as `unknown handle: mem://...` and
 *    `Result.failure()` on resume.
 *  - [UploadApiService] — Ktor client; uses the shared authenticated
 *    `HttpClient` from `coreModule`.
 *  - [UploadRepository] — orchestrator binding to [UploadRepositoryImpl].
 *    Depends on `BackgroundUploadScheduler`, which is bound platform-side
 *    (Android in `PlatformModule.android.kt` → `AndroidBackgroundUploadScheduler`;
 *    iOS in `PlatformModule.ios.kt` → `IosBackgroundUploadScheduler`).
 *  - `PendingUploadDao` — surfaced from the shared `FoldioDatabase`.
 *  - [WorkerMasterKeyProvider] — read-side handle on the
 *    `MasterKeyStore.unwrapWorkerKey()` slot, consumed by the Worker /
 *    BGTask handler (ADR-011).
 */
val uploadModule = module {
    single<ChunkCipher> { defaultChunkCipher() }
    singleOf(::UploadApiService)
    single { UploadSessionCleanup(get()) } bind SessionCleanupParticipant::class
    single<UploadRepository> {
        UploadRepositoryImpl(
            apiService = get(),
            chunkCipher = get(),
            masterKeyVault = get(),
            pendingUploadDao = get(),
            tempCipherStore = get(),
            // Phase E / Gap E (ADR-026) save-back promotion deps. All four are
            // existing singletons — DownloadDao + EditEnvelopeDao from the
            // shared FoldioDatabase (downloadsModule / externalEditModule), and
            // the two cache stores from the platform module. Acyclic leaves, no
            // new bindings, no Koin cycle.
            downloadDao = get(),
            downloadCacheStore = get(),
            editEnvelopeDao = get(),
            editEnvelopeCacheStore = get(),
            dispatchers = get(),
            networkObserver = get(),
            backgroundUploadScheduler = get(),
            // Sourced from `deviceInfoModule`. The `.deviceName` field is
            // what the /uploads/complete body carries to the server so the
            // version row renders the originating device under each
            // version.
            deviceInfoProvider = get(),
            // D2 Path II provider — lambda indirection avoids a direct
            // constructor cycle with `conflictsModule`
            // (ConflictRepository → UploadRepository → ConflictRepository).
            // Resolved at 404 time inside maybeSynthesizeDeletedElsewhere,
            // well after module-load.
            conflictRepositoryProvider = { get() },
            // ADR-025 — the app-lifetime supervisor scope bound in
            // coreModule. Used to make persistConflictAwaitingRow + the
            // chunk-stage AWAITING status flips survive a Worker
            // cancellation racing with the persist.
            applicationScope = get(),
            logger = get(),
        )
    }
    single { get<FoldioDatabase>().pendingUploadDao() }
    // EXT-007 / EXT-008 — published cross-feature contract for the
    // pending-upload lookup. Conflicts + Sync depend on the domain interface;
    // the DAO stays internal to the upload data layer.
    singleOf(::PendingUploadQueryImpl) bind PendingUploadQuery::class
    singleOf(::WorkerMasterKeyProvider)
    // ADR-025 — helper that reverses the chunk-wire format of a preserved
    // temp blob back to plaintext. Consumed by ConflictRepositoryImpl's
    // Keep Mine / Save As New paths via the [PreservedTempDecoder] domain
    // contract (interface lives in upload.domain so feature consumers
    // never import upload.data classes).
    singleOf(::PreservedTempDecryptor) bind PreservedTempDecoder::class
    // Gap C — cold-start orphan sweep for upload_temp_cipher (mirrors the
    // EditEnvelopeSweeper trigger). createdAtStart so the init-block sweep
    // fires once at boot on both platforms. ConflictRepository (conflictsModule)
    // is injected directly — no cycle, since UploadRepository takes its own
    // ConflictRepository as a `{ get() }` provider.
    single(createdAtStart = true) {
        UploadTempCipherSweeper(
            pendingUploadDao = get(),
            conflictRepository = get(),
            tempCipherStore = get(),
            applicationScope = get(qualifier = ApplicationScopeQualifier),
            dispatchers = get(),
            logger = get(),
        )
    }
}
