package com.plcoding.foldio.externaledit.domain

import android.content.Context
import android.content.Intent
import android.provider.DocumentsContract
import android.webkit.MimeTypeMap
import com.plcoding.foldio.auth.platform.BiometricActivityHolder
import com.plcoding.foldio.core.logging.FoldioLogger
import kotlinx.coroutines.CancellationException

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
    ): EditLaunchResult {
        val authority = "${context.packageName}.edithub"
        val documentUri = DocumentsContract.buildDocumentUri(authority, fileId)

        // The MIME the caller hands us is often null/generic — `Item.mimeType`
        // can be null and the Offline Files path defaults to
        // `application/octet-stream`. Almost NO app registers for octet-stream,
        // so the chooser would resolve to zero handlers and we'd report NO_APP
        // for an ordinary .txt/.jpg/.mp4. Derive a real type from the file
        // EXTENSION when the supplied MIME is missing/generic; fall back to
        // `*/*` (the OS shows every app) only when the extension is unknown.
        val ext = displayName.substringAfterLast('.', "").lowercase()
        val derivedFromExt = ext.takeIf { it.isNotEmpty() }
            ?.let { MimeTypeMap.getSingleton().getMimeTypeFromExtension(it) }
        val effectiveMime = mimeType
            .takeIf { it.isNotBlank() && it != GENERIC_MIME }
            ?: derivedFromExt
            ?: WILDCARD_MIME

        val intent = Intent(Intent.ACTION_EDIT).apply {
            setDataAndType(documentUri, effectiveMime)
            addFlags(
                Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
            )
            // Editor runs in its own task; needed when launching from a
            // non-Activity context fallback below.
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        // Diagnostic: surface exactly which extension/MIME we resolved and how
        // many apps the OS would offer (and who they are) — so a NO_APP is
        // explainable rather than a black box.
        val handlers = context.packageManager.queryIntentActivities(intent, 0)
        logger.info(
            tag = TAG,
            message = "external-edit ext=${ext.ifEmpty { "<none>" }} " +
                "providedMime=$mimeType effectiveMime=$effectiveMime " +
                "handlers=${handlers.size} [${handlers.joinToString { it.activityInfo.packageName }}]",
        )

        // Detect "no app" up-front against the base intent's resolveActivity:
        // an empty handler list is a confusing dead-end for the user.
        if (handlers.isEmpty()) {
            logger.warn(
                tag = TAG,
                message = "no external editor for effectiveMime=$effectiveMime " +
                    "(providedMime=$mimeType ext=$ext fileId=$fileId)",
            )
            return EditLaunchResult.NO_APP
        }

        val activity = activityHolder.current()
        return try {
            if (activity != null) {
                activity.startActivity(intent)
            } else {
                // No foregrounded Activity (edge case — app backgrounded between
                // tap and launch). Fall back to the application context; the
                // NEW_TASK flag above makes this valid.
                context.startActivity(intent)
            }
            EditLaunchResult.LAUNCHED
        } catch (e: android.content.ActivityNotFoundException) {
            // No installed app handles this MIME type for editing. The version
            // pipeline is never touched (no document was opened). The call site
            // turns NO_APP into the external_edit_no_app snackbar (review S2).
            logger.warn(
                tag = TAG,
                message = "no external editor for effectiveMime=$effectiveMime (fileId=$fileId)",
                throwable = e,
            )
            EditLaunchResult.NO_APP
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Any other launch failure (e.g. SecurityException on the grant).
            // No document opened → no version. Call site shows the generic
            // edit-failed snackbar.
            logger.warn(
                tag = TAG,
                message = "edit launch failed for fileId=$fileId",
                throwable = e,
            )
            EditLaunchResult.FAILED
        }
    }

    private companion object {
        const val TAG = "ExternalEdit"

        /** Caller's generic fallback — too vague for the OS to offer any app. */
        const val GENERIC_MIME = "application/octet-stream"

        /** Last resort when the extension is unknown — OS offers every app. */
        const val WILDCARD_MIME = "*/*"
    }
}
