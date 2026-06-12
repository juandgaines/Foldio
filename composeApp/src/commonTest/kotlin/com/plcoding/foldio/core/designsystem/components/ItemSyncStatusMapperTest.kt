package com.plcoding.foldio.core.designsystem.components

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * #197 — verifies [resolveItemSyncStatus] resolves exactly one [ItemSyncStatus]
 * per item by the **Activity → Freshness → Offline readiness** priority.
 *
 * Test fun names avoid parentheses (Kotlin/Native iOS test compile rejects `()`
 * in backtick names — `feedback_knative_backtick_paren_test_names`).
 */
class ItemSyncStatusMapperTest {

    // ---- Default --------------------------------------------------------------

    @Test
    fun no_activity_not_pinned_fresh_resolves_to_SYNCED() {
        val result = resolveItemSyncStatus(
            downloadFacet = ItemDownloadFacet.NONE,
            syncFacet = ItemSyncFacet.NONE,
            isStale = false,
        )
        assertEquals(ItemSyncStatus.SYNCED, result)
    }

    // ---- Offline readiness ----------------------------------------------------

    @Test
    fun pinned_and_downloaded_resolves_to_AVAILABLE() {
        val result = resolveItemSyncStatus(
            downloadFacet = ItemDownloadFacet.COMPLETED,
            syncFacet = ItemSyncFacet.NONE,
        )
        assertEquals(ItemSyncStatus.AVAILABLE, result)
    }

    @Test
    fun pinned_not_downloaded_resolves_to_UNAVAILABLE() {
        val result = resolveItemSyncStatus(
            downloadFacet = ItemDownloadFacet.PINNED_NOT_DOWNLOADED,
            syncFacet = ItemSyncFacet.NONE,
        )
        assertEquals(ItemSyncStatus.UNAVAILABLE, result)
    }

    // ---- Download activity ----------------------------------------------------

    @Test
    fun download_in_flight_resolves_to_DOWNLOADING() {
        val result = resolveItemSyncStatus(
            downloadFacet = ItemDownloadFacet.DOWNLOADING,
            syncFacet = ItemSyncFacet.NONE,
        )
        assertEquals(ItemSyncStatus.DOWNLOADING, result)
    }

    @Test
    fun download_queued_resolves_to_DOWNLOAD_QUEUED() {
        val result = resolveItemSyncStatus(
            downloadFacet = ItemDownloadFacet.QUEUED,
            syncFacet = ItemSyncFacet.NONE,
        )
        assertEquals(ItemSyncStatus.DOWNLOAD_QUEUED, result)
    }

    @Test
    fun download_failed_resolves_to_DOWNLOAD_FAILED() {
        val result = resolveItemSyncStatus(
            downloadFacet = ItemDownloadFacet.FAILED,
            syncFacet = ItemSyncFacet.NONE,
        )
        assertEquals(ItemSyncStatus.DOWNLOAD_FAILED, result)
    }

    // ---- Sync / upload activity ----------------------------------------------

    @Test
    fun syncing_resolves_to_SYNCING() {
        val result = resolveItemSyncStatus(
            downloadFacet = ItemDownloadFacet.NONE,
            syncFacet = ItemSyncFacet.SYNCING,
        )
        assertEquals(ItemSyncStatus.SYNCING, result)
    }

    @Test
    fun uploading_resolves_to_UPLOADING() {
        val result = resolveItemSyncStatus(
            downloadFacet = ItemDownloadFacet.NONE,
            syncFacet = ItemSyncFacet.UPLOADING,
        )
        assertEquals(ItemSyncStatus.UPLOADING, result)
    }

    @Test
    fun upload_queued_resolves_to_UPLOAD_QUEUED() {
        val result = resolveItemSyncStatus(
            downloadFacet = ItemDownloadFacet.NONE,
            syncFacet = ItemSyncFacet.UPLOAD_QUEUED,
        )
        assertEquals(ItemSyncStatus.UPLOAD_QUEUED, result)
    }

    @Test
    fun sync_error_resolves_to_ERROR() {
        val result = resolveItemSyncStatus(
            downloadFacet = ItemDownloadFacet.NONE,
            syncFacet = ItemSyncFacet.ERROR,
        )
        assertEquals(ItemSyncStatus.ERROR, result)
    }

    @Test
    fun conflict_resolves_to_CONFLICT() {
        val result = resolveItemSyncStatus(
            downloadFacet = ItemDownloadFacet.NONE,
            syncFacet = ItemSyncFacet.CONFLICT,
        )
        assertEquals(ItemSyncStatus.CONFLICT, result)
    }

    // ---- Freshness ------------------------------------------------------------

