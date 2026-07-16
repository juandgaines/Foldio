package com.plcoding.foldio.upload.data

import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.core.presentation.filepicker.PickedFile
import com.plcoding.foldio.core.presentation.filepicker.ScopedUrlRegistry
import com.plcoding.foldio.upload.domain.SourceFile
import com.plcoding.foldio.upload.domain.SourceFileFactory
import com.plcoding.foldio.upload.domain.UploadError
import kotlinx.cinterop.BetaInteropApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ObjCObjectVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import platform.Foundation.NSData
import platform.Foundation.NSError
import platform.Foundation.NSFileCoordinator
import platform.Foundation.NSFileCoordinatorReadingForUploading
import platform.Foundation.NSFileHandle
import platform.Foundation.NSFileManager
import platform.Foundation.NSFileSize
import platform.Foundation.NSURL
import platform.Foundation.fileHandleForReadingFromURL
import platform.posix.memcpy

/**
 * iOS [SourceFile] over an already-open [NSFileHandle].
 *
 * The handle is opened by [IosSourceFileFactory] inside an
 * `NSFileCoordinator` accessor block, so by the time it reaches here it
 * refers to a stable snapshot of the picked file and needs no further
 * security-scoped access — see the factory KDoc.
 *
 * Random reads go through `seekToOffset:error:` + `readDataUpToLength:error:`
 * (iOS 13+ throwing API). The iOS API may return short reads near EOF, which
 * we honour by returning a `ByteArray` sized to the actual bytes read.
 */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
internal class IosSourceFile(
    private val handle: NSFileHandle,
    override val displayName: String,
    override val mimeType: String,
    override val length: Long,
) : SourceFile {

    override suspend fun readChunk(offset: Long, length: Int): ByteArray {
        memScoped {
            val errPtr = alloc<ObjCObjectVar<NSError?>>()
            val seeked = handle.seekToOffset(offset.convert(), errPtr.ptr)
            if (!seeked) {
                throw IllegalStateException(
                    "seekToOffset failed: ${errPtr.value?.localizedDescription ?: "unknown"}",
                )
            }
        }
        val data: NSData = memScoped {
            val errPtr = alloc<ObjCObjectVar<NSError?>>()
            handle.readDataUpToLength(length.convert(), errPtr.ptr)
                ?: throw IllegalStateException(
                    "readDataUpToLength failed: ${errPtr.value?.localizedDescription ?: "unknown"}",
                )
        }
        val readSize = data.length.toInt()
        if (readSize == 0) return ByteArray(0)
        val out = ByteArray(readSize)
        out.usePinned { pinned ->
            memcpy(pinned.addressOf(0), data.bytes, readSize.convert())
        }
        return out
    }

    override fun close() {
        // closeAndReturnError throws NSError on failure; we ignore close
        // errors per Foundation convention (the handle is going away anyway).
        // Closing drops the last reference to the coordinator's snapshot,
        // which it already unlinked — that is what frees the bytes.
        handle.closeAndReturnError(null)
    }
}

/**
 * Seam over `NSFileCoordinator.coordinateReadingItemAtURL`.
 *
 * Exists because file coordination needs `filecoordinationd`, which a bare
 * `test.kexe` unit-test host cannot reach ("Couldn't communicate with a
 * helper application"). The real coordinator is therefore only exercised on
 * device / in a hosted app; this seam lets `iosTest` pin the contract that
 * matters — the read IS coordinated, with `.forUploading`, and the file
 * descriptor is opened against the URL the accessor hands back.
 *
 * Returns `null` on success, or the coordinator's `localizedDescription`.
 */
internal fun interface CoordinatedRead {
    operator fun invoke(url: NSURL, options: ULong, accessor: (NSURL?) -> Unit): String?
}

@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
private fun coordinateReadWithFileCoordinator(
    url: NSURL,
    options: ULong,
    accessor: (NSURL?) -> Unit,
): String? = memScoped {
    val errPtr = alloc<ObjCObjectVar<NSError?>>()
    NSFileCoordinator(filePresenter = null).coordinateReadingItemAtURL(
        url = url,
        options = options,
        error = errPtr.ptr,
        byAccessor = accessor,
    )
    errPtr.value?.localizedDescription
}

/**
 * iOS [SourceFileFactory] — resolves the pick token back to the scope-carrying
 * `NSURL` and opens it under file coordination.
 *
 * Two rules make Files-app imports work, and both are load-bearing:
 *
 * 1. **Never rebuild the URL from a path.** "Security-scoped URLs have state
 *    that round tripping via a string does not preserve" (Apple DTS, forum
 *    685599). `PickedFile.reference` therefore carries a
 *    [ScopedUrlRegistry] token, and the original object is what we open.
 * 2. **Read under `NSFileCoordinator` with `.forUploading`.** The picker
 *    accepts `UTTypeItem` from any provider, so Dropbox / Drive / iCloud
 *    placeholders all arrive here; a coordinated read is what triggers the
 *    provider's `startProvidingItem` and materialises the bytes.
 *    (`startDownloadingUbiquitousItem` is iCloud-only and would silently
 *    yield 0-byte uploads for every other provider.) Coordination also
 *    snapshots the file, so a source edited mid-upload cannot produce a blob
 *    whose chunk 40 comes from a different version than chunk 1.
 *
 * `.forUploading` explicitly supports outliving the accessor block: "you may
 * upload the document outside the accessor block… open a file descriptor to
 * the file… within the accessor block. The file coordinator unlinks the file
 * after the block returns." We open the handle inside the block; the open
 * descriptor keeps the snapshot's bytes alive until [IosSourceFile.close].
 *
 * The lease therefore only has to span this call: the sandbox gates
 * path-resolution (`open`), not reads against an fd already held — the same
 * property Apple's own unlink-after-the-block guarantee depends on, and
 * `.forUploading` hands back a local snapshot, so the fd is never a
 * provider-backed handle. No lease spans the encryption pass, so a 50-file
 * batch cannot exhaust the system's limited scoped-URL slots.
 */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
