package com.plcoding.foldio.externaledit.fakes

import com.plcoding.foldio.externaledit.domain.DownloadLaunchResult
import com.plcoding.foldio.externaledit.domain.EditLaunchResult
import com.plcoding.foldio.externaledit.domain.ExternalEditor
import com.plcoding.foldio.externaledit.domain.ViewLaunchResult

/**
 * Test double for [ExternalEditor] (track D / ADR-020 + W5' preview pivot).
 * Records every [edit] / [view] / [download] call so a test can assert the VM
 * launched the right action with the right identifiers after the
 * download-gating resolved. The launches are no-ops beyond recording — the SAF
 * round-trip + version capture live in the Android actual and are out of scope
 * for the presentation-layer tests.
 */
class FakeExternalEditor : ExternalEditor {

    /** Args of every [edit] call, in order. */
    val edited = mutableListOf<EditCall>()

    /** Args of every [view] call, in order. */
    val viewed = mutableListOf<ViewCall>()

    /** Args of every [download] call, in order. */
    val downloaded = mutableListOf<DownloadCall>()

    /** Result [edit] returns — override to exercise the NO_APP / FAILED branches (review S2). */
    var result: EditLaunchResult = EditLaunchResult.LAUNCHED

    /** Result [view] returns — override to exercise the NO_APP / FAILED branches. */
    var viewResult: ViewLaunchResult = ViewLaunchResult.LAUNCHED

    /** Result [download] returns — override to exercise the CANCELLED / FAILED branches. */
    var downloadResult: DownloadLaunchResult = DownloadLaunchResult.LAUNCHED

    /** If non-null, [edit] throws this instead of returning (failure-path test). */
    var editThrowable: Throwable? = null

    /** If non-null, [view] throws this instead of returning. */
    var viewThrowable: Throwable? = null

    /** If non-null, [download] throws this instead of returning. */
    var downloadThrowable: Throwable? = null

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

    override suspend fun view(
        fileId: String,
        versionId: String,
        displayName: String,
        mimeType: String,
        plaintextSize: Long,
    ): ViewLaunchResult {
        viewThrowable?.let { throw it }
        viewed += ViewCall(fileId, versionId, displayName, mimeType, plaintextSize)
        return viewResult
    }

    override suspend fun download(
        fileId: String,
        versionId: String,
        displayName: String,
        mimeType: String,
        plaintextSize: Long,
    ): DownloadLaunchResult {
        downloadThrowable?.let { throw it }
        downloaded += DownloadCall(fileId, versionId, displayName, mimeType, plaintextSize)
        return downloadResult
    }

    data class EditCall(
        val fileId: String,
        val versionId: String,
        val displayName: String,
        val mimeType: String,
        val plaintextSize: Long,
    )

    data class ViewCall(
        val fileId: String,
        val versionId: String,
        val displayName: String,
        val mimeType: String,
        val plaintextSize: Long,
    )

    data class DownloadCall(
        val fileId: String,
        val versionId: String,
        val displayName: String,
        val mimeType: String,
        val plaintextSize: Long,
    )
}
