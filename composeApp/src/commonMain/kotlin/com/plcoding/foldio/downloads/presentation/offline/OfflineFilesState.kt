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
    val selectedRowForActions: OfflineFileRow? = null,
)

/**
 * One completed-download row. Carries only what the row renders + the id needed
 * to evict it — never the cached bytes or any key.
 *
 *  - [fileId] — the downloaded item's id; the row key + the id passed to
 *    `DownloadRepository.evictDownload`.
 *  - [versionId] — the downloaded (pinned) version id; passed to
 *    `ExternalEditor.edit` as the base version + SAF doc-id suffix so the
 *    on-disk copy opens (#290).
 *  - [displayName] — file name for the row label + the file-type icon's extension.
 *  - [sizeBytes] — plaintext byte size for the "{size} · Available offline" line;
 *    `null` → the size segment is omitted.
 *  - [versionNumber] — the downloaded copy's user-facing version (e.g. `3` →
 *    "v3"), rendered between the size and "Available offline"
 *    ("{size} · v{N} · Available offline", Figma `1650:10329`); `null` → the
 *    "· v{N}" segment is omitted. Distinct from [isStale]: both can show at once
 *    (a stale row reads e.g. "2.4 MB · v3 · Available offline" + the "Older
 *    version" chip).
 */
data class OfflineFileRow(
    val fileId: String,
    val versionId: String,
    val displayName: String,
    val sizeBytes: Long?,
    val versionNumber: Int?,
    /**
     * #163 — true when the pinned offline copy ([versionId]) is behind the
     * file's current version. Drives the trailing "Older version" chip so the
     * user knows the cached bytes are stale.
     */
    val isStale: Boolean = false,
)
