package com.plcoding.foldio.filemanagement.presentation.browser

import kotlin.test.Test
import kotlin.test.assertEquals

class NameCollisionTest {

    @Test
    fun `returns desired unchanged when no collision`() {
        assertEquals("report.pdf", nextAvailableName("report.pdf", emptySet()))
        assertEquals("report.pdf", nextAvailableName("report.pdf", setOf("other.pdf")))
    }

    @Test
    fun `appends 1 before the extension on first collision`() {
        assertEquals(
            "report (1).pdf",
            nextAvailableName("report.pdf", setOf("report.pdf")),
        )
    }

    @Test
    fun `skips already-taken suffixes`() {
        assertEquals(
            "report (3).pdf",
            nextAvailableName(
                "report.pdf",
                setOf("report.pdf", "report (1).pdf", "report (2).pdf"),
            ),
        )
    }

    @Test
    fun `handles names with no extension`() {
        assertEquals("README (1)", nextAvailableName("README", setOf("README")))
    }

    @Test
    fun `treats a leading-dot name as all-base`() {
        assertEquals(".gitignore (1)", nextAvailableName(".gitignore", setOf(".gitignore")))
    }

    @Test
    fun `uses only the final extension segment`() {
        assertEquals(
            "archive.tar (1).gz",
            nextAvailableName("archive.tar.gz", setOf("archive.tar.gz")),
        )
    }
}
