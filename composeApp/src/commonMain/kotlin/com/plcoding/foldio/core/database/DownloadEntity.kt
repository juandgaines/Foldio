package com.plcoding.foldio.core.database

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * One row per tracked offline download (R5.4 / ADR-019). Durable across
 * process death so the Sync activity feed and Offline Files screen can
 * reconstruct download state on cold start — mirrors
 * [com.plcoding.foldio.core.database.PendingUploadEntity], but unlike
 * the upload table a `COMPLETED` row is *retained* (it represents a file
 * cached at rest and openable via decrypt-on-access). Eviction is the only
 * thing that removes a completed row.
 *
 * Stored columns:
 *
 *  - `downloadId` — client-generated identity for the download attempt, PK.
 *    Distinct from `fileId` so the row survives even while we change which
 *    version is being fetched; the table is keyed by it for upsert.
 *  - `fileId` / `versionId` — canonical UUID strings of the file + the version
 *    whose envelope is cached. Indexed on `fileId` so the External-Edit
 *    "is this file downloaded?" gate and the `byFileId` lookup are an index
 *    seek, not a scan.
 *  - `displayName` — file name for the feed / Offline Files row.
 *  - `state` — [com.plcoding.foldio.downloads.domain.DownloadState] name. Stored
 *    as the enum name string (human-debuggable, additive-safe) rather than an
 *    ordinal so reordering the enum can't silently re-map persisted rows.
 *  - `bytesDownloaded` / `totalBytes` — ciphertext-envelope progress. `totalBytes`
 *    is the on-the-wire envelope size (null until the fetch starts / Content-Length
 *    is known); the foreground v1 fetch is a single shot so `bytesDownloaded`
 *    jumps 0 → `totalBytes` on completion. Kept as columns now so a future
 *    streaming/background downloader (out of scope for v1) can update progress
 *    without a migration.
 *  - `localCiphertextPath` — opaque [com.plcoding.foldio.downloads.domain.DownloadCacheStore]
 *    handle (`file://…`) to the cached encrypted envelope. Null until `COMPLETED`.
 *    The plaintext is NEVER stored — it is produced on access via
 *    `FileContentResolver` / `FileDecryptor`.
 *  - `sizeBytes` — plaintext byte count (from `FileVersionDto.plaintextSize`),
 *    surfaced as row metadata and required to split the cached envelope on the
 *    chunk boundary at decrypt-on-access time.
 *  - `createdAt` — enqueue time (epoch millis); the feed orders oldest-first.
 *  - `lastAccessedAt` — last decrypt-on-access time (epoch millis), null until
 *    first opened. Lets a future LRU eviction policy (storage management) pick
 *    victims; unused by v1 logic but persisted now to avoid a later migration.
 *  - `errorReason` — stable error-code string persisted on a terminal `FAILED`
 *    so a restored row can show the real reason after process death (the
 *    transient failure is gone after a restart). Null while QUEUED / DOWNLOADING /
 *    COMPLETED or never failed.
 *  - `wrappedDek` — base64 AES-GCM wrap of the per-version DEK under the user's
 *    masterKey (ADR-023). Persisted alongside the cached ciphertext at COMPLETED
 *    so the External-Edit cache-hit decrypt path (issue #188) can recover the
 *    DEK locally without a network round-trip to `/download-url`. Empty string
 *    ('') while DOWNLOADING / QUEUED / FAILED — the COMPLETED transition is the
 *    only writer. Greenfield rollout (matching PR #189 / `versions` /
 *    `pending_uploads`): non-null with `DEFAULT ''` migration so any
 *    pre-migration row surfaces as `MALFORMED_ENVELOPE` at decrypt time and the
 *    user evicts + re-downloads — there should be no pre-migration rows in
 *    practice (backend is pre-production).
 *  - `partialPath` — opaque [com.plcoding.foldio.downloads.domain.DownloadCacheStore]
 *    handle (`file://…`) to the in-progress `.bin.part` partial download (W5b /
 *    ADR-027). Set while a resumable Worker download is accumulating ranged
 *    slices so the cursor survives app-kill / reboot; null for QUEUED /
 *    COMPLETED / FAILED rows and any pre-v14 row (the v13→v14 migration adds the
 *    column nullable, no default). The partial bytes themselves live on disk via
 *    `DownloadCacheStore.appendPartial`; this column only records where.
 *  - `versionNumber` — monotonic display number (1, 2, 3, …) of the cached
 *    `versionId`, surfaced as the `· v{N} ·` segment in the Offline Files row
 *    (#162 Unit 4). Best-effort: resolved from the `versions` cache at the
 *    COMPLETED transition (`VersionDao.getById(versionId).versionNumber`) and
 *    null when that version was never cached (e.g. a pin elevated from the warm
 *    edit cache before the version list was fetched) or for any pre-v17 row (the
 *    v16→v17 migration adds the column nullable, no default). Null renders the
 *    row without the version segment — never blocks the download.
 *
 * The whole `FoldioDatabase` is SQLCipher-encrypted at rest (see
 * `DatabaseFactory.android.kt` / `.ios.kt`), so these file names / structure
 * columns are encrypted on disk per CLAUDE.md §Security; the cached ciphertext
 * bytes themselves are the already-encrypted ZK envelope, never plaintext.
 */
@Entity(
    tableName = "downloads",
    indices = [Index(value = ["fileId"])],
)
data class DownloadEntity(
    @PrimaryKey val downloadId: String,
    val fileId: String,
    val versionId: String,
    val displayName: String,
    val state: String,
    val bytesDownloaded: Long,
    val totalBytes: Long?,
    val localCiphertextPath: String?,
    val sizeBytes: Long?,
    val createdAt: Long,
    val lastAccessedAt: Long?,
    val errorReason: String?,
    val wrappedDek: String,
    val partialPath: String? = null,
    val versionNumber: Int? = null,
)
