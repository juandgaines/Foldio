package com.plcoding.foldio.filemanagement.domain.clipboard

import com.plcoding.foldio.filemanagement.domain.FileType
import com.plcoding.foldio.filemanagement.presentation.browser.ClipboardItem
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * Issue #194 (scope correction) — pins the app-global [CopyClipboard]
 * contract: stage replaces, clear empties, and reads are coalesced through
 * the StateFlow. Construction-time the clipboard is empty; staging exposes
 * the entry; clear drops it.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class CopyClipboardTest {

    private fun sampleClipboardItem(
        id: String = "item-1",
        name: String = "contract.pdf",
        kind: FileType = FileType.REGULAR,
    ) = ClipboardItem(fileId = id, displayName = name, kind = kind)

    @Test
    fun `new clipboard is empty`() = runTest {
        val clipboard = InMemoryCopyClipboard()
        assertNull(clipboard.clipboard.value)
    }

    @Test
    fun `stage exposes the entry through the StateFlow`() = runTest {
        val clipboard = InMemoryCopyClipboard()
        val entry = sampleClipboardItem(id = "src-1", name = "report.docx")

        clipboard.stage(entry)

        assertEquals(entry, clipboard.clipboard.value)
    }

    @Test
    fun `stage replaces a previously staged entry`() = runTest {
        val clipboard = InMemoryCopyClipboard()
        clipboard.stage(sampleClipboardItem(id = "src-1", name = "first.pdf"))
        val replacement = sampleClipboardItem(id = "src-2", name = "second.pdf")

        clipboard.stage(replacement)

        assertEquals(replacement, clipboard.clipboard.value)
    }

    @Test
    fun `clear drops the staged entry back to null`() = runTest {
        val clipboard = InMemoryCopyClipboard()
        clipboard.stage(sampleClipboardItem())
        assertEquals("item-1", clipboard.clipboard.value?.fileId)

        clipboard.clear()

        assertNull(clipboard.clipboard.value)
    }

    @Test
    fun `folder staging preserves the FOLDER kind`() = runTest {
        val clipboard = InMemoryCopyClipboard()
        val folder = sampleClipboardItem(id = "f-1", name = "Documents", kind = FileType.FOLDER)

        clipboard.stage(folder)

        assertEquals(FileType.FOLDER, clipboard.clipboard.value?.kind)
    }
}
