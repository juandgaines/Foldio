package com.plcoding.foldio.externaledit.domain

import com.plcoding.foldio.core.logging.FoldioLogger

/**
 * iOS no-op impl. External editing / viewing / downloading is Android-only in v1
 * (ADR-020 Consequences — iOS would need a File Provider extension, tracked as
 * future work). This exists so commonMain consumers can inject [ExternalEditor]
 * on the iOS target; all three entry points log and return a terminal FAILED
 * result so the UI surfaces a "not available on iOS yet" snackbar gracefully.
 *
 * The FileBrowser "Edit" action is not exposed on iOS and the W5' preview pivot
 * gates "View" / "Download" via the platform delegate as well, so these paths
 * should never be reached in normal flow — they are defensive stubs.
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

    /**
     * [FUTURE-PHASE] STUB — iOS does not yet delegate view to external apps.
     * Returns [ViewLaunchResult.FAILED] so the UI surfaces a "not available on
     * iOS yet" snackbar gracefully. Real implementation (likely via
     * `UIDocumentInteractionController` + File Provider extension) is tracked as
     * a parity follow-up issue per the W5' Preview pivot plan.
     *
     * See ADR-020 and the iOS parity gap documented in memory
     * `project_android_ios_parity_principle`.
     */
    override suspend fun view(
        fileId: String,
        versionId: String,
        displayName: String,
        mimeType: String,
        plaintextSize: Long,
    ): ViewLaunchResult {
        logger.warn(
            tag = TAG,
            message = "external view unsupported on iOS (ADR-020) — ignoring view request",
        )
        return ViewLaunchResult.FAILED
    }

    /**
     * [FUTURE-PHASE] STUB — iOS does not yet delegate download/save-to to
     * external apps. Returns [DownloadLaunchResult.FAILED] so the UI surfaces a
     * "not available on iOS yet" snackbar gracefully. Real implementation
     * (likely via `UIActivityViewController` / Files app share sheet) is
     * tracked as a parity follow-up issue per the W5' Preview pivot plan.
     *
     * See ADR-020 and the iOS parity gap documented in memory
     * `project_android_ios_parity_principle`.
     */
    override suspend fun download(
        fileId: String,
        versionId: String,
        displayName: String,
        mimeType: String,
        plaintextSize: Long,
    ): DownloadLaunchResult {
        logger.warn(
            tag = TAG,
            message = "external download unsupported on iOS (ADR-020) — ignoring download request",
        )
        return DownloadLaunchResult.FAILED
    }

    private companion object {
        const val TAG = "ExternalEditor"
    }
}
