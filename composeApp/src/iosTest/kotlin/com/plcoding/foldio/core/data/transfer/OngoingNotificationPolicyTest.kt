package com.plcoding.foldio.core.data.transfer

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Pure-logic coverage for the ongoing/progress-notification decision surface ([OngoingNotificationPolicy]).
 * The UNUserNotificationCenter side of [IosTransferNotifier] can't run headless, so we exercise the
 * side-effect-free seams the notifier delegates to: the stable identifiers, the foreground-suppression
 * decision, the percent mapping + post-throttle, and the Android-parity title/body text.
 */
class OngoingNotificationPolicyTest {

    // ---- stable identifiers (updates REPLACE, not stack) ----

    @Test
    fun identifiers_are_stable_per_transfer() {
        assertEquals("upload-progress-u1", OngoingNotificationPolicy.uploadIdentifier("u1"))
        assertEquals("download-ongoing-f1", OngoingNotificationPolicy.downloadIdentifier("f1"))
        // Same id for repeated posts of the same transfer => iOS replaces in place.
        assertEquals(
            OngoingNotificationPolicy.uploadIdentifier("u1"),
            OngoingNotificationPolicy.uploadIdentifier("u1"),
        )
    }

    // ---- foreground suppression seam ----

    @Test
    fun shouldPost_only_when_backgrounded() {
        assertFalse(OngoingNotificationPolicy.shouldPost(isForeground = true))
        assertTrue(OngoingNotificationPolicy.shouldPost(isForeground = false))
    }

    // ---- percent mapping ----

    @Test
    fun percentOf_maps_and_clamps() {
        assertEquals(0, OngoingNotificationPolicy.percentOf(0f))
        assertEquals(45, OngoingNotificationPolicy.percentOf(0.45f))
        assertEquals(100, OngoingNotificationPolicy.percentOf(1f))
        assertEquals(0, OngoingNotificationPolicy.percentOf(-0.3f))
        assertEquals(100, OngoingNotificationPolicy.percentOf(1.9f))
    }

    // ---- post-throttle ----

    @Test
    fun shouldUpdate_posts_first_sample() {
        assertTrue(OngoingNotificationPolicy.shouldUpdate(lastPercent = null, newPercent = 0))
    }

    @Test
    fun shouldUpdate_throttles_small_steps_below_min() {
        // 3% jump (< MIN_PERCENT_STEP of 5) => suppressed.
        assertFalse(OngoingNotificationPolicy.shouldUpdate(lastPercent = 40, newPercent = 43))
    }

    @Test
    fun shouldUpdate_posts_at_or_above_min_step() {
        assertTrue(OngoingNotificationPolicy.shouldUpdate(lastPercent = 40, newPercent = 45))
        assertTrue(OngoingNotificationPolicy.shouldUpdate(lastPercent = 40, newPercent = 60))
    }

    @Test
    fun shouldUpdate_always_posts_the_final_100() {
        // Even a tiny step to 100 must post so the banner reads 100% before the terminal replaces it.
        assertTrue(OngoingNotificationPolicy.shouldUpdate(lastPercent = 98, newPercent = 100))
    }

    // ---- last-posted cursor: advances ONLY on actual delivery (the "ongoing never appears" fix) ----

    @Test
    fun suppressed_foreground_sample_does_NOT_advance_cursor() {
        // A foreground sample resets the cursor to null; it must NOT leave a stale percent that would
        // then throttle away the first backgrounded post.
        assertNull(
            OngoingNotificationPolicy.nextCursor(
                current = 40, foregroundSuppressed = true, delivered = false, postedPercent = 42,
            ),
        )
    }

    @Test
    fun throttled_sample_leaves_cursor_unchanged() {
        // Backgrounded but not delivered (throttled / add() failed) => cursor stays put so the next
        // sample re-evaluates against the last percent that ACTUALLY reached the centre.
        assertEquals(
            40,
            OngoingNotificationPolicy.nextCursor(
                current = 40, foregroundSuppressed = false, delivered = false, postedPercent = 43,
            ),
        )
    }

    @Test
    fun cursor_advances_only_on_actual_delivery() {
        assertEquals(
            45,
            OngoingNotificationPolicy.nextCursor(
                current = 40, foregroundSuppressed = false, delivered = true, postedPercent = 45,
            ),
        )
    }

    @Test
    fun first_backgrounded_sample_after_foreground_delivers() {
        // Foreground suppression resets the cursor to null...
        val afterForeground = OngoingNotificationPolicy.nextCursor(
            current = 40, foregroundSuppressed = true, delivered = false, postedPercent = 42,
        )
        assertNull(afterForeground)
        // ...so the very next backgrounded sample is a FIRST delivery (shouldUpdate(null, _) == true)
        // and, once delivered, advances the cursor. Net: the notification actually appears.
        assertTrue(OngoingNotificationPolicy.shouldUpdate(afterForeground, newPercent = 0))
        assertEquals(
            0,
            OngoingNotificationPolicy.nextCursor(
                current = afterForeground, foregroundSuppressed = false, delivered = true, postedPercent = 0,
            ),
        )
    }

    // ---- Android-parity text ----

    @Test
    fun uploadTitle_matches_android_uploadworker() {
        assertEquals("Uploading 3. Slot table.mp4", OngoingNotificationPolicy.uploadTitle("3. Slot table.mp4"))
        assertEquals("Uploading…", OngoingNotificationPolicy.uploadTitle(""))
    }

    @Test
    fun uploadBody_is_bare_percent() {
        assertEquals("45%", OngoingNotificationPolicy.percentBody(45))
        assertEquals("0%", OngoingNotificationPolicy.percentBody(0))
        assertEquals("100%", OngoingNotificationPolicy.percentBody(100))
    }

    @Test
    fun downloadTitle_and_body_match_android_downloadworker() {
        assertEquals("Downloading…", OngoingNotificationPolicy.DOWNLOAD_TITLE)
        // No live % while suspended => the pre-progress text (Android parity).
        assertEquals("Saving for offline access", OngoingNotificationPolicy.downloadBody(0f))
        // If a fraction is somehow known, it reads as a percent.
        assertEquals("45%", OngoingNotificationPolicy.downloadBody(0.45f))
    }
}
