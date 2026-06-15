package com.plcoding.foldio.quotarecovery.di

import com.plcoding.foldio.quotarecovery.presentation.QuotaRecoveryViewModel
import com.plcoding.foldio.upload.domain.QuotaDetails
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

/**
 * #299 — Koin module for the quota-exceeded recovery flow. Wired into
 * `com.plcoding.foldio.core.di.initKoin` alongside the other feature modules.
 *
 * The ViewModel is parametrised with the [QuotaDetails] from the
 * `409 STORAGE_QUOTA_EXCEEDED` that opened the flow (passed via `parametersOf`
 * from `QuotaRecoveryOverlay`); the repository handles `GET /uploads` +
 * `DELETE /uploads/{id}` for session reclaim.
 */
val quotaRecoveryModule = module {
    viewModel { (quota: QuotaDetails) ->
        QuotaRecoveryViewModel(
            quota = quota,
            uploadRepository = get(),
        )
    }
}
