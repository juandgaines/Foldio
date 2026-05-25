package com.plcoding.foldio.core.presentation.filepicker

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * Unit tests for [mapMultiPickToResult].
 *
 * The mapper is pure (generic over the URI handle type T) so tests use
 * `String` tokens — no Android `Uri`, no `ContentResolver`, no
 * Robolectric needed. The Android `actual` composable
 * (`rememberMultiFilePickerLauncher`) wraps this mapper with lambdas
 * that hit `ContentResolver` + `takePersistableUriPermission`; that
 * wiring is exercised by manual/instrumented tests, not here.
 *
 * Covers AC-R5-2d-009 / -010 / -011 / -012 / -020 sibling isolation,
 * and the feedback_saf_photo_picker_persistable_grants policy that a
 * failing persist grant on ONE URI must NOT abort the entire batch.
 */
class MultiUriBatchMapperTest {

    private fun fakePickedFile(id: String, size: Long = 1234L): PickedFile =
        PickedFile(
            reference = id,
            mimeType = "application/octet-stream",
            plaintextSize = size,
            displayName = "$id.bin",
        )

    @Test
    fun `three-file pick maps to PickedBatch with three resolved files in order`() {
        val grantedFor = mutableListOf<String>()
        val result = mapMultiPickToResult(
            uris = listOf("a", "b", "c"),
            takePersistGrant = { grantedFor += it },
            resolveMetadata = { uri -> fakePickedFile(uri, size = uri.length * 100L) },
        )
        val batch = assertIs<PickResult.PickedBatch>(result)
        assertEquals(3, batch.files.size)
        assertEquals(listOf("a", "b", "c"), batch.files.map { it.reference })
        assertEquals(listOf("a.bin", "b.bin", "c.bin"), batch.files.map { it.displayName })
        assertEquals(listOf("a", "b", "c"), grantedFor)
    }

    @Test
    fun `51-file pick returns BatchTooLarge and takes no persist grants`() {
        val grantedFor = mutableListOf<String>()
        val resolveCalls = mutableListOf<String>()
        val uris = (1..51).map { "uri-$it" }
        val result = mapMultiPickToResult(
            uris = uris,
            takePersistGrant = { grantedFor += it },
            resolveMetadata = { uri ->
                resolveCalls += uri
                fakePickedFile(uri)
            },
        )
        val tooLarge = assertIs<PickResult.BatchTooLarge>(result)
        assertEquals(51, tooLarge.picked)
        assertEquals(MAX_BATCH_FILES, tooLarge.max)
        assertEquals(50, tooLarge.max)
        // CRITICAL: no side-effects on over-cap pick — neither persist
        // grants nor metadata reads were attempted (AC-R5-2d-011).
        assertTrue(grantedFor.isEmpty(), "Expected no persist grants, got: $grantedFor")
        assertTrue(resolveCalls.isEmpty(), "Expected no metadata reads, got: $resolveCalls")
    }

    @Test
    fun `exactly MAX_BATCH_FILES pick is honoured - cap is exclusive`() {
        // ERR-001: cap is exclusive — 50 succeeds, 51 triggers BatchTooLarge.
        val uris = (1..MAX_BATCH_FILES).map { "uri-$it" }
        val result = mapMultiPickToResult(
            uris = uris,
            takePersistGrant = {},
            resolveMetadata = { fakePickedFile(it) },
        )
        val batch = assertIs<PickResult.PickedBatch>(result)
        assertEquals(MAX_BATCH_FILES, batch.files.size)
    }

    @Test
    fun `empty URI list collapses to Cancelled - not PickedBatch empty`() {
        // AC-R5-2d-012: empty result from OS picker means user dismissed.
        val result = mapMultiPickToResult(
            uris = emptyList<String>(),
            takePersistGrant = { fail("Should not be called for empty pick") },
            resolveMetadata = { fail("Should not be called for empty pick") },
        )
        assertEquals(PickResult.Cancelled, result)
    }

