package com.plcoding.foldio.externaledit.domain

import android.content.Context
import android.content.Intent
import android.provider.DocumentsContract
import com.plcoding.foldio.auth.platform.BiometricActivityHolder
import com.plcoding.foldio.core.logging.FoldioLogger

/**
 * Android [ExternalEditor] impl (ADR-020). Fires an `ACTION_EDIT` intent for
 * the vault entry's SAF document URI with a single temporary R/W URI grant,
 * launched from the current foreground Activity (reusing the
 * [BiometricActivityHolder] activity-reference pattern — the same indirection
 * the biometric prompt uses to reach a short-lived Activity from a
 * process-scoped Koin `single`).
 *
 * The decrypt + new-version capture happens entirely inside
 * [com.plcoding.foldio.externaledit.data.FoldioDocumentsProvider] when the
 * editor opens / closes the document — this impl only constructs the intent
 * and hands off. The grant is scoped to the launched intent (it dies with the
 * editor task) and is additionally revoked by the provider's close-listener.
 */
internal class AndroidExternalEditor(
    private val context: Context,
    private val activityHolder: BiometricActivityHolder,
    private val logger: FoldioLogger,
) : ExternalEditor {

    override suspend fun edit(
        fileId: String,
        versionId: String,
        displayName: String,
        mimeType: String,
        plaintextSize: Long,
    ) {
        val authority = "${context.packageName}.edithub"
        val documentUri = DocumentsContract.buildDocumentUri(authority, fileId)

        val intent = Intent(Intent.ACTION_EDIT).apply {
            setDataAndType(documentUri, mimeType)
            addFlags(
                Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
            // Editor runs in its own task; needed when launching from a
            // non-Activity context fallback below.
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        val activity = activityHolder.current()
        try {
            if (activity != null) {
                activity.startActivity(intent)
            } else {
                // No foregrounded Activity (edge case — app backgrounded between
                // tap and launch). Fall back to the application context; the
                // NEW_TASK flag above makes this valid.
                context.startActivity(intent)
            }
        } catch (e: android.content.ActivityNotFoundException) {
            // No installed app handles this MIME type for editing. The version
            // pipeline is never touched (no document was opened). Surfacing this
            // to the user is the call site's concern (d-ui) — here we log only.
            logger.warn(
                tag = TAG,
                message = "no external editor for mimeType=$mimeType (fileId=$fileId)",
                throwable = e,
            )
        }
    }

    private companion object {
        const val TAG = "ExternalEdit"
    }
}
