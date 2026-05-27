package com.plcoding.foldio.externaledit.fakes

import com.plcoding.foldio.externaledit.domain.EditLaunchResult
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

    /** Result [edit] returns — override to exercise the NO_APP / FAILED branches (review S2). */
    var result: EditLaunchResult = EditLaunchResult.LAUNCHED

    /** If non-null, [edit] throws this instead of returning (failure-path test). */
    var editThrowable: Throwable? = null

    override suspend fun edit(
        fileId: String,
        versionId: String,
        displayName: String,
        mimeType: String,
        plaintextSize: Long,
    ): EditLaunchResult {
        editThrowable?.let { throw it }
        edited += EditCall(fileId, versionId, displayName, mimeType, plaintextSize)
        return result
    }

    data class EditCall(
        val fileId: String,
        val versionId: String,
        val displayName: String,
        val mimeType: String,
        val plaintextSize: Long,
    )
}
