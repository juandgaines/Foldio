package com.plcoding.foldio.downloads.data

import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSSearchPathDirectory
import platform.Foundation.NSURL
import platform.Foundation.NSUserDomainMask
import platform.posix.SEEK_END
import platform.posix.fclose
import platform.posix.fopen
import platform.posix.fread
import platform.posix.fseek
import platform.posix.ftell
import platform.posix.fwrite
import platform.posix.remove
import platform.posix.size_t

/**
 * iOS file-backed [DownloadCacheStore] (R5.4 / ADR-019). Mirrors
 * [com.plcoding.foldio.upload.data.IosFileTempCipherStore] but persists
 * completed downloads.
 *
 * ## Location
 *
 * `NSDocumentDirectory/download_cipher_cache/<fileId>_<versionId>.bin`.
 *
 * `NSDocumentDirectory` (NOT `NSCachesDirectory`/`NSTemporaryDirectory`)
 * because iOS reclaims caches under storage pressure, which would silently
 * evict an offline file (CLAUDE.md §Offline). Excluded from iCloud backup via
 * `NSURLIsExcludedFromBackupKey`. Same `file://<absolute path>` handle shape as
 * Android so the common repository never branches on platform.
 *
 * Uses POSIX `fopen`/`fread`/`fwrite` for the same reason as the upload-side
 * iOS store: the throwing `NSFileHandle` cinterop bindings are fragile.
 */
@OptIn(ExperimentalForeignApi::class)
internal class IosFileDownloadCacheStore(
    private val dispatchers: DispatcherProvider,
) : DownloadCacheStore {

    override suspend fun write(
        fileId: String,
        versionId: String,
        envelope: ByteArray,
    ): String = withContext(dispatchers.io) {
        val path = pathFor(fileId, versionId)
        val manager = NSFileManager.defaultManager
        if (manager.fileExistsAtPath(path)) {
            manager.removeItemAtPath(path, null)
        }
        manager.createFileAtPath(path, contents = null, attributes = null)
        if (envelope.isNotEmpty()) {
            val file = fopen(path, "wb") ?: error("Could not open for write: $path")
            try {
                envelope.usePinned { pinned ->
                    val written = fwrite(
                        pinned.addressOf(0),
                        1.convert<size_t>(),
                        envelope.size.convert<size_t>(),
                        file,
                    )
                    require(written.toInt() == envelope.size) {
                        "short write to $path: wrote $written of ${envelope.size}"
                    }
                }
            } finally {
                fclose(file)
            }
        }
        // Exclude from iCloud backup — per-device offline cache, must not sync.
        NSURL.fileURLWithPath(path)
            .setResourceValue(true, forKey = "NSURLIsExcludedFromBackupKey", error = null)
        "$SCHEME$path"
    }

    override suspend fun read(fileId: String, versionId: String): ByteArray? =
        withContext(dispatchers.io) {
            val path = pathFor(fileId, versionId)
            if (!NSFileManager.defaultManager.fileExistsAtPath(path)) {
                return@withContext null
            }
            val file = fopen(path, "rb") ?: return@withContext null
            try {
                fseek(file, 0L.convert(), SEEK_END)
                val length = ftell(file).toInt()
                fseek(file, 0L.convert(), platform.posix.SEEK_SET)
                if (length == 0) return@withContext ByteArray(0)
                val out = ByteArray(length)
                val read = out.usePinned { pinned ->
                    fread(
                        pinned.addressOf(0),
                        1.convert<size_t>(),
                        length.convert<size_t>(),
                        file,
                    )
                }
                require(read.toInt() == length) {
                    "short read from $path: got $read, expected $length"
                }
                out
            } finally {
                fclose(file)
            }
        }

    override suspend fun size(fileId: String, versionId: String): Long? =
        withContext(dispatchers.io) {
            val path = pathFor(fileId, versionId)
            if (!NSFileManager.defaultManager.fileExistsAtPath(path)) {
                return@withContext null
            }
            val file = fopen(path, "rb") ?: return@withContext null
            try {
                fseek(file, 0L.convert(), SEEK_END)
                ftell(file)
            } finally {
                fclose(file)
            }
        }

    override suspend fun delete(fileId: String, versionId: String): Unit =
        // NonCancellable so eviction cleanup completes even if the caller's
        // coroutine is cancelled mid-evict — otherwise the file could persist
        // after the Room row is deleted, leaving the two stores inconsistent.
        // Matches AndroidFileDownloadCacheStore.delete.
        withContext(dispatchers.io + NonCancellable) {
            remove(pathFor(fileId, versionId))
            Unit
        }

    private fun pathFor(fileId: String, versionId: String): String {
        val dir = ensureDir()
        return "$dir/${fileId}_$versionId.bin"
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

    private companion object {
        const val DIR_NAME = "download_cipher_cache"
        const val SCHEME = "file://"
    }
}
