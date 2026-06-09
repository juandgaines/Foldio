package com.plcoding.foldio.upload.data

import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.withContext
import platform.Foundation.NSDate
import platform.Foundation.NSFileManager
import platform.Foundation.NSFileModificationDate
import platform.Foundation.NSURL
import platform.Foundation.NSUserDomainMask
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSSearchPathDirectory
import platform.Foundation.timeIntervalSince1970
import platform.posix.SEEK_END
import platform.posix.SEEK_SET
import platform.posix.fclose
import platform.posix.fopen
import platform.posix.fread
import platform.posix.fseek
import platform.posix.ftell
import platform.posix.fwrite
import platform.posix.remove
import platform.posix.size_t

/**
 * iOS file-backed [TempCipherStore]. Replaces [InMemoryTempCipherStore]
 * on the iOS production binding for the same reason as the Android
 * counterpart: R5.2c's BGTask handler resumes uploads after process
 * death and needs the chunks to actually be on disk.
 *
 * ## Location
 *
 * Under `NSDocumentDirectory/upload_temp_cipher/<uploadId>.bin`.
 *
 * NOT `NSCachesDirectory` even though the original [TempCipherStore]
 * KDoc suggested `NSTemporaryDirectory` — iOS can reclaim caches under
 * storage pressure or between launches, which would invalidate mid-flight
 * uploads. `NSDocumentDirectory` is app-private and only our own [delete]
 * (or app uninstall) removes content. Excluded from iCloud backup via the
 * `NSURLIsExcludedFromBackupKey` resource value set in [allocate].
 *
 * Handle format: `file://<absoluteFilePath>` — same as Android so the
 * common [UploadRepositoryImpl] doesn't branch on platform.
 *
 * ## IO backend
 *
 * Uses POSIX `fopen` / `fread` / `fwrite` / `fseek` instead of
 * `NSFileHandle`. The throwing NSFileHandle variants (iOS 13+) have
 * fragile cinterop bindings; POSIX is stable, well-tested, and fast
 * enough for chunk-sized reads/writes (5 MiB default chunk).
 */
@OptIn(ExperimentalForeignApi::class)
internal class IosFileTempCipherStore(
    private val dispatchers: DispatcherProvider,
) : TempCipherStore {

    override suspend fun allocate(uploadId: String): String = withContext(dispatchers.io) {
        val dir = ensureDir()
        val path = "$dir/$uploadId.bin"
        val manager = NSFileManager.defaultManager
        if (manager.fileExistsAtPath(path)) {
            manager.removeItemAtPath(path, null)
        }
        manager.createFileAtPath(path, contents = null, attributes = null)
        // Exclude from iCloud backup — the temp cipher blob is per-device
        // ephemeral state, must never leave the device.
        NSURL.fileURLWithPath(path)
            .setResourceValue(true, forKey = "NSURLIsExcludedFromBackupKey", error = null)
        "$SCHEME$path"
    }

    override suspend fun append(handle: String, bytes: ByteArray): Unit =
        withContext(dispatchers.io) {
            val path = handleToPath(handle)
            val file = fopen(path, "ab")
                ?: error("Could not open for append: $path")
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

    override suspend fun read(handle: String, offset: Long, length: Int): ByteArray =
        withContext(dispatchers.io) {
            val path = handleToPath(handle)
            val file = fopen(path, "rb")
                ?: error("Could not open for read: $path")
            try {
                require(fseek(file, offset.convert(), SEEK_SET) == 0) {
                    "seek($offset) failed for $path"
                }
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
                    "short read from $path at offset $offset: got $read, expected $length"
                }
                out
            } finally {
                fclose(file)
            }
        }

    override suspend fun size(handle: String): Long = withContext(dispatchers.io) {
        val path = handleToPath(handle)
        val file = fopen(path, "rb") ?: error("Could not open for size: $path")
        try {
            fseek(file, 0L.convert(), SEEK_END)
            ftell(file)
        } finally {
            fclose(file)
        }
    }

    override suspend fun delete(handle: String): Unit = withContext(dispatchers.io) {
        val path = runCatching { handleToPath(handle) }.getOrNull() ?: return@withContext
        // Idempotent — POSIX remove returns -1 if missing, which we ignore.
        remove(path)
        Unit
    }

    override suspend fun listHandles(): List<String> = withContext(dispatchers.io) {
        val docs = directoryPath(NSDocumentDirectory)
        val dir = "$docs/$DIR_NAME"
        val manager = NSFileManager.defaultManager
        if (!manager.fileExistsAtPath(dir)) return@withContext emptyList()
        val names = manager.contentsOfDirectoryAtPath(dir, error = null) ?: return@withContext emptyList()
        names.mapNotNull { entry ->
            (entry as? String)?.takeIf { it.endsWith(".bin") }?.let { "$SCHEME$dir/$it" }
        }
    }

    override suspend fun lastModifiedEpochMs(handle: String): Long? = withContext(dispatchers.io) {
        val path = runCatching { handleToPath(handle) }.getOrNull() ?: return@withContext null
        val attrs = NSFileManager.defaultManager.attributesOfItemAtPath(path, error = null)
            ?: return@withContext null
        val date = attrs[NSFileModificationDate] as? NSDate ?: return@withContext null
        (date.timeIntervalSince1970 * 1000.0).toLong()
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

    private fun handleToPath(handle: String): String {
        require(handle.startsWith(SCHEME)) {
            "handle does not look like an IosFileTempCipherStore path: $handle"
        }
        return handle.removePrefix(SCHEME)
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
        const val DIR_NAME = "upload_temp_cipher"
        const val SCHEME = "file://"
    }
}
