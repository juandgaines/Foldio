package com.plcoding.foldio.externaledit.fakes

import com.plcoding.foldio.externaledit.domain.ExternalEditor

/**
 * Test double for [ExternalEditor] (track D / ADR-020). Records every [edit]
 * call so a test can assert the VM launched the editor with the right
 * identifiers after the download-gating resolved. `edit` is a no-op beyond
 * recording — the SAF round-trip + version capture live in the Android actual
 * and are out of scope for the presentation-layer tests.
 */
class FakeExternalEditor : ExternalEditor {

    /** Args of every [edit] call, in order. */
    val edited = mutableListOf<EditCall>()

    /** If non-null, [edit] throws this instead of recording (failure-path test). */
    var editThrowable: Throwable? = null

    override suspend fun edit(
        fileId: String,
        versionId: String,
        displayName: String,
        mimeType: String,
        plaintextSize: Long,
    ) {
        editThrowable?.let { throw it }
        edited += EditCall(fileId, versionId, displayName, mimeType, plaintextSize)
    }

    data class EditCall(
        val fileId: String,
        val versionId: String,
        val displayName: String,
        val mimeType: String,
        val plaintextSize: Long,
    )
}
