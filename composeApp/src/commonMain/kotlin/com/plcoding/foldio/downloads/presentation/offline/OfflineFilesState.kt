package com.plcoding.foldio.downloads.presentation.offline

/**
 * Immutable UI state for the Offline Files screen (W5b / ADR-018). The screen
 * lists every COMPLETED download — files whose ciphertext is cached at rest and
 * openable offline via decrypt-on-access (ADR-019) — reached from Settings →
 * "Manage offline files" (Figma `1650:10319`).
 *
 * @param files the COMPLETED downloads, projected from
 *   `DownloadRepository.observeDownloads()` (in-flight states are filtered out —
 *   those live on the Sync feed). Ordered by the feed.
 * @param isLoading true until the first feed emission lands, so the body shows a
 *   skeleton rather than flashing the empty state on cold start (never a blank
 *   surface — REL).
 */
data class OfflineFilesState(
    val files: List<OfflineFileRow> = emptyList(),
    val isLoading: Boolean = true,
)

/**
 * One completed-download row. Carries only what the row renders + the id needed
 * to evict it — never the cached bytes or any key.
 *
 *  - [fileId] — the downloaded item's id; the row key, the id passed to
 *    `DownloadRepository.evictDownload`, and the SAF document id for the
 *    read-only "Open with…" tap (ADR-020).
 *  - [versionId] — the cached version; forwarded to `ExternalEditor.view` so the
 *    provider decrypts the right version's ciphertext.
 *  - [displayName] — file name for the row label + the file-type icon's extension.
 *  - [sizeBytes] — plaintext byte size for the "{size} · Available offline" line;
 *    `null` → the size segment is omitted.
 *
 * `DownloadStatus` carries no MIME type, so the row has none either; the
 * Open-with launch defaults to `application/octet-stream` and lets the OS chooser
 * resolve a viewer (ADR-020).
 */
data class OfflineFileRow(
    val fileId: String,
    val versionId: String,
    val displayName: String,
    val sizeBytes: Long?,
)
