package com.plcoding.foldio.quotarecovery.presentation

import com.plcoding.foldio.upload.domain.QuotaDetails
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * #299 — a pending quota-recovery overlay request. [token] is a per-open
 * monotonic id so [QuotaRecoveryOverlay] gives the flow a **fresh** ViewModel
 * each time, even when two consecutive `409`s carry byte-identical [details]
 * (the host keys `koinViewModel` on it).
 */
data class QuotaRecoveryRequest(
    val details: QuotaDetails,
    val token: Long,
)

/**
 * #299 — process-wide holder for the quota-recovery overlay request, so the
 * flow is **global** (mirrors `BatchUploadAggregator`): a foreground upload
 * that hits `409 STORAGE_QUOTA_EXCEEDED` calls [show] from wherever it runs,
 * and the app-level [GlobalQuotaRecoveryHost] renders the overlay regardless of
 * the current screen. Without this the dialog was Files-scoped — a quota error
 * raised after the user navigated away would never surface (and its cleanup
 * affordance would be lost).
 *
 * Registered as a Koin `single` so the signal survives navigation. [show] mints
 * a fresh [QuotaRecoveryRequest.token] each call so back-to-back 409s re-create
 * the flow at its initial dialog step rather than replaying a stale overlay.
 */
class QuotaRecoverySignal {
    private val _request = MutableStateFlow<QuotaRecoveryRequest?>(null)
    val request: StateFlow<QuotaRecoveryRequest?> = _request.asStateFlow()

    private var seq = 0L

    /** Raise the recovery overlay for a quota 409 carrying [details]. */
    fun show(details: QuotaDetails) {
        seq += 1
        val token = seq
        _request.update { QuotaRecoveryRequest(details = details, token = token) }
    }

    /** Clear the overlay (flow finished / dismissed). */
    fun dismiss() {
        _request.update { null }
    }
}
