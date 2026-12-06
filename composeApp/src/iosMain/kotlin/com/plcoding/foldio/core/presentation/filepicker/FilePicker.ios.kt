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

/**
 * R5.2d iOS multi-file picker (AC-R5-2d-013..017).
 *
 * Wraps `UIDocumentPickerViewController` with `allowsMultipleSelection = true`
 * and `UTType.item` (all file types). The delegate routes the returned
 * `NSURL` list through the shared common-side [mapMultiPickToResult] mapper
 * after wrapping each per-URL metadata resolution in
 * [resolvePickedFileFromUrl] — that function owns the security-scoped
 * resource start/stop discipline (each lease paired with its own
 * `try/finally` so a partial failure cannot leak `NSFileHandle`s,
 * AC-R5-2d-015) and the path / attribute / mime resolution.
 *
 * `takePersistGrant` is a no-op here: iOS grants scope on the `NSURL` object
 * rather than via a separate persist call. Each picked URL is registered in
 * [ScopedUrlRegistry] and `PickedFile.reference` carries the resulting token,
 * so `IosSourceFileFactory` opens the scope-intact object rather than a
 * reconstructed, scope-less one.
 *
 * Over-cap (>`MAX_BATCH_FILES`) handling: the shared mapper short-circuits
 * to [PickResult.BatchTooLarge] BEFORE invoking either lambda, so no
 * security-scoped resource is ever leased for over-cap picks
 * (AC-R5-2d-016).
 */
@OptIn(ExperimentalForeignApi::class)
@Composable
actual fun rememberMultiFilePickerLauncher(
    onResult: (PickResult) -> Unit,
): FilePickerLauncher {
    val delegateHolder = remember { MultiDelegateHolder() }
    DisposableEffect(onResult) {
        delegateHolder.delegate = MultiDocumentPickerDelegate(onResult)
        onDispose { delegateHolder.delegate = null }
    }
    return remember(delegateHolder) {
        FilePickerLauncher(launchAction = {
            val delegate = delegateHolder.delegate ?: return@FilePickerLauncher
            val picker = UIDocumentPickerViewController(
                forOpeningContentTypes = listOf(UTTypeItem),
            )
            picker.allowsMultipleSelection = true
            picker.delegate = delegate
            topMostController()?.presentViewController(
                picker,
                animated = true,
                completion = null,
            )
        })
    }
}

private class MultiDelegateHolder {
    var delegate: MultiDocumentPickerDelegate? = null
}

