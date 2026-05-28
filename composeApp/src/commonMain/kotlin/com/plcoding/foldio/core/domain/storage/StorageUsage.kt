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
)
