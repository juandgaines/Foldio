package com.plcoding.foldio.upload.di

import com.plcoding.foldio.upload.domain.BackgroundUploadScheduler

import com.plcoding.foldio.core.database.FoldioDatabase
import com.plcoding.foldio.core.domain.crypto.ChunkCipher
import com.plcoding.foldio.core.domain.crypto.defaultChunkCipher
import com.plcoding.foldio.upload.data.PendingUploadPreInitSweeper
import com.plcoding.foldio.upload.data.UploadApiService
import com.plcoding.foldio.upload.data.UploadRepositoryImpl
import com.plcoding.foldio.upload.data.WorkerMasterKeyProvider
import com.plcoding.foldio.upload.domain.UploadRepository
import org.koin.core.module.dsl.singleOf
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
    single<UploadRepository> {
        UploadRepositoryImpl(
            apiService = get(),
            chunkCipher = get(),
            masterKeyVault = get(),
            pendingUploadDao = get(),
            tempCipherStore = get(),
            dispatchers = get(),
            networkObserver = get(),
            backgroundUploadScheduler = get(),
            // Sourced from `deviceInfoModule`. The `.deviceName` field is
            // what the /uploads/complete body carries to the server so the
            // version row renders the originating device under each
            // version.
            deviceInfoProvider = get(),
        )
    }
    single { get<FoldioDatabase>().pendingUploadDao() }
    singleOf(::WorkerMasterKeyProvider)

    // Boot-time cleanup of orphaned pre-init pending_uploads placeholders
    // (Fix-7 Option A). createdAtStart so the sweep runs during initKoin on
    // the application scope; failures are best-effort and never block boot.
    single(createdAtStart = true) {
        PendingUploadPreInitSweeper(
            pendingUploadDao = get(),
            applicationScope = get(),
            dispatchers = get(),
        )
    }
}
