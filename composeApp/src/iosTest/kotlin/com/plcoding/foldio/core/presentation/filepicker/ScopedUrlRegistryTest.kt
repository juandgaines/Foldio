package com.plcoding.foldio.core.presentation.filepicker

import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSURL
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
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
    fun registry_is_bounded_and_evicts_oldest_first() {
        val registry = ScopedUrlRegistry()
        val tokens = (0 until ScopedUrlRegistry.MAX_ENTRIES + 5).map { i ->
            registry.register(NSURL.fileURLWithPath("/tmp/foldio-bound-$i.bin"))
        }

        assertEquals(ScopedUrlRegistry.MAX_ENTRIES, registry.size())
        // The 5 oldest are gone...
        repeat(5) { i -> assertNull(registry.resolve(tokens[i])) }
        // ...and everything newer survived.
        assertTrue(tokens.drop(5).all { registry.resolve(it) != null })
    }

    @Test
    fun a_full_max_batch_pick_never_evicts_itself() {
        // MAX_ENTRIES is sized so a full 50-file batch stays resolvable while
        // the user works through per-file collision dialogs.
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
}
