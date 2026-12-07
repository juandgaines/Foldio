package com.plcoding.foldio.externaledit.domain

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.webkit.MimeTypeMap
import com.plcoding.foldio.auth.platform.BiometricActivityHolder
import com.plcoding.foldio.core.domain.BackgroundExportScheduler
import com.plcoding.foldio.core.logging.FoldioLogger
import kotlinx.coroutines.CancellationException

/**
 * Android [ExternalEditor] impl (ADR-020 + W5' preview pivot). Three launches
 * over the same SAF document URI exposed by
 * [com.plcoding.foldio.externaledit.data.FoldioDocumentsProvider]:
 *
 *  - [edit] fires `ACTION_EDIT` with a single temporary R/W URI grant; the
 *    provider mints a new version on close (ADR-020).
 *  - [view] fires `ACTION_VIEW` with a read-only grant. Closing the viewer
 *    NEVER mints a version (the provider's `openDocument(MODE_READ_ONLY)`
 *    path runs the discard branch).
 *  - [download] enqueues a foreground export Worker
 *    ([com.plcoding.foldio.downloads.data.DownloadExportWorker] via
 *    [BackgroundExportScheduler]) that decrypts the file and writes the
 *    plaintext DIRECTLY into the public `Download/Foldio/` folder (MediaStore) —
 *    Google-Drive style, no "Save as" picker (#298). Running the export in a
 *    Worker (not on the caller's scope) makes it survive backgrounding /
 *    app-kill and shows a progress + completion notification. No pin row is
 *    created — it stays a transient export. iOS keeps its platform-idiomatic
 *    in-process share-sheet.
 *
 * All three reuse the [resolveMimeFor]/`buildDocumentUri` helpers so the
 * chooser MIME, the provider's reported MIME, and the grant flags agree. The
 * `BiometricActivityHolder` indirection is the same activity-reference
 * pattern the biometric prompt uses to reach a short-lived Activity from a
 * process-scoped Koin `single`.
 */
