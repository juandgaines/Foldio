package com.plcoding.foldio.upload.domain

/**
 * #299 — structured breakdown carried by a `409 STORAGE_QUOTA_EXCEEDED` from
 * `POST /uploads/initiate` (see `docs/backend-api/04-upload-flow.md` §Step 1).
 *
 * Lets the quota-recovery UI decide *why* an upload is blocked:
 *  - [isGenuinelyFull] (`storedBytes >= quotaBytes`) → the user must delete
 *    files/versions to free real space;
 *  - else [isReclaimable] (`reclaimableBytes > 0`) → other in-flight uploads
 *    (this device or others) are holding quota; cancelling some via
 *    `GET /uploads` → `DELETE /uploads/{id}` frees it.
 *
 * Quota usage = `storedBytes + reservedBytes`; `GET /storage` reports
 * `storedBytes` only, so this 409 body is the authoritative "what's reserved
 * right now". All five fields are bytes.
 */
data class QuotaDetails(
    val quotaBytes: Long,
    val storedBytes: Long,
    val reservedBytes: Long,
    val requestedBytes: Long,
    val reclaimableBytes: Long,
) {
    /** Persisted bytes already meet or exceed the quota — genuinely out of space. */
    val isGenuinelyFull: Boolean get() = storedBytes >= quotaBytes

    /** In-flight uploads are holding quota that cancelling would free. */
    val isReclaimable: Boolean get() = reclaimableBytes > 0
}
