package com.plcoding.foldio.externaledit.domain

import com.plcoding.foldio.core.domain.BackgroundExportScheduler
import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.core.logging.FoldioLogger
import com.plcoding.foldio.downloads.domain.FileContentResolver
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSSearchPathDirectory
import platform.Foundation.NSURL
import platform.Foundation.NSUserDomainMask
import platform.QuickLook.QLPreviewController
import platform.QuickLook.QLPreviewControllerDataSourceProtocol
import platform.QuickLook.QLPreviewControllerDelegateProtocol
import platform.QuickLook.QLPreviewItemProtocol
import platform.UIKit.UIActivityViewController
import platform.UIKit.UIApplication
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
 *    `NSDocumentDirectory` and presents it **read-only** via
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
 * It is written under `NSDocumentDirectory/external_edit_plaintext/` (protected
 * by iOS Data Protection — `NSFileProtectionComplete` by default while the
 * device is unlocked) with a per-launch random-ish name, and is **wiped** as
 * soon as the QuickLook / share presentation is dismissed (and on any launch
 * failure). No plaintext bytes are ever logged.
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
    private val applicationScope: CoroutineScope,
    private val dispatchers: DispatcherProvider,
    private val logger: FoldioLogger,
) : ExternalEditor {

    /**
     * Best-effort write-out hand-off. iOS has no in-place edit-and-write-back
     * without a File Provider extension (ADR-030 §"Future work"), so we present
     * the system share sheet — the user can open the decrypted copy in a
     * write-capable app (Pages, an editor, Files). The edited copy does NOT yet
     * round-trip back into a new Foldio version.
     */
    override suspend fun edit(
        fileId: String,
        versionId: String,
        displayName: String,
        mimeType: String,
        plaintextSize: Long,
    ): EditLaunchResult {
        logger.info(
            tag = TAG,
            message = "external-edit (iOS best-effort hand-off): fileId=$fileId " +
                "versionId=$versionId name=$displayName — true write-back needs the " +
                "File Provider extension (ADR-030); presenting share sheet so a " +
                "write-capable app can take the document",
        )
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
     * `NSDocumentDirectory/external_edit_plaintext/`. Returns the file path, or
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

    /** Path under `NSDocumentDirectory/external_edit_plaintext/<name>`. */
    private fun tempPathFor(displayName: String): String {
        val dir = ensureDir()
        // Prefix with a per-call token so concurrent previews of the same file
        // don't collide, while preserving the extension for UTType resolution.
        val safeName = displayName.substringAfterLast('/').ifEmpty { "file" }
        val token = platform.Foundation.NSUUID().UUIDString()
        return "$dir/${token}_$safeName"
    }

    private fun ensureDir(): String {
        val docs = directoryPath(NSDocumentDirectory)
        val dir = "$docs/$DIR_NAME"
        val manager = NSFileManager.defaultManager
        if (!manager.fileExistsAtPath(dir)) {
            manager.createDirectoryAtPath(
                dir,
                withIntermediateDirectories = true,
                attributes = null,
                error = null,
            )
        }
        return dir
    }

    private fun directoryPath(directory: NSSearchPathDirectory): String {
        val url = NSFileManager.defaultManager.URLForDirectory(
            directory = directory,
            inDomain = NSUserDomainMask,
            appropriateForURL = null,
            create = false,
            error = null,
        )?.path
        return requireNotNull(url) { "iOS directory path unavailable for $directory" }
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
        const val DIR_NAME = "external_edit_plaintext"

        /**
         * Strong references to in-flight QuickLook presentations so ARC doesn't
         * reclaim the data source / delegate before dismissal. Keyed by an
         * opaque token; the delegate's `didDismiss` removes its own entry.
         */
        val retainedPresentations = mutableMapOf<Any, PreviewRetainer>()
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

private fun topMostController(): UIViewController? {
    var vc: UIViewController? = UIApplication.sharedApplication.keyWindow?.rootViewController
    while (vc?.presentedViewController != null) {
        vc = vc.presentedViewController
    }
    return vc
}
