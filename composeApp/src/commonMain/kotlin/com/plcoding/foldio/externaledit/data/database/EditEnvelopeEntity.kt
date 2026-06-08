package com.plcoding.foldio.externaledit.data.database

import androidx.room.Entity

/**
 * One row per **warm-cached** edit envelope (ADR-026). Sibling to
 * [com.plcoding.foldio.downloads.data.database.DownloadEntity] but with
 * deliberately weaker durability semantics — populated as a side-effect of
 * `ExternalEditCoordinator.resolvePlaintext`'s network leg and freely
 * reclaimed by the OS (the file lives under `cacheDir`) or by the in-app
 * `EditEnvelopeSweeper` (TTL + adaptive LRU).
 *
 * The Room row holds **metadata only**: the ciphertext bytes themselves live
 * on the filesystem in
 * `cacheDir/edit_envelope_cache/<fileId>_<versionId>.bin` (Android) /
 * `NSCachesDirectory/edit_envelope_cache/...` (iOS) via
 * [com.plcoding.foldio.externaledit.domain.EditEnvelopeCacheStore].
 *
 * Composite primary key on `(fileId, versionId)` — every concrete version of
 * a file is independently cacheable, the same file can have N cached
 * versions in flight at once (though the sweeper budget will typically
 * collapse this to 1-2 in practice).
 *
 * Columns:
 *  - `fileId` / `versionId` — composite PK.
 *  - `wrappedDek` — base64 AES-GCM wrap of the per-version DEK under the
 *    user's masterKey (ADR-023). Captured from the `/download-url`
 *    response by the network leg + persisted here so the warm-cache decrypt
 *    path can unwrap locally without a network round-trip. Safe to persist
 *    at-rest per ADR-026 §3 (masterKey threat boundary + SQLCipher).
 *  - `byteSize` — ciphertext envelope size in bytes. Fed into the
 *    [com.plcoding.foldio.externaledit.data.EditEnvelopeSweeper] adaptive
 *    budget formula.
 *  - `lastAccessedAt` — epoch millis of last successful decrypt-hit.
 *    Updated on every read; drives the TTL + LRU eviction order.
 *  - `createdAt` — epoch millis of first write. Unused by current logic but
 *    persisted for future telemetry / debugging.
 *
 * The whole `FoldioDatabase` is SQLCipher-encrypted at rest (ADR-004), so
 * the row + its `wrappedDek` are double-protected on disk.
 */
@Entity(
    tableName = "edit_envelope_cache",
    primaryKeys = ["fileId", "versionId"],
)
data class EditEnvelopeEntity(
    val fileId: String,
    val versionId: String,
    val wrappedDek: String,
    val byteSize: Long,
    val lastAccessedAt: Long,
    val createdAt: Long,
)
