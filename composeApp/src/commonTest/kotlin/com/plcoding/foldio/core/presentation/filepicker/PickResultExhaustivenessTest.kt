package com.plcoding.foldio.core.presentation.filepicker

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * AC-R5-2d-004 — every variant of [PickResult] is exhaustively handled in
 * a `when` expression WITHOUT an `else` branch. If a future variant is
 * added without updating this `when`, the compiler emits an unreachable-
 * branch / exhaustiveness warning and this test fails to compile —
 * surfacing the regression before runtime.
 *
 * Also guards [MAX_BATCH_FILES] at 50 (AC-R5-2d-003) — any change must
 * land deliberately with a corresponding update to the picker actuals.
 */
class PickResultExhaustivenessTest {

    @Test
    fun `every PickResult variant is exhaustively handled in a when`() {
        val variants = listOf(
            PickResult.Picked(samplePickedFile),
            PickResult.PickedBatch(listOf(samplePickedFile, samplePickedFile)),
            PickResult.Cancelled,
            PickResult.Unreadable("io"),
            PickResult.BatchTooLarge(picked = 51, max = MAX_BATCH_FILES),
        )

        val tagged = variants.map { result ->
            // No `else` branch — compiler enforces exhaustiveness.
            when (result) {
                is PickResult.Picked -> "single"
                is PickResult.PickedBatch -> "batch:${result.files.size}"
                PickResult.Cancelled -> "cancelled"
                is PickResult.Unreadable -> "unreadable:${result.message}"
                is PickResult.BatchTooLarge -> "too-large:${result.picked}/${result.max}"
            }
        }

        assertEquals(
            listOf("single", "batch:2", "cancelled", "unreadable:io", "too-large:51/50"),
            tagged,
        )
    }

    @Test
    fun `MAX_BATCH_FILES is 50 per AC-R5-2d-003`() {
        assertEquals(50, MAX_BATCH_FILES)
    }

    private val samplePickedFile = PickedFile(
        reference = "content://x",
        mimeType = "text/plain",
        plaintextSize = 1L,
        displayName = "x.txt",
    )
}
