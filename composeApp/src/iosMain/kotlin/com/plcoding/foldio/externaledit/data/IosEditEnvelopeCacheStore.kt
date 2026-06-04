package com.plcoding.foldio.externaledit.data

import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import com.plcoding.foldio.externaledit.domain.EditEnvelopeCacheStore
import com.plcoding.foldio.externaledit.domain.EnvelopeKey
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import platform.Foundation.NSCachesDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSSearchPathDirectory
import platform.Foundation.NSUserDomainMask
import platform.posix.SEEK_END
import platform.posix.fclose
import platform.posix.fopen
import platform.posix.fread
import platform.posix.fseek
import platform.posix.ftell
import platform.posix.fwrite
import platform.posix.remove
import platform.posix.rename
import platform.posix.size_t

/**
 * iOS file-backed [EditEnvelopeCacheStore] (ADR-026). Sibling to
 * [com.plcoding.foldio.downloads.data.IosFileDownloadCacheStore] but
 * deliberately routed under `NSCachesDirectory` instead of
 * `NSDocumentDirectory`.
 *
 * ## Location
 *
 * `NSCachesDirectory/edit_envelope_cache/<fileId>_<versionId>.bin`
 *
 * `NSCachesDirectory` (NOT `NSDocumentDirectory`) because warm-cache bytes
 * are re-derivable from the server's `/download-url` endpoint. iOS may
 * reclaim files under storage pressure — that's the **intended** first
 * line of eviction. The in-app sweeper (TTL + adaptive LRU + min-keep) is
 * a second line that runs on a daily cadence via BGAppRefreshTask.
 *
 * **NOT** excluded from iCloud backup. `NSCachesDirectory` is excluded
 * from backup by default per Apple's File System Programming Guide — we
 * accept that and don't add `NSURLIsExcludedFromBackupKey` (which would
 * be redundant + confusing in code review).
 *
 * Atomic-rename pattern on [write] (temp sibling → POSIX rename) so an
 * editor cancellation racing with the write can't leave a truncated
 * envelope on disk.
 */
@OptIn(ExperimentalForeignApi::class)
internal class IosEditEnvelopeCacheStore(
    private val dispatchers: DispatcherProvider,
) : EditEnvelopeCacheStore {

    override suspend fun write(
        fileId: String,
        versionId: String,
        envelope: ByteArray,
    ): String = withContext(dispatchers.io) {
        val path = pathFor(fileId, versionId)
        val tmp = "$path.tmp"
        val manager = NSFileManager.defaultManager
        if (manager.fileExistsAtPath(tmp)) {
            manager.removeItemAtPath(tmp, null)
        }
        manager.createFileAtPath(tmp, contents = null, attributes = null)
        if (envelope.isNotEmpty()) {
            val file = fopen(tmp, "wb") ?: error("Could not open for write: $tmp")
            try {
                envelope.usePinned { pinned ->
                    val written = fwrite(
                        pinned.addressOf(0),
                        1.convert<size_t>(),
                        envelope.size.convert<size_t>(),
                        file,
                    )
                    require(written.toInt() == envelope.size) {
                        "short write to $tmp: wrote $written of ${envelope.size}"
                    }
                }
            } finally {
                fclose(file)
            }
        }
        require(rename(tmp, path) == 0) {
            "atomic rename failed: $tmp → $path"
        }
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
                val length = ftell(file)
                fseek(file, 0L.convert(), platform.posix.SEEK_SET)
                if (length < 0L) error("ftell failed for $path")
                require(length <= Int.MAX_VALUE.toLong()) {
                    "envelope too large for single-read: $length bytes at $path"
                }
                val intLength = length.toInt()
                if (intLength == 0) return@withContext ByteArray(0)
                val out = ByteArray(intLength)
                val read = out.usePinned { pinned ->
                    fread(
                        pinned.addressOf(0),
                        1.convert<size_t>(),
                        intLength.convert<size_t>(),
                        file,
                    )
                }
                require(read.toInt() == intLength) {
                    "short read from $path: got $read, expected $intLength"
                }
                out
            } finally {
                fclose(file)
            }
        }

    override suspend fun existsOnDisk(fileId: String, versionId: String): Boolean =
        withContext(dispatchers.io) {
            NSFileManager.defaultManager.fileExistsAtPath(pathFor(fileId, versionId))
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
        withContext(dispatchers.io + NonCancellable) {
            remove(pathFor(fileId, versionId))
            Unit
        }

    override suspend fun deleteByFileId(fileId: String): Unit =
        withContext(dispatchers.io + NonCancellable) {
            val dir = ensureDir()
            val manager = NSFileManager.defaultManager
            val contents = manager.contentsOfDirectoryAtPath(dir, error = null)
            val prefix = "${fileId}_"
            contents
                ?.filterIsInstance<String>()
                ?.filter { it.startsWith(prefix) && it.endsWith(BIN_SUFFIX) }
                ?.forEach { remove("$dir/$it") }
            Unit
        }

    override suspend fun deleteAll(): Unit = withContext(dispatchers.io + NonCancellable) {
        val dir = ensureDir()
        val manager = NSFileManager.defaultManager
        val contents = manager.contentsOfDirectoryAtPath(dir, error = null)
        contents?.filterIsInstance<String>()?.forEach { name ->
            remove("$dir/$name")
        }
        Unit
    }

    override suspend fun listOnDiskKeys(): Set<EnvelopeKey> = withContext(dispatchers.io) {
        val dir = ensureDir()
        val manager = NSFileManager.defaultManager
        val contents = manager.contentsOfDirectoryAtPath(dir, error = null)
        contents
            ?.filterIsInstance<String>()
            ?.filter { it.endsWith(BIN_SUFFIX) }
            ?.mapNotNull { parseFileName(it) }
            ?.toSet()
            ?: emptySet()
    }

    private fun pathFor(fileId: String, versionId: String): String {
        val dir = ensureDir()
        return "$dir/${fileId}_$versionId.bin"
    }

    private fun ensureDir(): String {
        val caches = directoryPath(NSCachesDirectory)
        val dir = "$caches/$DIR_NAME"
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

    private fun parseFileName(name: String): EnvelopeKey? {
        val stripped = name.removeSuffix(BIN_SUFFIX)
        val sep = stripped.indexOf('_')
        if (sep <= 0 || sep == stripped.lastIndex) return null
        return EnvelopeKey(
            fileId = stripped.substring(0, sep),
            versionId = stripped.substring(sep + 1),
        )
    }

    private companion object {
        const val DIR_NAME = "edit_envelope_cache"
        const val SCHEME = "file://"
        const val BIN_SUFFIX = ".bin"
    }
}
