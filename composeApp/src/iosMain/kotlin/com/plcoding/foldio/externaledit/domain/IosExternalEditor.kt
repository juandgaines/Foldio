package com.plcoding.foldio.externaledit.domain

import com.plcoding.foldio.core.logging.FoldioLogger

/**
 * iOS no-op impl. External editing is Android-only in v1 (ADR-020
 * Consequences — iOS would need a File Provider extension, tracked as future
 * work). This exists so commonMain consumers can inject [ExternalEditor] on the
 * iOS target; [edit] logs and returns without doing anything. The FileBrowser
 * "Edit" action is not exposed on iOS, so this should never be reached.
 */
internal class IosExternalEditor(
    private val logger: FoldioLogger,
) : ExternalEditor {
    override suspend fun edit(
        fileId: String,
        versionId: String,
        displayName: String,
        mimeType: String,
        plaintextSize: Long,
    ): EditLaunchResult {
        logger.warn(
            tag = TAG,
            message = "external edit unsupported on iOS (ADR-020) — ignoring edit request",
        )
        // No editor can be launched on iOS in v1; report FAILED. The Edit action
        // isn't exposed on iOS, so this path is defensive only.
        return EditLaunchResult.FAILED
    }

    override suspend fun view(
        fileId: String,
        versionId: String,
        displayName: String,
        mimeType: String,
        plaintextSize: Long,
    ): EditLaunchResult {
        logger.warn(
            tag = TAG,
            message = "external view unsupported on iOS (ADR-020) — ignoring view request",
        )
        // Mirror [edit]: no app chooser can be launched on iOS in v1. The
        // Open-with action isn't exposed on iOS, so this is defensive only.
        return EditLaunchResult.FAILED
    }

    private companion object {
        const val TAG = "ExternalEditor"
    }
}