internal class AndroidExternalEditor(
    private val context: Context,
    private val activityHolder: BiometricActivityHolder,
    private val backgroundExportScheduler: BackgroundExportScheduler,
    private val logger: FoldioLogger,
) : ExternalEditor {

    override suspend fun edit(
        fileId: String,
        versionId: String,
        displayName: String,
        mimeType: String,
        plaintextSize: Long,
    ): EditLaunchResult {
        val documentUri = buildDocumentUri(fileId)
        val effectiveMime = resolveMimeFor(mimeType, displayName)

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
        val ext = displayName.substringAfterLast('.', "").lowercase()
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

        return when (launchFromForegroundOrAppContext(intent)) {
            LaunchOutcome.LAUNCHED -> EditLaunchResult.LAUNCHED
            LaunchOutcome.NO_APP -> EditLaunchResult.NO_APP
            LaunchOutcome.FAILED -> EditLaunchResult.FAILED
        }
    }

    override suspend fun view(
        fileId: String,
        versionId: String,
        displayName: String,
        mimeType: String,
        plaintextSize: Long,
    ): ViewLaunchResult {
        // Versioned doc URI — encodes the explicit versionId so the SAF
        // provider opens the requested historical version, not always the
        // current one. The provider parses both shapes (composite + legacy
        // fileId-only) so the Edit flow is unchanged.
        val documentUri = buildDocumentUri(fileId, versionId)
        val effectiveMime = resolveMimeFor(mimeType, displayName)

        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(documentUri, effectiveMime)
            // Read-only grant: the viewer must not be able to write back. This
            // is the load-bearing security contract for the preview pivot —
            // unlike `edit()`, a closed viewer NEVER mints a new version and
            // never needs write access to do its job.
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        // Same diagnostic as edit() — explain a NO_APP rather than dead-end
        // the user.
        val handlers = context.packageManager.queryIntentActivities(intent, 0)
        val ext = displayName.substringAfterLast('.', "").lowercase()
        logger.info(
            tag = TAG,
            message = "external-view ext=${ext.ifEmpty { "<none>" }} " +
                "providedMime=$mimeType effectiveMime=$effectiveMime " +
                "handlers=${handlers.size} [${handlers.joinToString { it.activityInfo.packageName }}]",
        )

        if (handlers.isEmpty()) {
            logger.warn(
                tag = TAG,
                message = "no external viewer for effectiveMime=$effectiveMime " +
                    "(providedMime=$mimeType ext=$ext fileId=$fileId)",
            )
            return ViewLaunchResult.NO_APP
        }

        return when (launchFromForegroundOrAppContext(intent)) {
            LaunchOutcome.LAUNCHED -> ViewLaunchResult.LAUNCHED
            LaunchOutcome.NO_APP -> ViewLaunchResult.NO_APP
            LaunchOutcome.FAILED -> ViewLaunchResult.FAILED
        }
    }

    override suspend fun download(
        fileId: String,
        versionId: String,
        displayName: String,
        mimeType: String,
        plaintextSize: Long,
    ): DownloadLaunchResult {
        // #298: hand the export to a foreground Worker (DownloadExportWorker)
        // instead of copying in-process on the caller's scope. The Worker
        // survives backgrounding / app-kill, shows a progress + "Saved to
        // Downloads" completion notification, reuses the persistent download
        // cache when the file is already on disk, and decrypts with a localDek
        // sealed at enqueue (ADR-038; the scheduler throws → FAILED if the vault
        // is locked or the wrappedDek can't be resolved). No pin row is
        // created — this stays a transient export. LAUNCHED == "enqueued"; the
        // notification owns the completion signal, the VM shows an immediate ack.
        val effectiveMime = resolveMimeFor(mimeType, displayName)
        return try {
            backgroundExportScheduler.enqueueExport(
                fileId = fileId,
                versionId = versionId,
                displayName = displayName,
                mimeType = effectiveMime,
            )
            logger.info(
                tag = TAG,
                message = "external-download enqueued export worker for $fileId " +
                    "(mime=$effectiveMime, plaintext=$plaintextSize)",
            )
            DownloadLaunchResult.LAUNCHED
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logger.warn(
                tag = TAG,
                message = "external-download could not enqueue export for $fileId",
                throwable = e,
            )
            DownloadLaunchResult.FAILED
        }
    }

    /**
     * Try-start [intent] from the foregrounded Activity (preferred) or fall
     * back to the application context when none is bound (e.g. app
     * backgrounded between tap and launch). The `FLAG_ACTIVITY_NEW_TASK` on
     * the intent makes the app-context launch valid.
     *
     * Centralised here so both intent launches (edit / view) agree on the
     * exception → outcome mapping. The download flow does NOT use this helper —
     * it enqueues a background export Worker (no Activity hand-off, no intent).
     */
    private fun launchFromForegroundOrAppContext(intent: Intent): LaunchOutcome {
        val activity = activityHolder.current()
        return try {
            if (activity != null) {
                activity.startActivity(intent)
            } else {
                context.startActivity(intent)
            }
            LaunchOutcome.LAUNCHED
        } catch (e: android.content.ActivityNotFoundException) {
            // No installed app handles this MIME. Caller maps to the
            // feature-specific NO_APP result.
            logger.warn(
                tag = TAG,
                message = "no handler for ${intent.action} mime=${intent.type}",
                throwable = e,
            )
            LaunchOutcome.NO_APP
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // SecurityException on the grant, IllegalStateException from
            // foreground-launch restrictions, etc. No document was opened —
            // no version pipeline impact.
            logger.warn(
                tag = TAG,
                message = "${intent.action} launch failed",
                throwable = e,
            )
            LaunchOutcome.FAILED
        }
    }

    /**
     * Resolve the MIME the chooser + provider should agree on. Generic /
     * blank `mimeType` falls back to the extension via [MimeTypeMap], then to
     * the wildcard MIME (any/any) when the extension is unknown. Identical to
     * the resolution the provider runs in `resolveMime`, so the editor app
     * sees the same content type it was picked for.
     */
    private fun resolveMimeFor(providedMime: String, displayName: String): String {
        val ext = displayName.substringAfterLast('.', "").lowercase()
        val derivedFromExt = ext.takeIf { it.isNotEmpty() }
            ?.let { MimeTypeMap.getSingleton().getMimeTypeFromExtension(it) }
        return providedMime
            .takeIf { it.isNotBlank() && it != GENERIC_MIME }
            ?: derivedFromExt
            ?: WILDCARD_MIME
    }

    /**
     * Build the SAF document URI for the CURRENT version of [fileId]. Used by
     * [edit] for back-compat with the original ADR-020 docId shape (a SAF
     * docId of just the fileId tells the provider to open the current
     * version + apply OCC pinning).
     */
    private fun buildDocumentUri(fileId: String): Uri {
        val authority = "${context.packageName}.edithub"
        return DocumentsContract.buildDocumentUri(authority, fileId)
    }

    /**
     * Build the SAF document URI for a SPECIFIC [versionId] of [fileId]. Used
     * by [view] + [download] (W5' preview pivot — #165 / #172). The composite
     * docId is parsed back into `(fileId, versionId)` by the provider; the
     * coordinator's version-aware decrypt path handles the open.
     *
     * Uses the domain-layer [composeDocId] so the encode/parse pair stays in
     * one canonical place — the provider's `parseDocId` is the inverse of
     * this composer.
     */
    private fun buildDocumentUri(fileId: String, versionId: String): Uri {
        val authority = "${context.packageName}.edithub"
        return DocumentsContract.buildDocumentUri(
            authority,
            composeDocId(fileId, versionId),
        )
    }

    /** Internal outcome shared by edit + view's shared launch helper. */
    private enum class LaunchOutcome { LAUNCHED, NO_APP, FAILED }

    private companion object {
        const val TAG = "ExternalEdit"

        /** Caller's generic fallback — too vague for the OS to offer any app. */
        const val GENERIC_MIME = "application/octet-stream"

        /** Last resort when the extension is unknown — OS offers every app. */
        const val WILDCARD_MIME = "*/*"
    }
}
