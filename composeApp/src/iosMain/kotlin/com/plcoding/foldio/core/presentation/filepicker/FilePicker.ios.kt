package com.plcoding.foldio.core.presentation.filepicker

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSFileManager
import platform.Foundation.NSFileSize
import platform.Foundation.NSURL
import platform.UIKit.UIApplication
import platform.UIKit.UIDocumentPickerViewController
import platform.UIKit.UIDocumentPickerDelegateProtocol
import platform.UIKit.UIViewController
import platform.UniformTypeIdentifiers.UTType
import platform.UniformTypeIdentifiers.UTTypeItem
import platform.darwin.NSObject

actual class FilePickerLauncher internal constructor(
    private val launchAction: () -> Unit,
) {
    actual fun launch() {
        launchAction()
    }
}

@OptIn(ExperimentalForeignApi::class)
@Composable
actual fun rememberFilePickerLauncher(
    onResult: (PickResult) -> Unit,
): FilePickerLauncher {
    // Hold delegate in a stable container so its ObjC reference survives across
    // recompositions for the duration of the picker presentation. The picker
    // view controller keeps a weak ref to its delegate (Apple convention), so
    // letting it get GC'd between `launch()` and the delegate callback would
    // silently drop the result.
    val delegateHolder = remember { DelegateHolder() }
    DisposableEffect(onResult) {
        delegateHolder.delegate = DocumentPickerDelegate(onResult)
        onDispose { delegateHolder.delegate = null }
    }
    return remember(delegateHolder) {
        FilePickerLauncher(launchAction = {
            val delegate = delegateHolder.delegate ?: return@FilePickerLauncher
            val picker = UIDocumentPickerViewController(
                forOpeningContentTypes = listOf(UTTypeItem),
            )
            picker.allowsMultipleSelection = false
            picker.delegate = delegate
            topMostController()?.presentViewController(
                picker,
                animated = true,
                completion = null,
            )
        })
    }
}

private class DelegateHolder {
    var delegate: DocumentPickerDelegate? = null
}

private fun topMostController(): UIViewController? {
    var vc: UIViewController? = UIApplication.sharedApplication.keyWindow?.rootViewController
    while (vc?.presentedViewController != null) {
        vc = vc.presentedViewController
    }
    return vc
}

@OptIn(ExperimentalForeignApi::class)
private class DocumentPickerDelegate(
    private val onResult: (PickResult) -> Unit,
) : NSObject(), UIDocumentPickerDelegateProtocol {

    override fun documentPicker(
        controller: UIDocumentPickerViewController,
        didPickDocumentsAtURLs: List<*>,
    ) {
        val url = didPickDocumentsAtURLs.firstOrNull() as? NSURL
        if (url == null) {
            onResult(PickResult.Cancelled)
            return
        }
        // Picker-side security-scoped access is short-lived: we only need it
        // long enough to stat the file. The SourceFile actual takes its own
        // start/stop pair for the upload read loop.
        val accessing = url.startAccessingSecurityScopedResource()
        try {
            val path = url.path
            if (path.isNullOrEmpty()) {
                onResult(PickResult.Unreadable("Picked file has no accessible path"))
                return
            }
            val fileManager = NSFileManager.defaultManager
            if (!fileManager.fileExistsAtPath(path)) {
                onResult(PickResult.Unreadable("File no longer exists"))
                return
            }
            val attrs = fileManager.attributesOfItemAtPath(path, null)
            if (attrs == null) {
                onResult(PickResult.Unreadable("Could not read file attributes"))
                return
            }
            val size = (attrs[NSFileSize] as? Number)?.toLong() ?: 0L
            val displayName = url.lastPathComponent
            if (displayName.isNullOrEmpty()) {
                onResult(PickResult.Unreadable("Picked file has no name"))
                return
            }
            val mime = inferMimeFromExtension(url.pathExtension) ?: FALLBACK_MIME
            onResult(
                PickResult.Picked(
                    PickedFile(
                        reference = path,
                        mimeType = mime,
                        plaintextSize = size,
                        displayName = displayName,
                    ),
                ),
            )
        } finally {
            if (accessing) {
                url.stopAccessingSecurityScopedResource()
            }
        }
    }

    override fun documentPickerWasCancelled(
        controller: UIDocumentPickerViewController,
    ) {
        onResult(PickResult.Cancelled)
    }
}

@OptIn(ExperimentalForeignApi::class)
private fun inferMimeFromExtension(ext: String?): String? {
    if (ext.isNullOrEmpty()) return null
    val uti = UTType.typeWithFilenameExtension(ext) ?: return null
    return uti.preferredMIMEType
}

private const val FALLBACK_MIME = "application/octet-stream"