    @Test
    fun fresh_default_with_stale_flag_resolves_to_STALE() {
        val result = resolveItemSyncStatus(
            downloadFacet = ItemDownloadFacet.NONE,
            syncFacet = ItemSyncFacet.NONE,
            isStale = true,
        )
        assertEquals(ItemSyncStatus.STALE, result)
    }

    // ---- Priority: Activity > Freshness > Offline readiness --------------------

    @Test
    fun activity_beats_offline_readiness_downloading_over_available() {
        // A pinned + already-completed file that is mid-download (e.g. refresh)
        // shows DOWNLOADING (activity), not AVAILABLE (offline readiness).
        val result = resolveItemSyncStatus(
            downloadFacet = ItemDownloadFacet.DOWNLOADING,
            syncFacet = ItemSyncFacet.NONE,
        )
        assertEquals(ItemSyncStatus.DOWNLOADING, result)
    }

    @Test
    fun activity_beats_freshness_uploading_over_stale() {
        val result = resolveItemSyncStatus(
            downloadFacet = ItemDownloadFacet.NONE,
            syncFacet = ItemSyncFacet.UPLOADING,
            isStale = true,
        )
        assertEquals(ItemSyncStatus.UPLOADING, result)
    }

    @Test
    fun freshness_beats_offline_readiness_stale_over_available() {
        // Pinned + downloaded but the cloud has a newer version → STALE wins
        // over AVAILABLE (freshness above offline readiness).
        val result = resolveItemSyncStatus(
            downloadFacet = ItemDownloadFacet.COMPLETED,
            syncFacet = ItemSyncFacet.NONE,
            isStale = true,
        )
        assertEquals(ItemSyncStatus.STALE, result)
    }

    @Test
    fun sync_activity_beats_download_activity_conflict_over_downloading() {
        // When both lifecycles are active, the sync/upload facet (in-flight
        // write to cloud) wins over the download facet.
        val result = resolveItemSyncStatus(
            downloadFacet = ItemDownloadFacet.DOWNLOADING,
            syncFacet = ItemSyncFacet.CONFLICT,
        )
        assertEquals(ItemSyncStatus.CONFLICT, result)
    }

    // ---- #277-B item 1: offline unreachable ----------------------------------

    @Test
    fun offline_unreachable_not_pinned_resolves_to_UNAVAILABLE() {
        // Offline AND no local bytes (not pinned, not cached) → UNAVAILABLE.
        val result = resolveItemSyncStatus(
            downloadFacet = ItemDownloadFacet.NONE,
            syncFacet = ItemSyncFacet.NONE,
            isOfflineUnreachable = true,
        )
        assertEquals(ItemSyncStatus.UNAVAILABLE, result)
    }

    @Test
    fun offline_unreachable_false_not_pinned_resolves_to_SYNCED() {
        // Online (reachable) + not pinned + fresh → SYNCED (default).
        val result = resolveItemSyncStatus(
            downloadFacet = ItemDownloadFacet.NONE,
            syncFacet = ItemSyncFacet.NONE,
            isOfflineUnreachable = false,
        )
        assertEquals(ItemSyncStatus.SYNCED, result)
    }

    @Test
    fun offline_readiness_beats_offline_unreachable_available_over_unavailable() {
        // A pinned + COMPLETED item is locally readable even offline → AVAILABLE
        // must win over the offline-unreachable UNAVAILABLE fallback.
        val result = resolveItemSyncStatus(
            downloadFacet = ItemDownloadFacet.COMPLETED,
            syncFacet = ItemSyncFacet.NONE,
            isOfflineUnreachable = true,
        )
        assertEquals(ItemSyncStatus.AVAILABLE, result)
    }

    @Test
    fun activity_beats_offline_unreachable_downloading_over_unavailable() {
        // An in-flight download while offline still shows its activity badge.
        val result = resolveItemSyncStatus(
            downloadFacet = ItemDownloadFacet.DOWNLOADING,
            syncFacet = ItemSyncFacet.NONE,
            isOfflineUnreachable = true,
        )
        assertEquals(ItemSyncStatus.DOWNLOADING, result)
    }

    @Test
    fun conflict_beats_offline_unreachable() {
        // CONFLICT is Activity-tier and outranks the offline-unreachable fallback.
        val result = resolveItemSyncStatus(
            downloadFacet = ItemDownloadFacet.NONE,
            syncFacet = ItemSyncFacet.CONFLICT,
            isOfflineUnreachable = true,
        )
        assertEquals(ItemSyncStatus.CONFLICT, result)
    }

    @Test
    fun stale_beats_offline_unreachable() {
        // Freshness outranks the offline-unreachable fallback per the priority walk.
        val result = resolveItemSyncStatus(
            downloadFacet = ItemDownloadFacet.NONE,
            syncFacet = ItemSyncFacet.NONE,
            isStale = true,
            isOfflineUnreachable = true,
        )
        assertEquals(ItemSyncStatus.STALE, result)
    }
}
