package com.plcoding.foldio.quotarecovery.di

import com.plcoding.foldio.quotarecovery.presentation.QuotaRecoverySignal
import com.plcoding.foldio.quotarecovery.presentation.QuotaRecoveryViewModel
import com.plcoding.foldio.upload.domain.QuotaDetails
import org.koin.core.module.dsl.singleOf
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
    // #299 — process-wide signal so the recovery overlay is global (shown via
    // GlobalQuotaRecoveryHost from any screen), not Files-scoped.
    singleOf(::QuotaRecoverySignal)

    viewModel { (quota: QuotaDetails) ->
        QuotaRecoveryViewModel(
            quota = quota,
            uploadRepository = get(),
        )
    }
}
