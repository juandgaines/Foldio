package com.plcoding.foldio.core.designsystem.components

/**
 * The download-lifecycle facet of an item's badge state, as seen by the row.
 * Mirrors the subset of `downloads.domain.DownloadState` that is relevant to
 * the badge, plus a `NONE` for "not pinned for offline". Kept here (in the DS
 * layer, next to [ItemSyncStatus]) so the mapper has no dependency on the
 * downloads feature module — the ViewModel translates its `DownloadState` into
 * this enum at the call site.
 */
enum class ItemDownloadFacet {
    /** Not pinned for offline — no offline-readiness badge. */
    NONE,

    /** Pinned, download queued (not started). */
    QUEUED,

    /** Pinned, download in flight. */
    DOWNLOADING,

    /** Pinned, download attempt failed. */
    FAILED,

    /** Pinned AND bytes fully downloaded — locally readable. */
    COMPLETED,

    /** Pinned but bytes NOT yet present (e.g. paused, or pin exists with no cache). */
    PINNED_NOT_DOWNLOADED,
}

/**
 * The sync/upload-lifecycle facet of an item's badge state. Driven by the sync
 * engine + upload Worker. Translated from the feature's own upload/sync state
 * by the ViewModel into this DS-local enum so the mapper stays module-free.
 */
enum class ItemSyncFacet {
    /** No active sync/upload activity. */
    NONE,

    /** Generic sync in flight. */
    SYNCING,

    /** Active upload. */
    UPLOADING,

    /** Upload queued. */
    UPLOAD_QUEUED,

    /** Failed sync/upload. */
    ERROR,

    /** OCC conflict needing resolution. */
    CONFLICT,
}

/**
 * Resolves exactly ONE [ItemSyncStatus] per item from its three orthogonal
 * lifecycle facets, by the **Activity → Freshness → Offline readiness** priority
 * locked in the Figma component description (`foldio-sync-state-model-2026-04-28`)
 * and the `offline-sync-badges.md` design cache.
 *
 * Pure + side-effect-free so the ViewModels (Files / Home / Recents) can reuse
 * it and it can be unit-tested with any combination of facets.
 *
 * Priority walk:
 *  1. **ACTIVITY** (transient, wins over everything):
 *     - upload/sync activity: SYNCING / UPLOADING / UPLOAD_QUEUED / ERROR / CONFLICT
 *     - download activity:    DOWNLOADING / DOWNLOAD_QUEUED / DOWNLOAD_FAILED
 *     When both an upload-side and a download-side activity are present, the
 *     upload/sync facet wins (it reflects an in-flight write to the cloud, which
 *     is the more urgent state to surface).
 *  2. **FRESHNESS** (passive, vs. cloud): STALE if [isStale]. (Forward-compat —
 *     no freshness source emits this yet; see [isStale] doc.)
 *  3. **OFFLINE READINESS** (pinned-for-offline): AVAILABLE (pinned + downloaded)
 *     or UNAVAILABLE (pinned, bytes not yet here).
 *  4. **OFFLINE UNREACHABLE** (#277-B item 1): when [isOfflineUnreachable] is
 *     `true` — the device is offline AND the item is neither pinned nor cached —
 *     the item cannot be opened, so it resolves to UNAVAILABLE. This only fires
 *     once Activity, Freshness and pin-based offline readiness have all declined
 *     (it never overrides AVAILABLE, an in-flight DOWNLOADING, etc.). It is the
 *     network-aware sibling of [ItemDownloadFacet.PINNED_NOT_DOWNLOADED]: both
 *     surface UNAVAILABLE, but this one covers the "not pinned, just unreachable
 *     because we're offline" case that no download row models.
 *  5. **DEFAULT**: SYNCED.
 *
 * @param downloadFacet the download lifecycle, or [ItemDownloadFacet.NONE] if
 *   the item is not pinned for offline.
 * @param syncFacet the sync/upload lifecycle, or [ItemSyncFacet.NONE].
 * @param isStale freshness signal — `true` when the cloud has a newer version
 *   than the local copy. **TODO(#197): the sync engine does not yet expose a
 *   freshness signal, so every caller passes `false` today.** The STALE badge +
 *   mapping are in place so the moment a freshness source lands, callers flip
 *   this to `true` and the badge lights up with no further wiring.
 * @param isOfflineUnreachable #277-B — `true` when the device is offline AND the
 *   item has no locally-readable bytes (not pinned, not cached, no COMPLETED
 *   download). Resolves to UNAVAILABLE so the user sees the item can't be opened
 *   offline. Defaults `false` so online callers (and callers that already model
 *   pin state via [downloadFacet]) are unaffected.
 */
fun resolveItemSyncStatus(
    downloadFacet: ItemDownloadFacet,
    syncFacet: ItemSyncFacet,
    isStale: Boolean = false,
    isOfflineUnreachable: Boolean = false,
): ItemSyncStatus {
    // 1. ACTIVITY — upload/sync side first (in-flight write to cloud is most urgent).
    when (syncFacet) {
        ItemSyncFacet.CONFLICT -> return ItemSyncStatus.CONFLICT
        ItemSyncFacet.ERROR -> return ItemSyncStatus.ERROR
        ItemSyncFacet.UPLOADING -> return ItemSyncStatus.UPLOADING
        ItemSyncFacet.UPLOAD_QUEUED -> return ItemSyncStatus.UPLOAD_QUEUED
        ItemSyncFacet.SYNCING -> return ItemSyncStatus.SYNCING
        ItemSyncFacet.NONE -> Unit
    }

    // 1. ACTIVITY — download side.
    when (downloadFacet) {
        ItemDownloadFacet.FAILED -> return ItemSyncStatus.DOWNLOAD_FAILED
        ItemDownloadFacet.DOWNLOADING -> return ItemSyncStatus.DOWNLOADING
        ItemDownloadFacet.QUEUED -> return ItemSyncStatus.DOWNLOAD_QUEUED
        // COMPLETED / PINNED_NOT_DOWNLOADED / NONE are not "activity" — fall through.
        ItemDownloadFacet.COMPLETED,
        ItemDownloadFacet.PINNED_NOT_DOWNLOADED,
        ItemDownloadFacet.NONE -> Unit
    }

    // 2. FRESHNESS.
    if (isStale) return ItemSyncStatus.STALE

    // 3. OFFLINE READINESS (only for pinned items).
    when (downloadFacet) {
        ItemDownloadFacet.COMPLETED -> return ItemSyncStatus.AVAILABLE
        ItemDownloadFacet.PINNED_NOT_DOWNLOADED -> return ItemSyncStatus.UNAVAILABLE
        // Not pinned (or a non-terminal download facet that already fell through
        // the activity walk above) — keep resolving.
        ItemDownloadFacet.NONE,
        ItemDownloadFacet.QUEUED,
        ItemDownloadFacet.DOWNLOADING,
        ItemDownloadFacet.FAILED -> Unit
    }

    // 4. OFFLINE UNREACHABLE (#277-B item 1) — offline + no local bytes.
    if (isOfflineUnreachable) return ItemSyncStatus.UNAVAILABLE

    // 5. DEFAULT — online (or cached), nothing in flight, fresh.
    return ItemSyncStatus.SYNCED
}
