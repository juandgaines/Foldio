package com.plcoding.foldio.filemanagement.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Pins the client-side `mimeType → FileKind` classifier that backs the local
 * (offline) file-type filter. The persisted `ItemEntity.kind` is derived from
 * this, so a regression here silently breaks cached-data filtering.
 */
class FileKindTest {

    @Test
    fun `editsByDefaultOnTap is true for text and office docs but not pdf or media`() {
        // Issue 4 — tap-open policy: text/office documents open editable; media,
        // archives, unknown — and PDFs — open read-only (view). Firing ACTION_EDIT
        // at an image produced "Editing is not supported"; at a PDF it would
        // dead-end on "no app to edit" (most PDF apps are viewers only).
        assertTrue(FileKind.editsByDefaultOnTap("text/plain"))
        assertTrue(FileKind.editsByDefaultOnTap("application/msword"))
        assertTrue(
            FileKind.editsByDefaultOnTap(
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            ),
        )

        // PDF is a DOCUMENT but views on tap (explicit Edit still forces editor).
        assertFalse(FileKind.editsByDefaultOnTap("application/pdf"))
        assertFalse(FileKind.editsByDefaultOnTap("APPLICATION/PDF"))

        assertFalse(FileKind.editsByDefaultOnTap("image/jpeg"))
        assertFalse(FileKind.editsByDefaultOnTap("video/mp4"))
        assertFalse(FileKind.editsByDefaultOnTap("audio/mpeg"))
        assertFalse(FileKind.editsByDefaultOnTap("application/zip"))
        assertFalse(FileKind.editsByDefaultOnTap("application/octet-stream"))
        assertFalse(FileKind.editsByDefaultOnTap(null))
    }

    @Test
    fun `image mime types map to IMAGE`() {
        assertEquals(FileKind.IMAGE, FileKind.fromMimeType("image/png"))
        assertEquals(FileKind.IMAGE, FileKind.fromMimeType("image/jpeg"))
        assertEquals(FileKind.IMAGE, FileKind.fromMimeType("IMAGE/WEBP"))
    }

    @Test
    fun `video and audio prefixes map to VIDEO and AUDIO`() {
        assertEquals(FileKind.VIDEO, FileKind.fromMimeType("video/mp4"))
        assertEquals(FileKind.AUDIO, FileKind.fromMimeType("audio/mpeg"))
    }

    @Test
    fun `document mime types map to DOCUMENT`() {
        assertEquals(FileKind.DOCUMENT, FileKind.fromMimeType("application/pdf"))
        assertEquals(FileKind.DOCUMENT, FileKind.fromMimeType("text/plain"))
        assertEquals(FileKind.DOCUMENT, FileKind.fromMimeType("application/msword"))
        assertEquals(
            FileKind.DOCUMENT,
            FileKind.fromMimeType(
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            ),
        )
        assertEquals(
            FileKind.DOCUMENT,
            FileKind.fromMimeType(
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            ),
        )
    }

    @Test
    fun `archive mime types map to ARCHIVE`() {
        assertEquals(FileKind.ARCHIVE, FileKind.fromMimeType("application/zip"))
        assertEquals(FileKind.ARCHIVE, FileKind.fromMimeType("application/x-7z-compressed"))
        assertEquals(FileKind.ARCHIVE, FileKind.fromMimeType("application/vnd.rar"))
    }

    @Test
    fun `null blank and unknown mime types fall back to OTHER`() {
        assertEquals(FileKind.OTHER, FileKind.fromMimeType(null))
        assertEquals(FileKind.OTHER, FileKind.fromMimeType(""))
        assertEquals(FileKind.OTHER, FileKind.fromMimeType("   "))
        assertEquals(FileKind.OTHER, FileKind.fromMimeType("application/octet-stream"))
    }
}
