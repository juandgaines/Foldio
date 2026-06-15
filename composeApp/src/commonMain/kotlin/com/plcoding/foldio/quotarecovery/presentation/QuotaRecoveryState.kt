package com.plcoding.foldio.quotarecovery.presentation

import com.plcoding.foldio.core.designsystem.components.VersionDeviceKind
import com.plcoding.foldio.upload.domain.QuotaDetails

/**
 * #299 — drives the quota-exceeded recovery flow shown over the file browser
 * when an upload hits `409 STORAGE_QUOTA_EXCEEDED`.
 *
 * The flow is two-step: the "Storage full" dialog ([Step.Dialog]) leads to the
 * "Active uploads" sheet ([Step.Sheet]) when the user chooses to reclaim quota
 * held by other devices' in-flight uploads. [confirm] overlays a destructive
 * confirmation on either step.
 */
data class QuotaRecoveryState(
    val quota: QuotaDetails,
    val step: Step = Step.Dialog,
    val isLoadingSessions: Boolean = false,
    /** True when the last `GET /uploads` failed — drives the sheet error+retry row. */
    val loadFailed: Boolean = false,
    val deviceGroups: List<DeviceUploadGroup> = emptyList(),
    val confirm: ConfirmTarget? = null,
    val isCancelling: Boolean = false,
) {
    enum class Step { Dialog, Sheet }
}

/**
 * One device's in-flight uploads, aggregated from `GET /uploads` rows that
 * share a [deviceName]. [deviceName] is `null` for sessions the server has no
 * device label for (the overlay renders a localized fallback). [progress] is
 * `null` when every session is still queued (no chunk accepted yet).
 */
data class DeviceUploadGroup(
    val deviceName: String?,
    val deviceKind: VersionDeviceKind,
    val uploadIds: List<String>,
    val fileCount: Int,
    val totalBytes: Long,
    val progress: Float?,
)

/** Which sessions a pending cancel-confirmation targets. */
sealed interface ConfirmTarget {
    data class One(val group: DeviceUploadGroup) : ConfirmTarget
    data object All : ConfirmTarget
}
