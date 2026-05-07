package com.plcoding.foldio.core.designsystem.components

/**
 * Per-item sync state shown by the file-row sync badge. Twelve values per
 * Figma node `1001:472` (sync-badge).
 *
 * **Naming note**: do not confuse with [com.plcoding.foldio.sync.domain.SyncStatus],
 * which is the engine-wide connection state for the SSE/sync repository
 * (CONNECTING / SYNCED / PAUSED / ERROR / OFFLINE). That one tracks the
 * background pipeline; this one tracks an individual item's transfer state.
 */
enum class ItemSyncStatus {
    /** Successfully synced and present locally. */
    SYNCED,
    /** Available for download (cloud copy exists, not yet downloaded). */
    AVAILABLE,
    /** Currently unavailable (offline + not cached). */
    UNAVAILABLE,
    /** Generic in-flight sync (covers legacy callers). */
    SYNCING,
    /** Active upload in progress. */
    UPLOADING,
    /** Upload queued, not yet started. */
    UPLOAD_QUEUED,
    /** Generic error state. */
    ERROR,
    /** Server-side conflict on this item. */
    CONFLICT,
    /** Active download in progress. */
    DOWNLOADING,
    /** Download attempt failed. */
    DOWNLOAD_FAILED,
    /** Download queued, not yet started. */
    DOWNLOAD_QUEUED,
    /** Folder with mixed online/offline contents. */
    PARTIALLY_OFFLINE,
}
