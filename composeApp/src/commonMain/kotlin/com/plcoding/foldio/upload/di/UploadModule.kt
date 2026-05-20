package com.plcoding.foldio.upload.di

import com.plcoding.foldio.core.database.FoldioDatabase
import com.plcoding.foldio.core.domain.crypto.ChunkCipher
import com.plcoding.foldio.core.domain.crypto.defaultChunkCipher
import com.plcoding.foldio.upload.data.InMemoryTempCipherStore
import com.plcoding.foldio.upload.data.TempCipherStore
import com.plcoding.foldio.upload.data.UploadApiService
import com.plcoding.foldio.upload.data.UploadRepositoryImpl
import com.plcoding.foldio.upload.data.WorkerMasterKeyProvider
import com.plcoding.foldio.upload.domain.UploadRepository
import org.koin.core.module.dsl.singleOf
import org.koin.dsl.bind
import org.koin.dsl.module

/**
 * Koin module for the R5.1 encrypted-upload pipeline.
 *
 * Bindings:
 *  - [ChunkCipher] — platform-backed AEAD codec (Android JCE / iOS libsodium)
 *  - [TempCipherStore] — for R5.1 only the in-memory variant is wired so
 *    `composeApp:assembleDebug` succeeds without the platform actuals
 *    landing. R5.2 replaces this with `AndroidFileTempCipherStore` /
 *    `IosFileTempCipherStore` and switches the binding via a platform
 *    module override.
 *  - [UploadApiService] — Ktor client; uses the shared authenticated
 *    `HttpClient` from `coreModule`.
 *  - [UploadRepository] — orchestrator binding to [UploadRepositoryImpl].
 *  - `PendingUploadDao` — surfaced from the shared `FoldioDatabase`.
 */
val uploadModule = module {
    single<ChunkCipher> { defaultChunkCipher() }
    single<TempCipherStore> { InMemoryTempCipherStore() }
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
        )
    }
    single { get<FoldioDatabase>().pendingUploadDao() }
    // [FUTURE-PHASE] STUB — bound for R5.2c UploadWorker consumption. See
    // [WorkerMasterKeyProvider] KDoc and ADR-011.
    singleOf(::WorkerMasterKeyProvider)
}