    @Test
    fun `one file failing metadata is skipped but other files survive the batch`() {
        // AC-R5-2d-020 sibling isolation: one bad apple does not abort
        // the whole batch.
        val result = mapMultiPickToResult(
            uris = listOf("good-1", "bad", "good-2"),
            takePersistGrant = {},
            resolveMetadata = { uri ->
                if (uri == "bad") error("simulated metadata read failure")
                else fakePickedFile(uri)
            },
        )
        val batch = assertIs<PickResult.PickedBatch>(result)
        assertEquals(2, batch.files.size)
        assertEquals(listOf("good-1", "good-2"), batch.files.map { it.reference })
    }

    @Test
    fun `one file returning null metadata is skipped but other files survive`() {
        // Per-URI metadata resolver can also signal failure via null
        // return (e.g. cursor.moveToFirst() == false). Same isolation
        // contract: null-returning files are dropped, others survive.
        val result = mapMultiPickToResult(
            uris = listOf("a", "missing", "b"),
            takePersistGrant = {},
            resolveMetadata = { uri ->
                if (uri == "missing") null else fakePickedFile(uri)
            },
        )
        val batch = assertIs<PickResult.PickedBatch>(result)
        assertEquals(2, batch.files.size)
        assertEquals(listOf("a", "b"), batch.files.map { it.reference })
    }

    @Test
    fun `file failing persist grant still appears in the batch when metadata succeeds`() {
        // feedback_saf_photo_picker_persistable_grants:
        // SecurityException from takePersistableUriPermission on Android
        // 13+ Photo Picker URIs must NOT remove the file from the batch.
        // Best-effort grant is independent of metadata resolution.
        val grantCalls = mutableListOf<String>()
        val result = mapMultiPickToResult(
            uris = listOf("photo-picker-uri", "saf-uri"),
            takePersistGrant = { uri ->
                grantCalls += uri
                if (uri == "photo-picker-uri") {
                    // Common-compatible analog of Android's SecurityException —
                    // the production wrapper catches Throwable in its
                    // runCatching block, so any exception type validates the
                    // sibling-isolation contract for the Photo Picker quirk.
                    throw IllegalStateException("No persistable permission grants found for UID")
                }
            },
            resolveMetadata = { fakePickedFile(it) },
        )
        val batch = assertIs<PickResult.PickedBatch>(result)
        assertEquals(2, batch.files.size, "Photo Picker file should still be in the batch")
        assertEquals(
            listOf("photo-picker-uri", "saf-uri"),
            batch.files.map { it.reference },
        )
        // Both grants were attempted — the failing one did not short-circuit
        // the loop before reaching the second URI.
        assertEquals(listOf("photo-picker-uri", "saf-uri"), grantCalls)
    }

    @Test
    fun `batch where every file fails metadata returns Unreadable not empty PickedBatch`() {
        // Degenerate case: the user picked N>0 files but none could be
        // read. Cancelled is reserved for "user dismissed"; Unreadable
        // is the right signal so the VM can surface an actionable
        // snackbar.
        val result = mapMultiPickToResult(
            uris = listOf("x", "y"),
            takePersistGrant = {},
            resolveMetadata = { null },
        )
        assertIs<PickResult.Unreadable>(result)
    }

    @Test
    fun `PickResult sealed when expression is exhaustive across all variants`() {
        // AC-R5-2d-004: the sealed interface remains exhaustively
        // matchable so future PickResult additions break the build at
        // every consumer, not just at the picker.
        val samples: List<PickResult> = listOf(
            PickResult.Picked(fakePickedFile("p")),
            PickResult.PickedBatch(listOf(fakePickedFile("b"))),
            PickResult.Cancelled,
            PickResult.Unreadable("nope"),
            PickResult.BatchTooLarge(picked = 51, max = MAX_BATCH_FILES),
        )
        samples.forEach { r ->
            val label: String = when (r) {
                is PickResult.Picked -> "picked"
                is PickResult.PickedBatch -> "batch"
                PickResult.Cancelled -> "cancelled"
                is PickResult.Unreadable -> "unreadable"
                is PickResult.BatchTooLarge -> "too-large"
            }
            assertTrue(label.isNotEmpty())
        }
    }
}
