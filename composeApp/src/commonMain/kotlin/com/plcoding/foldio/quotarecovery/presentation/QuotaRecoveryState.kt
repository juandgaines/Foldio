package com.plcoding.foldio.quotarecovery.presentation

import com.plcoding.foldio.core.designsystem.components.VersionDeviceKind
import com.plcoding.foldio.upload.domain.QuotaDetails

/**
 * #299 — drives the quota-exceeded recovery flow shown over the file browser
 * when an upload hits `409 STORAGE_QUOTA_EXCEEDED`.
 *
 * The flow is two-step: the "Storage full" dialog ([Step.Dialog]) leads to the
 * "Active uploads" sheet ([Step.Sheet]) which lists the in-flight upload
 * sessions verbatim from `GET /uploads` (one row per session — NOT grouped by
 * device). [confirm] overlays a destructive confirmation on either step.
 */
data class QuotaRecoveryState(
    val quota: QuotaDetails,
    val step: Step = Step.Dialog,
    val isLoadingSessions: Boolean = false,
    /** True when the last `GET /uploads` failed — drives the sheet error+retry row. */
    val loadFailed: Boolean = false,
    val uploads: List<ActiveUploadRow> = emptyList(),
    val confirm: ConfirmTarget? = null,
    val isCancelling: Boolean = false,
) {
    enum class Step { Dialog, Sheet }
}

/**
 * One in-flight upload session as returned by `GET /uploads` (one row per
 * session). [deviceName] is `null` for sessions the server has no device label
 * for (the overlay renders a localized fallback) and is shown as context, not
 * a grouping key. [progress] is `(lastSuccessfulChunk + 1) / totalChunks`, or
 * `null` when the session is still queued (no chunk accepted yet).
 */
data class ActiveUploadRow(
    val uploadId: String,
    val fileName: String,
    val deviceName: String?,
    val deviceKind: VersionDeviceKind,
    val sizeBytes: Long,
    val progress: Float?,
)

/** Which sessions a pending cancel-confirmation targets. */
sealed interface ConfirmTarget {
    data class One(val upload: ActiveUploadRow) : ConfirmTarget
    data object All : ConfirmTarget
}
