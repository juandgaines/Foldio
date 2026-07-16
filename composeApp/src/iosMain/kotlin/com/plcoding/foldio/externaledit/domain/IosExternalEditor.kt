package com.plcoding.foldio.externaledit.domain

import com.plcoding.foldio.core.data.IosAppDirectories
import com.plcoding.foldio.core.domain.BackgroundExportScheduler
import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.core.logging.FoldioLogger
import com.plcoding.foldio.downloads.domain.FileContentResolver
import com.plcoding.foldio.externaledit.data.EditExchangeMeta
import com.plcoding.foldio.externaledit.data.IosEditExchangeStore
import com.plcoding.foldio.externaledit.data.IosFileProviderDomainRegistrar
import com.plcoding.foldio.externaledit.data.submitEditCaptureBGTask
import com.plcoding.foldio.upload.domain.BackgroundUploadScheduler
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ObjCSignatureOverride
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import platform.FileProvider.NSFileProviderDomain
import platform.FileProvider.NSFileProviderManager
import platform.FileProvider.NSFileProviderWorkingSetContainerItemIdentifier
import platform.Foundation.NSError
import platform.Foundation.NSFileManager
import platform.Foundation.NSURL
import platform.Foundation.NSUUID
import platform.QuickLook.QLPreviewController
import platform.QuickLook.QLPreviewControllerDataSourceProtocol
import platform.QuickLook.QLPreviewControllerDelegateProtocol
import platform.QuickLook.QLPreviewItemEditingMode
import platform.QuickLook.QLPreviewItemEditingModeUpdateContents
import platform.QuickLook.QLPreviewItemProtocol
import platform.UIKit.UIActivityViewController
import platform.UIKit.UIApplication
import platform.UIKit.UIDocumentInteractionController
import platform.UIKit.UIDocumentInteractionControllerDelegateProtocol
import platform.UIKit.UIViewController
import platform.UIKit.popoverPresentationController
import platform.darwin.NSObject
import platform.darwin.dispatch_async
import platform.darwin.dispatch_get_main_queue
import platform.posix.fclose
import platform.posix.fopen
import platform.posix.fwrite
import platform.posix.remove
import platform.posix.size_t

/**
 * iOS [ExternalEditor] impl (issue #153, ADR-030 — supersedes the Android-only
 * scope of ADR-020). iOS has no system `ACTION_EDIT` analog, so the three entry
 * points map onto the iOS document-handoff primitives:
 *
 *  - [view] — decrypts the requested version to a plaintext temp file under
 *    `tmp/` and presents it **read-only** via
 *    `QLPreviewController` (QuickLook). Closing the preview never writes a new
 *    version. This is the full, faithful iOS equivalent of Android's
 *    `ACTION_VIEW`.
 *  - [download] — decrypts to the same kind of temp file and presents a
 *    `UIActivityViewController` (the system share sheet) so the user can save
 *    to Files / AirDrop / open in another app. The iOS equivalent of Android's
 *    SAF `ACTION_CREATE_DOCUMENT` "Save as…" / open-with.
 *  - [edit] — iOS cannot deliver a true write-back round-trip without a File
 *    Provider extension (new Xcode target + app group + entitlements — see
 *    ADR-030 §"Future work"). Rather than dead-ending the user with a FAILED,
 *    [edit] performs a **best-effort hand-off**: it presents the same share
 *    sheet so a write-capable app (Pages, an editor, Files) can take the
 *    document. The edited copy does NOT round-trip back into a new Foldio
 *    version yet — that requires the File Provider extension tracked in
 *    ADR-030. The hand-off returns [EditLaunchResult.LAUNCHED] because the OS
 *    DID hand the document to another app.
 *
 * ## Shared decrypt path (parity with Android)
 *
 * All three reuse the SAME cross-platform decrypt-on-access path the Android
 * coordinator uses: [FileContentResolver.loadPlaintext] (resolve presigned URL
 * → fetch ciphertext envelope → decrypt with the per-version DEK, ADR-023).
 * The resolver is a commonMain `single` bound on both targets, so iOS does not
 * re-implement any crypto — it materialises the resolver's plaintext to a temp
 * file and hands that file to QuickLook / the share sheet.
 *
 * ## Encrypted-at-rest discipline (spec-015)
 *
 * The plaintext temp is the unavoidable cleartext the OS viewer/editor reads.
 * It is written under `tmp/external_edit_plaintext/`
 * ([IosAppDirectories.plaintextStaging]) with a per-call random name, and is
 * **wiped** as soon as the QuickLook / share presentation is dismissed (and on
 * any launch failure). No plaintext bytes are ever logged.
 *
 * ADR-036 moved this off `Documents`, where #298's `UIFileSharingEnabled` made
 * decrypted bytes browsable in Files and left them iCloud-backup eligible —
 * squarely against "all locally cached files encrypted at rest" (spec-015).
 * `tmp` is UNCONDITIONALLY excluded from backup: there is no xattr to lose if
 * the directory is ever deleted and recreated. Purge-after-hand-off is harmless
 * because iOS has no save-back path — all three entry points are one-way (the
 * share sheet takes a COPY), so nothing re-reads these bytes. A launch sweep
 * backstops the dismiss-wipe, since `completionWithItemsHandler` doesn't fire on
 * every cancellation path and "Save to Files" may copy after dismiss.
 *
 * Presentation hops to the main thread (UIKit contract); the decrypt + temp
 * write run off-main via [DispatcherProvider]. The ObjC `QLPreviewController`
 * data source + the activity controller are retained on [applicationScope]
 * until dismissed so ARC doesn't reclaim them mid-presentation.
 */
