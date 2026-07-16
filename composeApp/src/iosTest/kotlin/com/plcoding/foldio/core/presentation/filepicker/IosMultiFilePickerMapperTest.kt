package com.plcoding.foldio.core.presentation.filepicker

import platform.Foundation.NSFileSize
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * iOS-side coverage for the R5.2d multi-file picker mapping seams
 * (AC-R5-2d-013..017). Two layers under test:
 *
 *  1. [resolvePickedFileFromUrl] — the iosMain pure function that owns
 *     security-scoped resource discipline per URL. Tests assert start/stop
 *     pairing across success + failure paths.
 *  2. [mapMultiPickToResult] (commonMain) — composed with the iOS-side
 *     resolver in the production path. We exercise the composition here so
 *     the tests catch the over-cap and "metadata-fails-mid-list" contracts
 *     against the real seam the production delegate uses.
 *
 * We do NOT fake `UIDocumentPickerViewController` itself — the production
 * delegate's `documentPicker(_:didPickDocumentsAtURLs:)` is a 4-line
 * adapter into the shared mapper, so unit-testing it would only verify
 * the Kotlin/Native interop, not the picker contract. The lambda seams
 * exposed by [resolvePickedFileFromUrl] + [mapMultiPickToResult] are the
 * load-bearing surfaces.
 */
class IosMultiFilePickerMapperTest {

    /**
     * Stand-in for `NSURL` in unit tests. Carries the metadata the production
     * `NSURL.path` / `NSURL.lastPathComponent` accessors would return on a
     * real picker callback, plus a synthetic "is iCloud not-downloaded"
     * failure marker we use to simulate `attributesOfItemAtPath` returning
     * null mid-list.
     */
    private data class FakeUrl(
        val path: String,
        val displayName: String,
        val size: Long,
        val attrsResolvable: Boolean = true,
    )

    /**
     * Records start / stop calls per URL so tests can assert lease balance
     * (every started resource is stopped) and that NOTHING was started for
     * paths that short-circuit (the over-cap path, in particular).
     */
    private class ScopeRecorder {
        private val starts = mutableListOf<FakeUrl>()
        private val stops = mutableListOf<FakeUrl>()

        fun start(url: FakeUrl): Boolean {
            starts += url
            return true
        }

        fun stop(url: FakeUrl) {
            stops += url
        }

        val startCount: Int get() = starts.size
        val stopCount: Int get() = stops.size
        fun startedUrls(): List<FakeUrl> = starts.toList()
        fun stoppedUrls(): List<FakeUrl> = stops.toList()
    }

    private fun mapForFakes(
        urls: List<FakeUrl>,
        recorder: ScopeRecorder,
    ): PickResult {
        return mapMultiPickToResult(
            uris = urls,
            takePersistGrant = { /* no iOS analog */ },
            resolveMetadata = { url ->
                resolvePickedFileFromUrl(
                    url = url,
                    startAccess = recorder::start,
                    stopAccess = recorder::stop,
                    resolvePath = { it.path },
                    resolveAttrs = { _ ->
                        if (url.attrsResolvable) mapOf<Any?, Any?>(NSFileSize to url.size) else null
                    },
                    resolveDisplayName = { it.displayName },
                    resolveMime = { ext -> if (ext == "pdf") "application/pdf" else null },
                    makeReference = { it.path },
                )
            },
        )
    }

    // ----- Happy path -------------------------------------------------------

    @Test
    fun three_urls_produce_picked_batch_of_size_three_with_paired_scopes() {
        // AC-R5-2d-013 / -014: multi-pick of N URLs returns a PickedBatch of N.
        // Scope recorder asserts every start is balanced by a stop (no leak).
        val urls = listOf(
            FakeUrl(path = "/private/var/mobile/file1.pdf", displayName = "file1.pdf", size = 100),
            FakeUrl(path = "/private/var/mobile/file2.pdf", displayName = "file2.pdf", size = 200),
            FakeUrl(path = "/private/var/mobile/file3.pdf", displayName = "file3.pdf", size = 300),
        )
        val recorder = ScopeRecorder()

        val result = mapForFakes(urls, recorder)

        val batch = assertIs<PickResult.PickedBatch>(result)
        assertEquals(3, batch.files.size)
        assertEquals(
            listOf("file1.pdf", "file2.pdf", "file3.pdf"),
            batch.files.map { it.displayName },
        )
        assertEquals(listOf(100L, 200L, 300L), batch.files.map { it.plaintextSize })
        assertTrue(batch.files.all { it.mimeType == "application/pdf" })
        // Scope discipline: 3 starts, 3 stops, same URL set.
        assertEquals(3, recorder.startCount)
        assertEquals(3, recorder.stopCount)
        assertEquals(recorder.startedUrls(), recorder.stoppedUrls())
    }

    // ----- Over-cap path (AC-R5-2d-016) ------------------------------------

    @Test
    fun fifty_one_urls_returns_batch_too_large_without_starting_any_scoped_resource() {
        // AC-R5-2d-016: when urls.size > MAX_BATCH_FILES the mapper must
        // short-circuit BEFORE leasing any security-scoped resource. The
        // ScopeRecorder must record zero starts. This is the explicit
        // anti-leak invariant called out in the task scope.
        val urls = List(MAX_BATCH_FILES + 1) { i ->
            FakeUrl(path = "/var/mobile/over-cap-$i.bin", displayName = "over-cap-$i.bin", size = 1L)
        }
        val recorder = ScopeRecorder()

        val result = mapForFakes(urls, recorder)

        val tooLarge = assertIs<PickResult.BatchTooLarge>(result)
        assertEquals(MAX_BATCH_FILES + 1, tooLarge.picked)
        assertEquals(MAX_BATCH_FILES, tooLarge.max)
        // The anti-leak invariant.
        assertEquals(0, recorder.startCount, "Over-cap pick must not lease any scoped resource")
        assertEquals(0, recorder.stopCount)
    }

