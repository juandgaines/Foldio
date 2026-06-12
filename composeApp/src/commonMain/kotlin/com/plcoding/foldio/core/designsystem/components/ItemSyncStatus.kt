package com.plcoding.foldio.core.designsystem.components

/**
 * Per-item sync state shown by the file-row sync badge. Twelve values matching
 * the **exact 12 Figma file states** of `file-list-item · v2` (node `1375:8169`,
 * badge atom `1001:472`). Folders expose a 7-value subset of these (no
 * Upload/Download states — folders aren't a single transferable blob):
 * SYNCED (→ no badge), AVAILABLE, UNAVAILABLE, SYNCING, ERROR, CONFLICT, STALE.
 *
 * The Sync slot carries three orthogonal concerns; a renderer/mapper resolves
 * exactly one value per item by the priority **Activity → Freshness → Offline
 * readiness** (see [ItemSyncStatusMapper]):
 *  - **ACTIVITY** (transient, highest priority): SYNCING, UPLOADING,
 *    UPLOAD_QUEUED, DOWNLOADING, DOWNLOAD_QUEUED, DOWNLOAD_FAILED, ERROR,
 *    CONFLICT.
 *  - **FRESHNESS** (passive, vs. cloud): SYNCED (default), STALE (cloud newer).
 *  - **OFFLINE READINESS** (pinned-for-offline): AVAILABLE (pinned + downloaded),
 *    UNAVAILABLE (pinned, bytes not yet here). Non-pinned items show no
 *    offline-readiness badge.
 *
 * **Naming note**: do not confuse with [com.plcoding.foldio.sync.domain.SyncStatus],
 * which is the engine-wide connection state for the SSE/sync repository
 * (CONNECTING / SYNCED / PAUSED / ERROR / OFFLINE). That one tracks the
 * background pipeline; this one tracks an individual item's transfer state.
 */
enum class ItemSyncStatus {
    /** Successfully synced and present locally (freshness default). File: green check; folder: no badge. */
    SYNCED,
    /** Pinned for offline AND bytes downloaded — locally readable. */
    AVAILABLE,
    /** Pinned for offline but bytes NOT yet downloaded — row name dims to onSurfaceVariant. */
    UNAVAILABLE,
    /** Generic in-flight sync. */
    SYNCING,
    /** Active upload in progress. */
    UPLOADING,
    /** Upload queued, not yet started. */
    UPLOAD_QUEUED,
    /** Generic sync/upload error state. */
    ERROR,
    /** Server-side OCC conflict on this item — needs resolution. */
    CONFLICT,
    /**
     * Freshness: the cloud has a newer version than the local copy.
     *
     * Forward-compat (issue #197): the sync engine does NOT yet expose a
     * freshness signal (cloud-version-newer), so [ItemSyncStatusMapper] never
     * emits this today. The mapping + badge ARE wired so the moment a freshness
     * source lands it lights up. See `// TODO(#197)` in [ItemSyncStatusMapper].
     */
    STALE,
    /** Active download in progress (carries progress %). */
    DOWNLOADING,
    /** Download attempt failed. */
    DOWNLOAD_FAILED,
    /** Download queued, not yet started. */
    DOWNLOAD_QUEUED,
}