@OptIn(ExperimentalForeignApi::class)
private class MultiDocumentPickerDelegate(
    private val onResult: (PickResult) -> Unit,
) : NSObject(), UIDocumentPickerDelegateProtocol {

    override fun documentPicker(
        controller: UIDocumentPickerViewController,
        didPickDocumentsAtURLs: List<*>,
    ) {
        val urls = didPickDocumentsAtURLs.filterIsInstance<NSURL>()
        val result = mapMultiPickToResult(
            uris = urls,
            // iOS has no separate persist call — scope rides on the NSURL
            // object, which `makeReference` below hands to the registry.
            takePersistGrant = { /* no iOS analog */ },
            resolveMetadata = { url ->
                resolvePickedFileFromUrl(
                    url = url,
                    startAccess = { it.startAccessingSecurityScopedResource() },
                    stopAccess = { it.stopAccessingSecurityScopedResource() },
                    resolvePath = { it.path },
                    resolveAttrs = { path ->
                        NSFileManager.defaultManager.attributesOfItemAtPath(path, null)
                    },
                    resolveDisplayName = { it.lastPathComponent },
                    resolveMime = { ext -> inferMimeFromExtension(ext) },
                    makeReference = { ScopedUrlRegistry.shared.register(it) },
                )
            },
        )
        onResult(result)
    }

    override fun documentPickerWasCancelled(
        controller: UIDocumentPickerViewController,
    ) {
        onResult(PickResult.Cancelled)
    }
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
        // Picker-side access is short-lived: only long enough to stat the file.
        // The scope itself travels to the factory on the NSURL object via
        // ScopedUrlRegistry, which takes its own lease for the read.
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
                        // The URL object, not its path: the security scope does
                        // not survive a round trip through a string.
                        reference = ScopedUrlRegistry.shared.register(url),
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

// ---------------------------------------------------------------------------
// Pure, testable per-URL metadata resolver. Extracted from the multi-file
// delegate so iosTest can:
//
//  1. Verify scoped-resource discipline: every `startAccess` returning `true`
//     is paired with a matching `stopAccess` even when path / attrs resolution
//     fails mid-way. The fake passed by the test records start/stop calls and
//     asserts the pair count for each URL.
//  2. Verify the metadata-failure-mid-list path: when [resolveAttrs] returns
//     null for a single URL, [resolvePickedFileFromUrl] returns null for that
//     URL only (caller — `mapMultiPickToResult` — skips it and continues
//     with the siblings). The scoped-resource lease for the failing URL is
//     stopped before this function returns.
//
// We deliberately do NOT fake `UIDocumentPickerViewController` itself —
// driving a real `UIDocumentPickerDelegateProtocol` from a unit test is
// out of scope and provides no extra coverage beyond what these lambda
// seams expose.
// ---------------------------------------------------------------------------

/**
 * Resolve a single picked URL to a [PickedFile] under iOS security-scoped
 * resource discipline.
 *
 * Contract:
 *  - [startAccess] is called exactly once. If it returns `false`, the
 *    function returns `null` and [stopAccess] is NOT called (nothing was
 *    leased).
 *  - If [startAccess] returns `true`, [stopAccess] is called exactly once
 *    in a `finally` block — including the paths where [resolvePath] /
 *    [resolveAttrs] / [resolveDisplayName] return null or [resolveAttrs]
 *    throws. This is the property the tests assert against (AC-R5-2d-015
 *    "no NSFileHandle leak even on partial failure").
 *  - Returns `null` (signalling the caller should skip this URL but
 *    continue the batch) when path is empty / attrs are unreadable /
 *    display name is missing. Returns a [PickedFile] on the happy path.
 *  - [makeReference] produces the value stored in [PickedFile.reference].
 *    Production passes [ScopedUrlRegistry.register] so the scope-carrying
 *    `NSURL` object reaches the factory. It MUST NOT be the path — the
 *    security scope does not survive a string round trip, which is what
 *    broke Files-app imports before this seam existed. It is called only
 *    once every other field has resolved, so a skipped URL never registers.
 *
 * The size lookup uses the same `NSFileSize` key the production accessor
 * keys against, so a test-only fake `attrs` map populated with `NSFileSize`
 * stays round-trip compatible with what the real `NSFileManager` returns.
 *
 * Mime resolution defaults to `application/octet-stream` (the existing
 * R5.2a fallback) when [resolveMime] returns null.
 */
internal fun <T : Any> resolvePickedFileFromUrl(
    url: T,
    startAccess: (T) -> Boolean,
    stopAccess: (T) -> Unit,
    resolvePath: (T) -> String?,
    resolveAttrs: (String) -> Map<Any?, *>?,
    resolveDisplayName: (T) -> String?,
    resolveMime: (String?) -> String?,
    makeReference: (T) -> String,
): PickedFile? {
    val accessing = startAccess(url)
    if (!accessing) return null
    try {
        val path = resolvePath(url)
        if (path.isNullOrEmpty()) return null
        val attrs = resolveAttrs(path) ?: return null
        val size = (attrs[NSFileSize] as? Number)?.toLong() ?: 0L
        val displayName = resolveDisplayName(url)
        if (displayName.isNullOrEmpty()) return null
        // displayName may not include an extension (e.g. an extensionless file
        // from iCloud Drive); fall back to FALLBACK_MIME in that case.
        val ext = displayName.substringAfterLast('.', missingDelimiterValue = "")
        val mime = resolveMime(ext.ifEmpty { null }) ?: FALLBACK_MIME
        return PickedFile(
            reference = makeReference(url),
            mimeType = mime,
            plaintextSize = size,
            displayName = displayName,
        )
    } finally {
        stopAccess(url)
    }
}