@OptIn(ExperimentalForeignApi::class)
internal class IosExternalEditor(
    private val fileContentResolver: FileContentResolver,
    private val backgroundExportScheduler: BackgroundExportScheduler,
    private val backgroundUploadScheduler: BackgroundUploadScheduler,
    private val editExchangeStore: IosEditExchangeStore,
    private val applicationScope: CoroutineScope,
    private val dispatchers: DispatcherProvider,
    private val logger: FoldioLogger,
) : ExternalEditor {

    /**
     * iOS edit entry point (ADR-030).
     *
     * - **Images / PDFs (Track A — true write-back):** presented through
     *   `QLPreviewController`'s built-in editing mode (markup / crop / rotate).
     *   When the user saves, QuickLook writes the edited bytes back to our temp
     *   and the dismiss handler captures them into a new Foldio version via
     *   [BackgroundUploadScheduler.enqueueExternalEditUpload] — no File Provider
     *   extension, no 3rd-party app.
     * - **Everything else (Track B — pending File Provider extension):**
     *   best-effort share-sheet hand-off. iOS has no in-place edit-and-write-back
     *   for arbitrary documents without a File Provider extension (ADR-030
     *   §"Future work"); the user can open the decrypted copy in a write-capable
     *   app (Pages, an editor, Files), but that edited copy does NOT yet
     *   round-trip back into a new Foldio version.
     */
    override suspend fun edit(
        fileId: String,
        versionId: String,
        displayName: String,
        mimeType: String,
        plaintextSize: Long,
    ): EditLaunchResult {
        if (isQuickLookEditable(mimeType)) {
            logger.info(
                tag = TAG,
                message = "external-edit (iOS QuickLook in-place, Track A): fileId=$fileId " +
                    "versionId=$versionId name=$displayName mime=$mimeType",
            )
            val temp = materializePlaintextTemp(fileId, versionId, displayName)
                ?: return EditLaunchResult.FAILED
            return when (presentEditableQuickLook(temp, fileId, versionId)) {
                PresentOutcome.PRESENTED -> EditLaunchResult.LAUNCHED
                PresentOutcome.NO_PRESENTER -> {
                    wipe(temp)
                    EditLaunchResult.FAILED
                }
            }
        }

        // Track B — non-image/pdf: present in-place through the File Provider
        // domain so a write-capable editor's save round-trips into a new version.
        // Falls back to the legacy share-sheet hand-off if the App Group / extension
        // isn't configured yet (Phase B1) or the provider URL can't be resolved.
        return editViaFileProvider(fileId, versionId, displayName, mimeType)
    }

    /**
     * Stages the decrypted doc into the App Group [editExchangeStore] and presents
     * its File Provider user-visible URL via the "Open in" menu so an in-place
     * editor opens it; the extension's `modifyItem` write-back + the capture
     * reconciler then mint a new version. Returns [EditLaunchResult.LAUNCHED] once
     * presented. Any precondition miss (no App Group, decrypt failure, no presenter)
     * degrades to the share-sheet hand-off so behaviour is never worse than before.
     */
    private suspend fun editViaFileProvider(
        fileId: String,
        versionId: String,
        displayName: String,
        mimeType: String,
    ): EditLaunchResult {
        if (!editExchangeStore.isAvailable()) {
            logger.info(
                tag = TAG,
                message = "external-edit: File Provider App Group unavailable — share-sheet hand-off " +
                    "(fileId=$fileId mime=$mimeType)",
            )
            return shareSheetHandoff(fileId, versionId, displayName)
        }

        val plaintext = loadPlaintextBytes(fileId, versionId)
            ?: return EditLaunchResult.FAILED
        val itemId = NSUUID().UUIDString()
        val staged = editExchangeStore.stage(
            meta = EditExchangeMeta(
                itemId = itemId,
                fileId = fileId,
                baseVersionId = versionId,
                displayName = displayName,
                mimeType = mimeType,
            ),
            plaintext = plaintext,
        )
        if (staged == null) {
            logger.warn(tag = TAG, message = "external-edit: stage failed — share-sheet fallback")
            return shareSheetHandoff(fileId, versionId, displayName)
        }
        logger.info(
            tag = TAG,
            message = "external-edit (iOS File Provider, Track B): fileId=$fileId versionId=$versionId " +
                "name=$displayName mime=$mimeType itemId=$itemId",
        )
        // Backstop for "user edits then never returns to Foldio": let iOS run the
        // capture in the background. The foreground didBecomeActive drain is primary.
        submitEditCaptureBGTask(logger)

        val url = resolveUserVisibleUrl(itemId)
        if (url == null) {
            logger.warn(
                tag = TAG,
                message = "external-edit: provider URL unresolved (extension not ready?) — share-sheet fallback",
            )
            editExchangeStore.wipe(itemId)
            return shareSheetHandoff(fileId, versionId, displayName)
        }
        return when (presentOpenInMenu(url)) {
            PresentOutcome.PRESENTED -> EditLaunchResult.LAUNCHED
            PresentOutcome.NO_PRESENTER -> {
                editExchangeStore.wipe(itemId)
                EditLaunchResult.FAILED
            }
        }
    }

    /** Legacy copy-only hand-off (decrypt → share sheet). Used as the fallback. */
    private suspend fun shareSheetHandoff(
        fileId: String,
        versionId: String,
        displayName: String,
    ): EditLaunchResult {
        val temp = materializePlaintextTemp(fileId, versionId, displayName)
            ?: return EditLaunchResult.FAILED
        return when (presentShareSheet(temp)) {
            PresentOutcome.PRESENTED -> EditLaunchResult.LAUNCHED
            PresentOutcome.NO_PRESENTER -> {
                wipe(temp)
                EditLaunchResult.FAILED
            }
        }
    }

    private suspend fun loadPlaintextBytes(fileId: String, versionId: String): ByteArray? =
        when (val r = fileContentResolver.loadPlaintext(fileId, versionId)) {
            is Result.Success -> r.data
            is Result.Failure -> {
                logger.warn(tag = TAG, message = "decrypt failed for $fileId@$versionId (${r.error})")
                null
            }
        }

    /** Resolves the File Provider user-visible file:// URL for [itemId], or null. */
    private suspend fun resolveUserVisibleUrl(itemId: String): NSURL? {
        val domain = NSFileProviderDomain(
            identifier = IosFileProviderDomainRegistrar.DOMAIN_ID,
            displayName = PROVIDER_DISPLAY_NAME,
        )
        val manager = NSFileProviderManager.managerForDomain(domain)
        if (manager == null) {
            logger.warn(tag = TAG, message = "no NSFileProviderManager for domain (extension not configured?)")
            return null
        }
        // Signal the working set so iOS enumerates the freshly-staged item before
        // we ask for its user-visible URL. Without this, getUserVisibleURL can fail
        // on a not-yet-enumerated item ("Sync is not enabled"). Best-effort.
        val signaled = CompletableDeferred<Unit>()
        manager.signalEnumeratorForContainerItemIdentifier(
            NSFileProviderWorkingSetContainerItemIdentifier,
        ) { _ -> signaled.complete(Unit) }
        signaled.await()
        val deferred = CompletableDeferred<NSURL?>()
        manager.getUserVisibleURLForItemIdentifier(itemId) { url: NSURL?, error: NSError? ->
            if (error != null) {
                logger.warn(tag = TAG, message = "getUserVisibleURL failed: ${error.localizedDescription}")
            }
            deferred.complete(url)
        }
        return deferred.await()
    }

    /** Presents the system "Open in" menu for [url] so an in-place editor opens it. */
    private suspend fun presentOpenInMenu(url: NSURL): PresentOutcome {
        val issued = CompletableDeferred<PresentOutcome>()
        dispatch_async(dispatch_get_main_queue()) {
            val presenter = topMostController()
            if (presenter == null) {
                logger.warn(tag = TAG, message = "no top-most UIViewController to present Open-in menu")
                issued.complete(PresentOutcome.NO_PRESENTER)
                return@dispatch_async
            }
            val controller = UIDocumentInteractionController.interactionControllerWithURL(url)
            val delegate = OpenInInteractionDelegate(presenter)
            controller.delegate = delegate
            val token = Any()
            retainedInteractions[token] = OpenInRetainer(controller, delegate)
            delegate.onDismiss = { retainedInteractions.remove(token) }
            val presented = controller.presentOpenInMenuFromRect(
                rect = presenter.view.bounds,
                inView = presenter.view,
                animated = true,
            )
            if (!presented) {
                // No app can open this type in place. Keep the UX working by handing
                // the URL to the broader share sheet instead.
                retainedInteractions.remove(token)
                val activity = UIActivityViewController(activityItems = listOf(url), applicationActivities = null)
                activity.popoverPresentationController?.sourceView = presenter.view
                presenter.presentViewController(activity, animated = true, completion = null)
            }
            issued.complete(PresentOutcome.PRESENTED)
        }
        return issued.await()
    }

    /**
     * QuickLook's built-in editing mode supports markup/crop/rotate for images
     * and markup for PDFs — the types we can round-trip without a File Provider
     * extension. Everything else falls through to the Track B hand-off.
     */
    private fun isQuickLookEditable(mimeType: String): Boolean {
        val m = mimeType.lowercase()
        return m.startsWith("image/") || m == "application/pdf"
    }

    /**
     * Read-only preview via `QLPreviewController` (QuickLook). The faithful iOS
     * equivalent of Android's `ACTION_VIEW`; closing the preview never mints a
     * version.
     */
    override suspend fun view(
        fileId: String,
        versionId: String,
        displayName: String,
        mimeType: String,
        plaintextSize: Long,
    ): ViewLaunchResult {
        logger.info(
            tag = TAG,
            message = "external-view (iOS QuickLook): fileId=$fileId versionId=$versionId " +
                "name=$displayName",
        )
        val temp = materializePlaintextTemp(fileId, versionId, displayName)
            ?: return ViewLaunchResult.FAILED
        return when (presentQuickLook(temp)) {
            PresentOutcome.PRESENTED -> ViewLaunchResult.LAUNCHED
            PresentOutcome.NO_PRESENTER -> {
                wipe(temp)
                ViewLaunchResult.FAILED
            }
        }
    }

    /**
     * Primary "Download" action (#298 — iOS parity with Android's export
     * Worker). Hands the export to [BackgroundExportScheduler.enqueueExport],
     * which downloads the ciphertext out of process via a background
     * `NSURLSession` (survives suspend / terminate / relaunch), decrypts it with
     * the ADR-011 worker key, and writes the plaintext to `Documents/Downloads/`
     * so it lands in **Files → On My iPhone → Foldio → Downloads** (requires
     * `UIFileSharingEnabled` + `LSSupportsOpeningDocumentsInPlace` in
     * `Info.plist`). A `UNUserNotificationCenter` notification fires on
     * completion. No QuickLook / share sheet is presented for Download.
     *
     * Returns [DownloadLaunchResult.LAUNCHED] on a successful enqueue — like the
     * Android contract, LAUNCHED means "scheduled"; the notification owns the
     * completion signal and the VM shows an immediate ack. [view] (QuickLook)
     * and [edit] (share-sheet hand-off) are unchanged.
     */
    override suspend fun download(
        fileId: String,
        versionId: String,
        displayName: String,
        mimeType: String,
        plaintextSize: Long,
    ): DownloadLaunchResult {
        return try {
            backgroundExportScheduler.enqueueExport(
                fileId = fileId,
                versionId = versionId,
                displayName = displayName,
                mimeType = mimeType,
            )
            logger.info(
                tag = TAG,
                message = "external-download (iOS background URLSession export): fileId=$fileId " +
                    "versionId=$versionId name=$displayName plaintext=$plaintextSize",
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
     * Decrypts `(fileId, versionId)` via the shared [FileContentResolver] and
     * writes the plaintext to a temp file under
     * `tmp/external_edit_plaintext/`. Returns the file path, or
     * `null` on any decrypt / write failure (caller maps to FAILED). The
     * filename preserves [displayName]'s extension so QuickLook / the share
     * sheet pick the right viewer / UTType.
     *
     * Never logs plaintext bytes — only sizes.
     */
    private suspend fun materializePlaintextTemp(
        fileId: String,
        versionId: String,
        displayName: String,
    ): String? {
        val plaintext = when (val r = fileContentResolver.loadPlaintext(fileId, versionId)) {
            is Result.Success -> r.data
            is Result.Failure -> {
                logger.warn(
                    tag = TAG,
                    message = "decrypt/fetch failed for $fileId@$versionId (${r.error}) — " +
                        "cannot present",
                )
                return null
            }
        }
        return try {
            withContext(dispatchers.io) {
                val path = tempPathFor(displayName)
                writeAllBytes(path, plaintext)
                logger.info(
                    tag = TAG,
                    message = "materialised ${plaintext.size}-byte plaintext temp for " +
                        "$fileId@$versionId",
                )
                path
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logger.warn(
                tag = TAG,
                message = "writing plaintext temp failed for $fileId@$versionId",
                throwable = e,
            )
            null
        }
    }

    /**
     * Presents [path] read-only through `QLPreviewController`. Hops to the main
     * thread (UIKit contract). Suspends until the present call has been issued,
     * returning whether a presenter (top-most UIViewController) was available.
     * The QuickLook data source is retained until the preview is dismissed, at
     * which point the temp is wiped via the controller's `dismiss` completion.
     */
    private suspend fun presentQuickLook(path: String): PresentOutcome {
        val issued = CompletableDeferred<PresentOutcome>()
        dispatch_async(dispatch_get_main_queue()) {
            val presenter = topMostController()
            if (presenter == null) {
                logger.warn(tag = TAG, message = "no top-most UIViewController to present QuickLook")
                issued.complete(PresentOutcome.NO_PRESENTER)
                return@dispatch_async
            }
            val controller = QLPreviewController()
            // The data source + delegate are retained in [retainedPresentations]
            // for the lifetime of the preview — QLPreviewController keeps only a
            // weak ref to both, so without an explicit strong ref ARC would
            // reclaim them mid-preview. The delegate's `didDismiss` callback
            // removes the retainer and wipes the plaintext temp deterministically.
            val token = Any()
            val dataSource = SingleItemPreviewDataSource(path)
            val delegate = PreviewDismissDelegate {
                retainedPresentations.remove(token)
                wipe(path)
            }
            controller.dataSource = dataSource
            controller.delegate = delegate
            retainedPresentations[token] = PreviewRetainer(dataSource, delegate)
            presenter.presentViewController(controller, animated = true, completion = null)
            issued.complete(PresentOutcome.PRESENTED)
        }
        return issued.await()
    }

    /**
     * Presents [path] through `QLPreviewController` with editing **enabled**
     * (`QLPreviewItemEditingMode.UpdateContents`) so the user can markup / crop /
     * rotate an image or PDF in place (Track A). When QuickLook saves, it writes
     * the edited bytes back to [path] and fires `didUpdateContentsOfPreviewItem`;
     * the dismiss handler then hands [path] to
     * [BackgroundUploadScheduler.enqueueExternalEditUpload] (which OWNS the temp
     * wipe) to mint a new version with [baseVersionId] as the OCC base. If the
     * user dismisses without saving, the temp is wiped directly.
     */
    private suspend fun presentEditableQuickLook(
        path: String,
        fileId: String,
        baseVersionId: String,
    ): PresentOutcome {
        val issued = CompletableDeferred<PresentOutcome>()
        dispatch_async(dispatch_get_main_queue()) {
            val presenter = topMostController()
            if (presenter == null) {
                logger.warn(tag = TAG, message = "no top-most UIViewController to present editable QuickLook")
                issued.complete(PresentOutcome.NO_PRESENTER)
                return@dispatch_async
            }
            val controller = QLPreviewController()
            val token = Any()
            val dataSource = SingleItemPreviewDataSource(path)
            val delegate = EditablePreviewDelegate { wasUpdated ->
                retainedPresentations.remove(token)
                if (wasUpdated) {
                    logger.info(
                        tag = TAG,
                        message = "QuickLook edit saved for $fileId — capturing as new version",
                    )
                    // enqueueExternalEditUpload owns the plaintext temp wipe.
                    applicationScope.launch(dispatchers.io) {
                        backgroundUploadScheduler.enqueueExternalEditUpload(
                            existingFileId = fileId,
                            tempFilePath = path,
                            baseVersionId = baseVersionId,
                        )
                    }
                } else {
                    wipe(path)
                }
            }
            controller.dataSource = dataSource
            controller.delegate = delegate
            retainedPresentations[token] = PreviewRetainer(dataSource, delegate)
            presenter.presentViewController(controller, animated = true, completion = null)
            issued.complete(PresentOutcome.PRESENTED)
        }
        return issued.await()
    }

    /**
     * Presents [path] via the system share sheet (`UIActivityViewController`).
     * Used by [download] (save-as / open-with) and [edit] (best-effort
     * write-out hand-off). Wipes the temp when the sheet completes.
     */
    private suspend fun presentShareSheet(path: String): PresentOutcome {
        val issued = CompletableDeferred<PresentOutcome>()
        dispatch_async(dispatch_get_main_queue()) {
            val presenter = topMostController()
            if (presenter == null) {
                logger.warn(tag = TAG, message = "no top-most UIViewController to present share sheet")
                issued.complete(PresentOutcome.NO_PRESENTER)
                return@dispatch_async
            }
            val url = NSURL.fileURLWithPath(path)
            val activity = UIActivityViewController(
                activityItems = listOf(url),
                applicationActivities = null,
            )
            activity.setCompletionWithItemsHandler { _, _, _, _ ->
                // The destination app has copied the bytes by the time the
                // sheet completes; wipe our plaintext temp.
                wipe(path)
            }
            // iPad popover anchor — on regular-width (iPad) the share sheet is a
            // popover that throws without a source view. Anchor it to the
            // presenter's view via the UIPopoverPresentationController category
            // so it renders centred; no-op on iPhone (full-screen modal sheet).
            activity.popoverPresentationController?.sourceView = presenter.view
            presenter.presentViewController(activity, animated = true, completion = null)
            issued.complete(PresentOutcome.PRESENTED)
        }
        return issued.await()
    }

    private fun wipe(path: String) {
        applicationScope.launch(dispatchers.io) {
            remove(path)
        }
    }

    /** Path under `tmp/external_edit_plaintext/<token>_<name>`. */
    private fun tempPathFor(displayName: String): String {
        val dir = IosAppDirectories.plaintextStaging()
        // Prefix with a per-call token so concurrent previews of the same file
        // don't collide, while preserving the extension for UTType resolution.
        val safeName = displayName.substringAfterLast('/').ifEmpty { "file" }
        val token = platform.Foundation.NSUUID().UUIDString()
        return "$dir/${token}_$safeName"
    }

    /** POSIX byte write. Mirrors the pattern in [IosEditEnvelopeCacheStore]. */
    private fun writeAllBytes(path: String, bytes: ByteArray) {
        NSFileManager.defaultManager.createFileAtPath(path, contents = null, attributes = null)
        if (bytes.isEmpty()) return
        val file = fopen(path, "wb") ?: error("Could not open for write: $path")
        try {
            bytes.usePinned { pinned ->
                val written = fwrite(
                    pinned.addressOf(0),
                    1.convert<size_t>(),
                    bytes.size.convert<size_t>(),
                    file,
                )
                require(written.toInt() == bytes.size) {
                    "short write to $path: wrote $written of ${bytes.size}"
                }
            }
        } finally {
            fclose(file)
        }
    }

    private enum class PresentOutcome { PRESENTED, NO_PRESENTER }

    private companion object {
        const val TAG = "ExternalEditor"

        /** NSFileProviderDomain display name — must match the registrar's. */
        const val PROVIDER_DISPLAY_NAME = "Foldio"

        /**
         * Strong references to in-flight QuickLook presentations so ARC doesn't
         * reclaim the data source / delegate before dismissal. Keyed by an
         * opaque token; the delegate's `didDismiss` removes its own entry.
         */
        val retainedPresentations = mutableMapOf<Any, PreviewRetainer>()

        /** Strong refs to in-flight "Open in" interaction controllers (ARC). */
        val retainedInteractions = mutableMapOf<Any, OpenInRetainer>()
    }
}

/** Strong-ref holder for an in-flight [UIDocumentInteractionController]. */
private class OpenInRetainer(
    @Suppress("unused") val controller: Any,
    @Suppress("unused") val delegate: Any,
)

/**
 * Minimal [UIDocumentInteractionController] delegate — supplies the presenting
 * view controller for previews and drops the retainer when the Open-in menu is
 * dismissed so ARC can reclaim the controller.
 */
@OptIn(ExperimentalForeignApi::class)
private class OpenInInteractionDelegate(
    private val presenter: UIViewController,
) : NSObject(), UIDocumentInteractionControllerDelegateProtocol {
    var onDismiss: (() -> Unit)? = null

    override fun documentInteractionControllerViewControllerForPreview(
        controller: UIDocumentInteractionController,
    ): UIViewController = presenter

    override fun documentInteractionControllerDidDismissOpenInMenu(
        controller: UIDocumentInteractionController,
    ) {
        onDismiss?.invoke()
    }
}

/** Strong-ref holder for a QuickLook preview's data source + delegate. */
private class PreviewRetainer(
    @Suppress("unused") val dataSource: Any,
    @Suppress("unused") val delegate: Any,
)

/**
 * QuickLook data source for a single decrypted temp file. Retained for the
 * lifetime of the preview (QLPreviewController holds only a weak ref).
 */
@OptIn(ExperimentalForeignApi::class)
private class SingleItemPreviewDataSource(
    private val path: String,
) : NSObject(), QLPreviewControllerDataSourceProtocol {

    override fun numberOfPreviewItemsInPreviewController(controller: QLPreviewController): Long = 1L

    override fun previewController(
        controller: QLPreviewController,
        previewItemAtIndex: Long,
    ): QLPreviewItemProtocol = PreviewItem(platform.Foundation.NSURL.fileURLWithPath(path))
}

@OptIn(ExperimentalForeignApi::class)
private class PreviewItem(
    private val url: platform.Foundation.NSURL,
) : NSObject(), QLPreviewItemProtocol {
    override fun previewItemURL(): platform.Foundation.NSURL = url
    override fun previewItemTitle(): String? = url.lastPathComponent
}

/**
 * QuickLook delegate that runs [onDismiss] when the preview is closed — used to
 * wipe the plaintext temp + drop the retainer's strong reference deterministically.
 */
@OptIn(ExperimentalForeignApi::class)
private class PreviewDismissDelegate(
    private val onDismiss: () -> Unit,
) : NSObject(), QLPreviewControllerDelegateProtocol {
    override fun previewControllerDidDismiss(controller: QLPreviewController) {
        onDismiss()
    }
}

/**
 * QuickLook delegate that ENABLES in-place editing (markup/crop/rotate) for a
 * single image/PDF temp file. Returns `UpdateContents` so QuickLook writes the
 * edited bytes back to the same preview-item URL (our temp). Tracks whether a
 * save actually happened, and reports it to [onDismiss] when the preview closes
 * so the caller can capture-or-wipe deterministically.
 */
@OptIn(ExperimentalForeignApi::class)
private class EditablePreviewDelegate(
    private val onDismiss: (updated: Boolean) -> Unit,
) : NSObject(), QLPreviewControllerDelegateProtocol {

    private var updated = false

    @ObjCSignatureOverride
    override fun previewController(
        controller: QLPreviewController,
        editingModeForPreviewItem: QLPreviewItemProtocol,
    ): QLPreviewItemEditingMode = QLPreviewItemEditingModeUpdateContents

    @ObjCSignatureOverride
    override fun previewController(
        controller: QLPreviewController,
        didUpdateContentsOfPreviewItem: QLPreviewItemProtocol,
    ) {
        updated = true
    }

    override fun previewControllerDidDismiss(controller: QLPreviewController) {
        onDismiss(updated)
    }
}

private fun topMostController(): UIViewController? {
    var vc: UIViewController? = UIApplication.sharedApplication.keyWindow?.rootViewController
    while (vc?.presentedViewController != null) {
        vc = vc.presentedViewController
    }
    return vc
}
