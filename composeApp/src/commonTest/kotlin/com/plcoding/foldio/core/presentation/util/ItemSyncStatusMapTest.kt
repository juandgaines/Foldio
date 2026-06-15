package com.plcoding.foldio.core.presentation.util

import com.plcoding.foldio.core.designsystem.components.ItemDownloadFacet
import com.plcoding.foldio.core.designsystem.components.ItemSyncStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * #274 review — verifies [buildItemSyncStatusMap] is the single source of truth
 * for the per-item badge map shared by Files / Home / Recents, and that it folds
 * the four feeds into one badge per id with the correct priority:
 *
 *   conflict > syncing(refresh) > download-activity > offline-readiness > synced.
 *
 * Test fun names avoid parentheses (Kotlin/Native iOS test compile rejects `()`
 * in backtick names — `feedback_knative_backtick_paren_test_names`).
 */
class ItemSyncStatusMapTest {

    @Test
    fun conflict_outranks_a_refreshing_pinned_file() {
        // Same id is both refreshing AND in conflict — CONFLICT must win.
        val map = buildItemSyncStatusMap(
            offlineAvailableIds = setOf("a"),
            downloadFacetById = mapOf("a" to ItemDownloadFacet.COMPLETED),
            conflictFileIds = setOf("a"),
            refreshingFileIds = setOf("a"),
        )
        assertEquals(ItemSyncStatus.CONFLICT, map["a"])
    }

    @Test
    fun refreshing_outranks_completed_offline_readiness() {
        // #281: a pinned file refreshing to a new version stays COMPLETED in the
        // download feed but must show SYNCING, not AVAILABLE.
        val map = buildItemSyncStatusMap(
            offlineAvailableIds = setOf("a"),
            downloadFacetById = mapOf("a" to ItemDownloadFacet.COMPLETED),
            conflictFileIds = emptySet(),
            refreshingFileIds = setOf("a"),
        )
        assertEquals(ItemSyncStatus.SYNCING, map["a"])
    }

    @Test
    fun download_activity_outranks_offline_readiness() {
        // An in-flight download wins over the offline-pin readiness tier.
        val map = buildItemSyncStatusMap(
            offlineAvailableIds = setOf("a"),
            downloadFacetById = mapOf("a" to ItemDownloadFacet.DOWNLOADING),
            conflictFileIds = emptySet(),
            refreshingFileIds = emptySet(),
        )
        assertEquals(ItemSyncStatus.DOWNLOADING, map["a"])
    }

    @Test
    fun completed_download_resolves_to_available() {
        val map = buildItemSyncStatusMap(
            offlineAvailableIds = emptySet(),
            downloadFacetById = mapOf("a" to ItemDownloadFacet.COMPLETED),
            conflictFileIds = emptySet(),
            refreshingFileIds = emptySet(),
        )
        assertEquals(ItemSyncStatus.AVAILABLE, map["a"])
    }

    @Test
    fun offline_available_id_with_no_download_row_resolves_to_available() {
        // Home / Recents path: an item pinned + COMPLETED for offline that has no
        // separate download row is treated as COMPLETED → AVAILABLE.
        val map = buildItemSyncStatusMap(
            offlineAvailableIds = setOf("a"),
            downloadFacetById = emptyMap(),
            conflictFileIds = emptySet(),
            refreshingFileIds = emptySet(),
        )
        assertEquals(ItemSyncStatus.AVAILABLE, map["a"])
    }

    @Test
    fun key_set_is_the_union_of_all_four_feeds() {
        val map = buildItemSyncStatusMap(
            offlineAvailableIds = setOf("offline"),
            downloadFacetById = mapOf("download" to ItemDownloadFacet.DOWNLOADING),
            conflictFileIds = setOf("conflict"),
            refreshingFileIds = setOf("refresh"),
        )
        assertEquals(setOf("offline", "download", "conflict", "refresh"), map.keys)
        assertEquals(ItemSyncStatus.AVAILABLE, map["offline"])
        assertEquals(ItemSyncStatus.DOWNLOADING, map["download"])
        assertEquals(ItemSyncStatus.CONFLICT, map["conflict"])
        assertEquals(ItemSyncStatus.SYNCING, map["refresh"])
    }

    @Test
    fun failed_upload_resolves_to_error() {
        // #280: a new-version upload that failed → ERROR badge on the existing row.
        val map = buildItemSyncStatusMap(
            offlineAvailableIds = emptySet(),
            downloadFacetById = mapOf("a" to ItemDownloadFacet.COMPLETED),
            conflictFileIds = emptySet(),
            refreshingFileIds = emptySet(),
            failedUploadFileIds = setOf("a"),
        )
        assertEquals(ItemSyncStatus.ERROR, map["a"])
    }

    @Test
    fun in_flight_upload_resolves_to_uploading() {
        // #280: a new-version upload in flight → UPLOADING, outranking the
        // COMPLETED→AVAILABLE offline readiness of the same row.
        val map = buildItemSyncStatusMap(
            offlineAvailableIds = emptySet(),
            downloadFacetById = mapOf("a" to ItemDownloadFacet.COMPLETED),
            conflictFileIds = emptySet(),
            refreshingFileIds = emptySet(),
            uploadingFileIds = setOf("a"),
        )
        assertEquals(ItemSyncStatus.UPLOADING, map["a"])
    }

    @Test
    fun conflict_outranks_upload_activity() {
        // #280: priority conflict > upload activity.
        val map = buildItemSyncStatusMap(
            offlineAvailableIds = emptySet(),
            downloadFacetById = emptyMap(),
            conflictFileIds = setOf("a"),
            refreshingFileIds = emptySet(),
            failedUploadFileIds = setOf("a"),
        )
        assertEquals(ItemSyncStatus.CONFLICT, map["a"])
    }

    @Test
    fun conflict_only_id_with_no_download_row_resolves_to_conflict() {
        // A conflicted id that is neither pinned nor downloaded still surfaces
        // CONFLICT (NONE download facet + CONFLICT sync facet).
        val map = buildItemSyncStatusMap(
            offlineAvailableIds = emptySet(),
            downloadFacetById = emptyMap(),
            conflictFileIds = setOf("a"),
            refreshingFileIds = emptySet(),
        )
        assertEquals(ItemSyncStatus.CONFLICT, map["a"])
    }

    @Test
    fun empty_feeds_produce_an_empty_map() {
        val map = buildItemSyncStatusMap(
            offlineAvailableIds = emptySet(),
            downloadFacetById = emptyMap(),
            conflictFileIds = emptySet(),
            refreshingFileIds = emptySet(),
        )
        assertTrue(map.isEmpty())
    }

    @Test
    fun untracked_id_is_absent_from_the_map() {
        // Only ids in one of the four feeds get an entry — untracked ids resolve
        // at the row instead (offline-unreachable fallback).
        val map = buildItemSyncStatusMap(
            offlineAvailableIds = setOf("a"),
            downloadFacetById = emptyMap(),
            conflictFileIds = emptySet(),
            refreshingFileIds = emptySet(),
        )
        assertNull(map["untracked"])
    }
}
