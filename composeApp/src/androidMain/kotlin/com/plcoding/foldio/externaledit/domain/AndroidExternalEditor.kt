package com.plcoding.foldio.externaledit.domain

import android.content.Context
import android.content.Intent
import android.provider.DocumentsContract
import com.plcoding.foldio.auth.platform.BiometricActivityHolder
import com.plcoding.foldio.core.logging.FoldioLogger
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.external_edit_chooser_title
import foldio.composeapp.generated.resources.external_edit_open_with_chooser_title
import kotlinx.coroutines.CancellationException
import org.jetbrains.compose.resources.getString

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
    ): EditLaunchResult = launchChooser(
        fileId = fileId,
        mimeType = mimeType,
        action = Intent.ACTION_EDIT,
        // R/W grant: the chosen editor may write the modified document back,
        // which the provider's close-listener captures as a new version.
        grantFlags = Intent.FLAG_GRANT_READ_URI_PERMISSION or
            Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
        chooserTitle = getString(Res.string.external_edit_chooser_title),
    )

    override suspend fun view(
        fileId: String,
        versionId: String,
        displayName: String,
        mimeType: String,
        plaintextSize: Long,
    ): EditLaunchResult = launchChooser(
        fileId = fileId,
        mimeType = mimeType,
        action = Intent.ACTION_VIEW,
        // Read grant ONLY: the document is opened read-only, so the provider
        // writes no version on close (mirrors the read-only edit case).
        grantFlags = Intent.FLAG_GRANT_READ_URI_PERMISSION,
        chooserTitle = getString(Res.string.external_edit_open_with_chooser_title),
    )

    /**
     * Builds the SAF document intent for [fileId] / [mimeType] with the given
     * [action] + [grantFlags], wraps it in [Intent.createChooser] (so the user
     * ALWAYS picks the target app — the grant flags on the base intent are
     * propagated by the chooser to whatever the user selects), and launches it
     * from the foreground Activity (falling back to the application context with
     * NEW_TASK when the app was backgrounded between tap and launch).
     *
     * No-app detection runs on the BASE intent BEFORE wrapping — `createChooser`
     * itself resolves to the system chooser Activity and so rarely throws
     * `ActivityNotFoundException`, which would mask "nothing can handle this".
     * Result mapping matches [edit]'s original contract (review S2):
     * `resolveActivity == null` → NO_APP; SecurityException / other → FAILED.
     */
    private fun launchChooser(
        fileId: String,
        mimeType: String,
        action: String,
        grantFlags: Int,
        chooserTitle: String,
    ): EditLaunchResult {
        val authority = "${context.packageName}.edithub"
        val documentUri = DocumentsContract.buildDocumentUri(authority, fileId)

        val baseIntent = Intent(action).apply {
            setDataAndType(documentUri, mimeType)
            addFlags(grantFlags)
        }

        // Detect "no app" up-front: createChooser wraps the intent in the system
        // chooser Activity which always resolves, so we'd otherwise never see
        // ActivityNotFoundException. An empty chooser is a confusing dead-end.
        if (baseIntent.resolveActivity(context.packageManager) == null) {
            logger.warn(
                tag = TAG,
                message = "no external app for action=$action mimeType=$mimeType (fileId=$fileId)",
            )
            return EditLaunchResult.NO_APP
        }

        val chooser = Intent.createChooser(baseIntent, chooserTitle).apply {
            // Chooser runs in its own task; needed when launching from a
            // non-Activity context fallback below.
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        val activity = activityHolder.current()
        return try {
            if (activity != null) {
                activity.startActivity(chooser)
            } else {
                context.startActivity(chooser)
            }
            EditLaunchResult.LAUNCHED
        } catch (e: android.content.ActivityNotFoundException) {
            // Defensive — the up-front resolveActivity check already covers the
            // common no-app case; the chooser itself effectively never throws this.
            logger.warn(
                tag = TAG,
                message = "no external app for action=$action mimeType=$mimeType (fileId=$fileId)",
                throwable = e,
            )
            EditLaunchResult.NO_APP
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Any other launch failure (e.g. SecurityException on the grant).
            // No document opened → no version. Call site shows the generic
            // failed snackbar.
            logger.warn(
                tag = TAG,
                message = "launch failed for action=$action fileId=$fileId",
                throwable = e,
            )
            EditLaunchResult.FAILED
        }
    }

    private companion object {
        const val TAG = "ExternalEdit"
    }
}
