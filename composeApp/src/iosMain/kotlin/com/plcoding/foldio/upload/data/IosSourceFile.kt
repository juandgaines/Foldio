package com.plcoding.foldio.upload.data

import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.core.presentation.filepicker.PickedFile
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
import platform.Foundation.NSFileHandle
import platform.Foundation.NSFileManager
import platform.Foundation.NSFileSize
import platform.Foundation.NSURL
import platform.Foundation.fileHandleForReadingFromURL
import platform.posix.memcpy

/**
 * iOS [SourceFile] backed by an [NSURL] + lazily-opened [NSFileHandle].
 *
 * The picker actual (`FilePicker.ios.kt`) hands us an absolute file path via
 * `PickedFile.reference`; this adapter re-wraps it as `NSURL.fileURLWithPath`
 * and holds the security-scoped access for the entire upload read loop —
 * paired with `stopAccessingSecurityScopedResource()` in [close]. Required
 * for files surfaced from iCloud / "Files" app outside the app sandbox.
 *
 * Random reads go through `seekToOffset:error:` + `readDataUpToLength:error:`
 * (iOS 13+ throwing API). The iOS API may return short reads near EOF, which
 * we honour by returning a `ByteArray` sized to the actual bytes read.
 */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
internal class IosSourceFile(
    absolutePath: String,
    override val displayName: String,
    override val mimeType: String,
    override val length: Long,
) : SourceFile {

    private val url: NSURL = NSURL.fileURLWithPath(absolutePath)
    private val accessing: Boolean = url.startAccessingSecurityScopedResource()
    private val handle: NSFileHandle =
        NSFileHandle.fileHandleForReadingFromURL(url, null)
            ?: throw IllegalStateException("Could not open file handle for $absolutePath")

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
        handle.closeAndReturnError(null)
        if (accessing) {
            url.stopAccessingSecurityScopedResource()
        }
    }
}

/**
 * iOS [SourceFileFactory] — re-opens the absolute file path captured at
 * pick-time. Re-queries `NSFileSize` at open-time as a sanity check against
 * [PickedFile.plaintextSize] from pick-time (covers truncate-after-pick).
 */
@OptIn(ExperimentalForeignApi::class)
internal class IosSourceFileFactory(
    private val dispatchers: DispatcherProvider,
) : SourceFileFactory {

    override suspend fun create(
        picked: PickedFile,
    ): Result<SourceFile, UploadError.SourceUnreadable> = withContext(dispatchers.io) {
        val path = picked.reference
        if (path.isBlank()) {
            return@withContext Result.Failure(
                UploadError.SourceUnreadable(
                    cause = null,
                    detail = "empty reference path",
                ),
            )
        }
        if (!NSFileManager.defaultManager.fileExistsAtPath(path)) {
            return@withContext Result.Failure(
                UploadError.SourceUnreadable(
                    cause = null,
                    detail = "file no longer exists",
                ),
            )
        }
        try {
            val verifiedLength = queryFileSize(path) ?: picked.plaintextSize
            val file = IosSourceFile(
                absolutePath = path,
                displayName = picked.displayName,
                mimeType = picked.mimeType,
                length = verifiedLength,
            )
            Result.Success(file)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.Failure(
                UploadError.SourceUnreadable(cause = e, detail = "open failed"),
            )
        }
    }
}

@OptIn(ExperimentalForeignApi::class)
private fun queryFileSize(path: String): Long? {
    val attrs = NSFileManager.defaultManager.attributesOfItemAtPath(path, null) ?: return null
    return (attrs[NSFileSize] as? Number)?.toLong()
}
