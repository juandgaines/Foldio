package com.plcoding.foldio.upload.data

import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.core.presentation.filepicker.PickedFile
import com.plcoding.foldio.core.presentation.filepicker.ScopedUrlRegistry
import com.plcoding.foldio.upload.domain.SourceFile
import com.plcoding.foldio.upload.domain.UploadError
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import platform.Foundation.NSData
import platform.Foundation.NSFileCoordinatorReadingForUploading
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.Foundation.create
import platform.Foundation.writeToFile
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * Regression coverage for the Files-app import failure ("Could not read the
 * selected file").
 *
 * The bug: the picker stored `url.path` and the factory rebuilt
 * `NSURL.fileURLWithPath(path)`. Security scope is state on the URL *object*
 * — "Security-scoped URLs have state that round tripping via a string does
 * not preserve" (Apple DTS, forum 685599) — so the rebuilt URL had none,
 * `startAccessingSecurityScopedResource()` returned `false`, its result was
 * never checked, and the read failed. The read was also uncoordinated, so
 * non-iCloud provider placeholders were never materialised.
 *
 * [path_reference_is_rejected_since_a_path_cannot_carry_security_scope] is the
 * test that fails against the old implementation: it feeds the factory a bare
 * path, which the old factory happily opened — the very code path that is
 * broken for every out-of-sandbox pick.
 *
 * The real `NSFileCoordinator` needs `filecoordinationd`, which this bare
 * `test.kexe` host cannot reach ("Couldn't communicate with a helper
 * application"), so coordination is asserted through the [CoordinatedRead]
 * seam and verified for real by the on-device manual test.
 */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
class IosSourceFileFactoryTest {

    private object ImmediateDispatchers : DispatcherProvider {
        override val main get() = Dispatchers.Unconfined
        override val io get() = Dispatchers.Unconfined
        override val default get() = Dispatchers.Unconfined
    }

    /** Invokes the accessor with [handBack] (defaults to the original URL). */
    private class RecordingCoordinator(
        private val handBack: NSURL? = null,
        private val failWith: String? = null,
    ) : CoordinatedRead {
        var callCount = 0
            private set
        var lastUrl: NSURL? = null
            private set
        var lastOptions: ULong? = null
            private set

        override fun invoke(url: NSURL, options: ULong, accessor: (NSURL?) -> Unit): String? {
            callCount++
            lastUrl = url
            lastOptions = options
            if (failWith != null) return failWith
            accessor(handBack ?: url)
            return null
        }
    }

    private fun writeTempFile(name: String, bytes: ByteArray): NSURL {
        val path = NSTemporaryDirectory() + name
        val data = bytes.usePinned { pinned ->
            NSData.create(bytes = pinned.addressOf(0), length = bytes.size.convert())
        }
        assertTrue(data.writeToFile(path, atomically = true), "temp fixture write failed")
        return NSURL.fileURLWithPath(path)
    }

    private fun picked(reference: String, size: Long, name: String = "clip.mov") = PickedFile(
        reference = reference,
        mimeType = "video/quicktime",
        plaintextSize = size,
        displayName = name,
    )

    private fun factory(
        registry: ScopedUrlRegistry,
        coordinator: CoordinatedRead = RecordingCoordinator(),
        startAccess: (NSURL) -> Boolean = { true },
        stopAccess: (NSURL) -> Unit = {},
    ) = IosSourceFileFactory(
        dispatchers = ImmediateDispatchers,
        registry = registry,
        startAccess = startAccess,
        stopAccess = stopAccess,
        coordinateRead = coordinator,
    )

    // ----- The regression ----------------------------------------------------

    @Test
    fun path_reference_is_rejected_since_a_path_cannot_carry_security_scope() = runTest {
        // Pre-fix this returned Success: the factory rebuilt an NSURL from the
        // path and opened it. That "worked" only for in-sandbox files and is
        // exactly why Camera exports from Files failed. A path is no longer a
        // valid reference at all.
        val registry = ScopedUrlRegistry()
        val bytes = Random(7).nextBytes(2048)
        val url = writeTempFile("foldio-path-ref-${Random.nextLong()}.bin", bytes)

        val result = factory(registry)
            .create(picked(reference = url.path!!, size = bytes.size.toLong()))

        val failure = assertIs<Result.Failure<UploadError.SourceUnreadable>>(result)
        assertEquals("picked URL is no longer registered", failure.error.detail)
    }

    @Test
    fun registered_token_opens_the_registered_url_object_and_reads_back_every_byte() = runTest {
        val registry = ScopedUrlRegistry()
        val bytes = Random(11).nextBytes(5000)
        val url = writeTempFile("foldio-token-ref-${Random.nextLong()}.bin", bytes)
        val coordinator = RecordingCoordinator()

        val result = factory(registry, coordinator)
            .create(picked(reference = registry.register(url), size = bytes.size.toLong()))

        val source = assertIs<Result.Success<SourceFile>>(result)
        try {
            // The coordinated read ran against the very object the picker gave
            // us — not a reconstruction.
            assertSame(url, coordinator.lastUrl)
            assertEquals(bytes.size.toLong(), source.data.length)
            assertContentEquals(bytes, source.data.readChunk(0, bytes.size))
        } finally {
            source.data.close()
        }
    }

    // ----- Coordination contract ---------------------------------------------

    @Test
    fun read_is_coordinated_with_the_for_uploading_option() = runTest {
        // .forUploading is what triggers startProvidingItem for EVERY provider
        // (Dropbox / Drive, not just iCloud) and what snapshots the bytes so
        // chunk 40 cannot come from a different version than chunk 1.
        val registry = ScopedUrlRegistry()
        val url = writeTempFile("foldio-opts-${Random.nextLong()}.bin", Random(3).nextBytes(16))
        val coordinator = RecordingCoordinator()

        factory(registry, coordinator).create(picked(reference = registry.register(url), size = 16))

        assertEquals(1, coordinator.callCount)
        assertEquals(NSFileCoordinatorReadingForUploading, coordinator.lastOptions)
    }

    @Test
    fun descriptor_is_opened_against_the_snapshot_url_the_accessor_hands_back() = runTest {
        // .forUploading may relocate the file to a snapshot; reading the
        // original URL instead would defeat the snapshot entirely.
        val registry = ScopedUrlRegistry()
        val originalBytes = Random(23).nextBytes(32)
        val snapshotBytes = Random(29).nextBytes(32)
        val original = writeTempFile("foldio-original-${Random.nextLong()}.bin", originalBytes)
        val snapshot = writeTempFile("foldio-snapshot-${Random.nextLong()}.bin", snapshotBytes)

        val result = factory(registry, RecordingCoordinator(handBack = snapshot))
            .create(picked(reference = registry.register(original), size = 32))

        val source = assertIs<Result.Success<SourceFile>>(result)
        try {
            assertContentEquals(snapshotBytes, source.data.readChunk(0, 32))
        } finally {
            source.data.close()
        }
    }

    @Test
    fun coordinator_failure_surfaces_as_typed_source_unreadable() = runTest {
        val registry = ScopedUrlRegistry()
        val url = writeTempFile("foldio-coord-fail-${Random.nextLong()}.bin", Random(31).nextBytes(8))
        val coordinator = RecordingCoordinator(failWith = "The file is not downloaded.")

        val result = factory(registry, coordinator)
            .create(picked(reference = registry.register(url), size = 8))

        val failure = assertIs<Result.Failure<UploadError.SourceUnreadable>>(result)
        assertEquals(
            "scopeGranted=true; The file is not downloaded.",
            failure.error.detail,
        )
    }

    // ----- Security-scope lease discipline -----------------------------------

    @Test
    fun granted_lease_is_released_once_the_descriptor_is_open() = runTest {
        // The lease must not outlive create(): a 50-file batch opens every
        // source up-front, and the system caps concurrent scoped URLs.
        val registry = ScopedUrlRegistry()
        val url = writeTempFile("foldio-lease-${Random.nextLong()}.bin", Random(37).nextBytes(8))
        val stopped = mutableListOf<NSURL>()

        val result = factory(
            registry,
            startAccess = { true },
            stopAccess = { stopped += it },
        ).create(picked(reference = registry.register(url), size = 8))

        assertIs<Result.Success<SourceFile>>(result).data.close()
        assertEquals(listOf(url), stopped)
    }

    @Test
    fun ungranted_lease_is_never_stopped_but_the_open_still_proceeds() = runTest {
        // startAccessingSecurityScopedResource() returns false for URLs that
        // are not security-scoped at all — e.g. re-picking a Foldio export from
        // "On My iPhone". Hard-failing on that return would break a perfectly
        // readable case, and an unbalanced stop is itself a bug. The
        // coordinated open is the source of truth, not the lease result.
        val registry = ScopedUrlRegistry()
        val bytes = Random(41).nextBytes(64)
        val url = writeTempFile("foldio-nolease-${Random.nextLong()}.bin", bytes)
        val stopped = mutableListOf<NSURL>()

        val result = factory(
            registry,
            startAccess = { false },
            stopAccess = { stopped += it },
        ).create(picked(reference = registry.register(url), size = 64))

        val source = assertIs<Result.Success<SourceFile>>(result)
        try {
            assertContentEquals(bytes, source.data.readChunk(0, 64))
        } finally {
            source.data.close()
        }
        assertTrue(stopped.isEmpty(), "stopAccessing must not be called without a granted lease")
    }

    @Test
    fun lease_is_released_even_when_the_open_fails() = runTest {
        val registry = ScopedUrlRegistry()
        val absent = NSURL.fileURLWithPath(NSTemporaryDirectory() + "gone-${Random.nextLong()}.bin")
        val stopped = mutableListOf<NSURL>()

        val result = factory(
            registry,
            startAccess = { true },
            stopAccess = { stopped += it },
        ).create(picked(reference = registry.register(absent), size = 8))

        assertIs<Result.Failure<UploadError.SourceUnreadable>>(result)
        assertEquals(listOf(absent), stopped)
    }

    // ----- Typed failures ----------------------------------------------------

    @Test
    fun unregistered_token_fails_with_a_typed_source_unreadable() = runTest {
        val result = factory(ScopedUrlRegistry())
            .create(picked(reference = "foldio-picked-url:404", size = 1))

        val failure = assertIs<Result.Failure<UploadError.SourceUnreadable>>(result)
        assertEquals("picked URL is no longer registered", failure.error.detail)
    }

    @Test
    fun blank_reference_fails_with_a_typed_source_unreadable() = runTest {
        val result = factory(ScopedUrlRegistry()).create(picked(reference = "", size = 1))

        val failure = assertIs<Result.Failure<UploadError.SourceUnreadable>>(result)
        assertEquals("empty reference", failure.error.detail)
    }

    @Test
    fun missing_file_surfaces_the_real_ns_error_and_the_scope_outcome() = runTest {
        // The old code passed `null` as the NSError** to
        // fileHandleForReadingFromURL, so permission-denied and no-such-file
        // were indistinguishable. Both facts must now reach the detail.
        val registry = ScopedUrlRegistry()
        val absent = NSURL.fileURLWithPath(
            NSTemporaryDirectory() + "foldio-absent-${Random.nextLong()}.bin",
        )

        val result = factory(registry, startAccess = { false })
            .create(picked(reference = registry.register(absent), size = 10))

        val failure = assertIs<Result.Failure<UploadError.SourceUnreadable>>(result)
        val detail = failure.error.detail
        assertTrue(detail != null && detail.startsWith("scopeGranted=false; "), "was: $detail")
        // A real localizedDescription, not a hardcoded string.
        assertTrue(
            detail.removePrefix("scopeGranted=false; ").length > 10,
            "no NSError text in: $detail",
        )
        assertNull(failure.error.cause)
    }

    @Test
    fun same_token_can_be_opened_twice_for_the_keep_both_retry_path() = runTest {
        // onKeepBothCollision / onReplaceCollision re-run performUpload with
        // the same PickedFile, so create() must be repeatable.
        val registry = ScopedUrlRegistry()
        val bytes = Random(19).nextBytes(128)
        val url = writeTempFile("foldio-twice-${Random.nextLong()}.bin", bytes)
        val token = registry.register(url)
        val subject = factory(registry)

        assertIs<Result.Success<SourceFile>>(
            subject.create(picked(reference = token, size = 128)),
        ).data.close()
        val second = assertIs<Result.Success<SourceFile>>(
            subject.create(picked(reference = token, size = 128)),
        )
        try {
            assertContentEquals(bytes, second.data.readChunk(0, 128))
        } finally {
            second.data.close()
        }
    }
}
