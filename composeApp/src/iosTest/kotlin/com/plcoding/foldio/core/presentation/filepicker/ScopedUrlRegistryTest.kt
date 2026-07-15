package com.plcoding.foldio.core.presentation.filepicker

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.test.runTest
import platform.Foundation.NSURL
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * [ScopedUrlRegistry] is the seam that keeps the picker's `NSURL` **object**
 * reachable from pick to open. The identity assertion below is the whole
 * point: an `NSURL` rebuilt from a path is a different object and carries no
 * security scope, which is what made Files-app imports fail.
 */
@OptIn(ExperimentalForeignApi::class)
class ScopedUrlRegistryTest {

    @Test
    fun resolve_returns_the_same_url_instance_that_was_registered() {
        val registry = ScopedUrlRegistry()
        val url = NSURL.fileURLWithPath("/tmp/foldio-registry-identity.bin")

        val token = registry.register(url)

        // assertSame, not assertEquals: NSURL equality is by path, so an
        // equals-based assertion would pass even for a scope-less rebuild.
        assertSame(url, registry.resolve(token))
    }

    @Test
    fun token_is_not_the_path_so_scope_cannot_be_laundered_through_a_string() {
        val registry = ScopedUrlRegistry()
        val path = "/tmp/foldio-registry-token.bin"
        val url = NSURL.fileURLWithPath(path)

        val token = registry.register(url)

        assertNotEquals(path, token)
        // The path must not be usable as a lookup key — that is the exact
        // mistake the registry exists to prevent.
        assertNull(registry.resolve(path))
    }

    @Test
    fun each_registration_gets_a_distinct_token() {
        val registry = ScopedUrlRegistry()
        val a = registry.register(NSURL.fileURLWithPath("/tmp/foldio-a.bin"))
        val b = registry.register(NSURL.fileURLWithPath("/tmp/foldio-b.bin"))

        assertNotEquals(a, b)
    }

    @Test
    fun resolve_does_not_consume_the_entry() {
        // The name-collision dialog re-runs performUpload with the SAME
        // PickedFile for Keep both / Replace, and quota recovery retries the
        // same attempt. Consume-on-read would break both.
        val registry = ScopedUrlRegistry()
        val url = NSURL.fileURLWithPath("/tmp/foldio-repeat.bin")
        val token = registry.register(url)

        assertSame(url, registry.resolve(token))
        assertSame(url, registry.resolve(token))
        assertSame(url, registry.resolve(token))
    }

    @Test
    fun unknown_token_resolves_to_null() {
        val registry = ScopedUrlRegistry()

        assertNull(registry.resolve("foldio-picked-url:does-not-exist"))
    }

    @Test
    fun a_token_survives_an_unbounded_number_of_later_registrations() {
        // The registry must NOT evict by count. Eviction is oldest-first, so a
        // cap of N is defeated by N+1 further picks — and the evicted token is
        // typically the one whose collision dialog is still open, turning the
        // user's Keep-both/Replace choice into a generic upload failure. There
        // is no count at which that stops being reachable, so there is no count.
        val registry = ScopedUrlRegistry()
        val first = registry.register(NSURL.fileURLWithPath("/tmp/foldio-first.bin"))

        // Far more than any plausible cap, incl. several full 50-file batches.
        repeat(MAX_BATCH_FILES * 20) { i ->
            registry.register(NSURL.fileURLWithPath("/tmp/foldio-later-$i.bin"))
        }

        assertNotNull(
            registry.resolve(first),
            "the oldest pick must still resolve — its collision dialog may still be open",
        )
        assertEquals(MAX_BATCH_FILES * 20 + 1, registry.size())
    }

    @Test
    fun a_full_max_batch_pick_stays_wholly_resolvable() {
        val registry = ScopedUrlRegistry()
        val tokens = (0 until MAX_BATCH_FILES).map { i ->
            registry.register(NSURL.fileURLWithPath("/tmp/foldio-batch-$i.bin"))
        }

        assertTrue(tokens.all { registry.resolve(it) != null })
    }

    @Test
    fun clear_drops_every_entry() {
        val registry = ScopedUrlRegistry()
        val token = registry.register(NSURL.fileURLWithPath("/tmp/foldio-clear.bin"))

        registry.clear()

        assertNull(registry.resolve(token))
        assertEquals(0, registry.size())
    }

    @Test
    fun session_cleanup_drops_picks_so_they_do_not_outlive_logout() = runTest {
        // Registered URLs point into other apps' sandboxes; on a shared device
        // the next account must not inherit the previous user's picks.
        val registry = ScopedUrlRegistry()
        val token = registry.register(NSURL.fileURLWithPath("/tmp/foldio-logout.bin"))

        PickedUrlSessionCleanup(registry).onSessionCleared()

        assertNull(registry.resolve(token))
        assertEquals(0, registry.size())
    }
}
