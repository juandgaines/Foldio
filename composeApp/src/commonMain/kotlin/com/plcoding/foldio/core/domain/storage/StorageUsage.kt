package com.plcoding.foldio.core.domain.storage

/**
 * Server-side storage quota + usage figures for the authenticated user
 * (`GET /storage/usage`). Lives in `core/domain` because three features consume
 * it — Settings ([com.plcoding.foldio.settings.domain.StorageRepository]),
 * File Management ([com.plcoding.foldio.filemanagement.domain.FileRepository])
 * and Home ([com.plcoding.foldio.home.domain.HomeRepository]) — and per the
 * architecture rules, cross-feature shared types live here, not as a direct
 * import from a sibling feature's domain.
 *
 * The per-kind breakdown is intentionally typed as `Map<String, Long>` keyed
 * by the on-wire `FileKind.wire` string ("IMAGE" / "VIDEO" / ... / "OTHER"),
 * NOT by the file-management `FileKind` enum — `core` cannot depend on a
 * feature. Consumers that need typed keys (e.g. the Home storage chart)
 * decode each wire key locally with `FileKind.valueOf` and discard unknown
 * keys.
 */
data class StorageUsage(
    val totalBytes: Long,
    val usedBytes: Long,
    val versionHistoryBytes: Long,
    val breakdown: Map<String, Long> = emptyMap(),
    // Additive fields (GET /storage/usage). `reservedBytes` is quota held by
    // INITIATED/IN_PROGRESS uploads — it counts toward the quota IN ADDITION to
    // `usedBytes`, not folded into it. `availableBytes` = max(0, total − used −
    // reserved) is the true space a new upload can claim now; prefer it over
    // `totalBytes − usedBytes` (which over-reports while uploads are in flight).
    // Default 0 keeps older payloads / tests valid.
    val reservedBytes: Long = 0L,
    val availableBytes: Long = 0L,
    val activeUploadCount: Int = 0,
)