    @Test
    fun exactly_max_batch_files_succeeds_and_leases_each() {
        // ERR-001 boundary: 50 picks succeeds; 51 triggers BatchTooLarge.
        // 50 must lease all 50 resources and release all 50 (no leak).
        val urls = List(MAX_BATCH_FILES) { i ->
            FakeUrl(path = "/var/mobile/cap-$i.bin", displayName = "cap-$i.bin", size = i.toLong())
        }
        val recorder = ScopeRecorder()

        val result = mapForFakes(urls, recorder)

        val batch = assertIs<PickResult.PickedBatch>(result)
        assertEquals(MAX_BATCH_FILES, batch.files.size)
        assertEquals(MAX_BATCH_FILES, recorder.startCount)
        assertEquals(MAX_BATCH_FILES, recorder.stopCount)
    }

    // ----- Per-URL metadata failure mid-list (AC-R5-2d-015) ----------------

    @Test
    fun metadata_failure_mid_list_skips_only_failed_url_and_releases_its_scope() {
        // AC-R5-2d-015 last sentence: a single file failing to resolve
        // metadata does NOT abort the batch — the failing file is skipped
        // and siblings continue. Critically the failing file's scoped
        // resource MUST be released (try/finally in resolvePickedFileFromUrl).
        val good1 = FakeUrl(path = "/p/good1.pdf", displayName = "good1.pdf", size = 100)
        val bad = FakeUrl(
            path = "/p/icloud-not-downloaded.pdf",
            displayName = "icloud-not-downloaded.pdf",
            size = 200,
            attrsResolvable = false, // simulates attributesOfItemAtPath returning null
        )
        val good2 = FakeUrl(path = "/p/good2.pdf", displayName = "good2.pdf", size = 300)
        val urls = listOf(good1, bad, good2)
        val recorder = ScopeRecorder()

        val result = mapForFakes(urls, recorder)

        val batch = assertIs<PickResult.PickedBatch>(result)
        // N - 1 surviving entries, in pick order; the bad URL is dropped.
        assertEquals(2, batch.files.size)
        assertEquals(
            listOf("good1.pdf", "good2.pdf"),
            batch.files.map { it.displayName },
        )
        // All 3 URLs had their scope started (one start per URL) AND all 3
        // had their scope stopped — including the failed-metadata one. This
        // is the load-bearing assertion: failed metadata in the middle of
        // the batch must NOT leak the lease for that URL.
        assertEquals(3, recorder.startCount)
        assertEquals(3, recorder.stopCount)
        assertTrue(
            recorder.stoppedUrls().contains(bad),
            "Failed-metadata URL's scoped resource must be released",
        )
    }

    // ----- Empty pick (AC-R5-2d-017) ---------------------------------------

    @Test
    fun empty_url_list_returns_cancelled_not_picked_batch_of_empty() {
        // AC-R5-2d-017: zero URLs from the picker is user cancellation, not
        // PickedBatch(emptyList()). The shared mapper enforces this; we
        // verify the composition preserves it.
        val recorder = ScopeRecorder()

        val result = mapForFakes(emptyList(), recorder)

        assertIs<PickResult.Cancelled>(result)
        assertEquals(0, recorder.startCount)
        assertEquals(0, recorder.stopCount)
    }

    // ----- Scoped-resource not-leasable path -------------------------------

    @Test
    fun start_returning_false_skips_url_and_does_not_call_stop() {
        // resolvePickedFileFromUrl contract: if startAccess returns false
        // (system denied the lease), the URL is skipped (returns null to
        // caller) AND stopAccess is NOT called (nothing to release). The
        // batch continues with the next URL.
        val deniedUrl = FakeUrl(path = "/p/denied.bin", displayName = "denied.bin", size = 1)
        val grantedUrl = FakeUrl(path = "/p/granted.bin", displayName = "granted.bin", size = 2)

        val startedUrls = mutableListOf<FakeUrl>()
        val stoppedUrls = mutableListOf<FakeUrl>()

        val result = mapMultiPickToResult(
            uris = listOf(deniedUrl, grantedUrl),
            takePersistGrant = { /* no-op */ },
            resolveMetadata = { url ->
                resolvePickedFileFromUrl(
                    url = url,
                    startAccess = {
                        startedUrls += it
                        it != deniedUrl // deny lease for the first URL
                    },
                    stopAccess = { stoppedUrls += it },
                    resolvePath = { it.path },
                    resolveAttrs = { _ -> mapOf<Any?, Any?>(NSFileSize to url.size) },
                    resolveDisplayName = { it.displayName },
                    resolveMime = { _ -> null },
                    makeReference = { it.path },
                )
            },
        )

        val batch = assertIs<PickResult.PickedBatch>(result)
        assertEquals(1, batch.files.size)
        assertEquals("granted.bin", batch.files[0].displayName)
        // Both URLs got a start attempt; only the granted URL had its scope stopped.
        assertEquals(listOf(deniedUrl, grantedUrl), startedUrls)
        assertEquals(listOf(grantedUrl), stoppedUrls)
    }
}