internal class IosSourceFileFactory(
    private val dispatchers: DispatcherProvider,
    private val registry: ScopedUrlRegistry = ScopedUrlRegistry.shared,
    private val startAccess: (NSURL) -> Boolean = {
        it.startAccessingSecurityScopedResource()
    },
    private val stopAccess: (NSURL) -> Unit = {
        it.stopAccessingSecurityScopedResource()
    },
    private val coordinateRead: CoordinatedRead = CoordinatedRead(
        ::coordinateReadWithFileCoordinator,
    ),
) : SourceFileFactory {

    override suspend fun create(
        picked: PickedFile,
    ): Result<SourceFile, UploadError.SourceUnreadable> = withContext(dispatchers.io) {
        val token = picked.reference
        if (token.isBlank()) {
            return@withContext Result.Failure(
                UploadError.SourceUnreadable(cause = null, detail = "empty reference"),
            )
        }
        val url = registry.resolve(token)
            ?: return@withContext Result.Failure(
                UploadError.SourceUnreadable(
                    cause = null,
                    // Reachable only across a process restart — the registry
                    // never evicts. A durable bookmark is the fix, not a path.
                    detail = "picked URL is no longer registered",
                ),
            )
        try {
            openCoordinated(url = url, picked = picked)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.Failure(
                UploadError.SourceUnreadable(cause = e, detail = "open failed"),
            )
        }
    }

    /**
     * `byAccessor` is a synchronous blocking lambda — the caller already
     * confines this to `dispatchers.io`.
     */
    private fun openCoordinated(
        url: NSURL,
        picked: PickedFile,
    ): Result<SourceFile, UploadError.SourceUnreadable> {
        // A `false` return does NOT mean failure: URLs already inside our own
        // container (e.g. re-picking a Foldio export from Files) are simply
        // not security-scoped and need no lease. It only tells us whether a
        // lease must be balanced, and sharpens the error text if the open
        // then fails. Failing hard here would break in-container picks.
        val scopeGranted = startAccess(url)
        try {
            var handle: NSFileHandle? = null
            var openError: String? = null
            var length: Long = picked.plaintextSize

            val coordinateError = coordinateRead(
                url,
                NSFileCoordinatorReadingForUploading,
            ) { coordinatedUrl ->
                // `.forUploading` may hand back a snapshot at a different URL;
                // reading the original would defeat the snapshot.
                val target = coordinatedUrl ?: url
                memScoped {
                    val openErrPtr = alloc<ObjCObjectVar<NSError?>>()
                    val opened = NSFileHandle.fileHandleForReadingFromURL(
                        target,
                        openErrPtr.ptr,
                    )
                    if (opened == null) {
                        openError = openErrPtr.value?.localizedDescription
                            ?: "unknown error"
                    } else {
                        handle = opened
                        // Size of the snapshot we will actually read, which
                        // may differ from the pick-time size.
                        queryFileSize(target)?.let { length = it }
                    }
                }
            }

            val openedHandle = handle
            if (openedHandle == null) {
                return Result.Failure(
                    UploadError.SourceUnreadable(
                        cause = null,
                        detail = buildDetail(
                            scopeGranted = scopeGranted,
                            reason = openError
                                ?: coordinateError
                                ?: "file coordinator returned no URL",
                        ),
                    ),
                )
            }
            return Result.Success(
                IosSourceFile(
                    handle = openedHandle,
                    displayName = picked.displayName,
                    mimeType = picked.mimeType,
                    length = length,
                ),
            )
        } finally {
            // Balance the lease as soon as the descriptor is open. Unbalanced
            // `stop` calls are a bug, hence the guard.
            if (scopeGranted) {
                stopAccess(url)
            }
        }
    }
}

/**
 * Distinguishes permission-denied from no-such-file, which a bare
 * "Could not read the selected file" cannot.
 */
private fun buildDetail(scopeGranted: Boolean, reason: String): String =
    "scopeGranted=$scopeGranted; $reason"

@OptIn(ExperimentalForeignApi::class)
private fun queryFileSize(url: NSURL): Long? {
    val path = url.path ?: return null
    val attrs = NSFileManager.defaultManager.attributesOfItemAtPath(path, null) ?: return null
    return (attrs[NSFileSize] as? Number)?.toLong()
}
