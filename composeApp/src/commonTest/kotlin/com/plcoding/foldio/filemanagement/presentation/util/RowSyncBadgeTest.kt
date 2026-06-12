package com.plcoding.foldio.filemanagement.presentation.util

import com.plcoding.foldio.core.designsystem.components.ItemSyncStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * #277-B item 1 — verifies [resolveRowSyncStatus] folds the offline-unreachable
 * fallback into the precomputed status map without overriding a real precomputed
 * badge.
 *
 * Test fun names avoid parentheses (Kotlin/Native iOS test compile rejects `()`
 * in backtick names — `feedback_knative_backtick_paren_test_names`).
 */
class RowSyncBadgeTest {

    @Test
    fun precomputed_status_is_trusted_verbatim() {
        // A precomputed badge (e.g. AVAILABLE) is returned as-is regardless of
        // offline / downloaded inputs — it already reflects the priority walk.
        val result = resolveRowSyncStatus(
            precomputed = ItemSyncStatus.AVAILABLE,
            isOffline = true,
            isDownloaded = false,
        )
        assertEquals(ItemSyncStatus.AVAILABLE, result)
    }

    @Test
    fun precomputed_conflict_is_trusted_even_offline() {
        val result = resolveRowSyncStatus(
            precomputed = ItemSyncStatus.CONFLICT,
            isOffline = true,
            isDownloaded = false,
        )
        assertEquals(ItemSyncStatus.CONFLICT, result)
    }

    @Test
    fun offline_and_not_downloaded_with_no_precomputed_resolves_to_UNAVAILABLE() {
        val result = resolveRowSyncStatus(
            precomputed = null,
            isOffline = true,
            isDownloaded = false,
        )
        assertEquals(ItemSyncStatus.UNAVAILABLE, result)
    }

    @Test
    fun offline_but_downloaded_with_no_precomputed_resolves_to_no_badge() {
        // Defensive: a cached item with no feed entry should NOT flip to
        // UNAVAILABLE just because we're offline.
        val result = resolveRowSyncStatus(
            precomputed = null,
            isOffline = true,
            isDownloaded = true,
        )
        assertNull(result)
    }

    @Test
    fun online_with_no_precomputed_resolves_to_no_badge() {
        val result = resolveRowSyncStatus(
            precomputed = null,
            isOffline = false,
            isDownloaded = false,
        )
        assertNull(result)
    }
}
