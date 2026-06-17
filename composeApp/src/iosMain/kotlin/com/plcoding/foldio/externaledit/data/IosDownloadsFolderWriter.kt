package com.plcoding.foldio.externaledit.data

import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import com.plcoding.foldio.core.logging.FoldioLogger
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSSearchPathDirectory
import platform.Foundation.NSUserDomainMask
import platform.Foundation.NSUUID
import platform.posix.FILE
import platform.posix.fclose
import platform.posix.fopen
import platform.posix.fwrite
import platform.posix.remove
import platform.posix.rename
import platform.posix.size_t

/**
 * Writes the FINISHED plaintext of a #298 export into `Documents/Downloads/` so it
 * appears in Files → On My iPhone → Foldio → Downloads (needs `UIFileSharingEnabled`
 * + `LSSupportsOpeningDocumentsInPlace`). iOS analog of Android's DownloadsFolderWriter;
 * holds only finished plaintext (the ciphertext temp lives under ApplicationSupport,
 * not Files-exposed). [writeStreaming] writes chunk-by-chunk to a `.partial` sibling,
 * fsyncs via `fclose`, then atomically renames — bounded RAM + no truncated file on a
 * mid-write crash. A name clash de-duplicates to `name (1).ext`. Never logs plaintext.
 */
@OptIn(ExperimentalForeignApi::class)
internal class IosDownloadsFolderWriter(
    private val dispatchers: DispatcherProvider,
    private val logger: FoldioLogger,
) : ExportPlaintextSink {

    // Serializes the collision-check → rename publish so two concurrent exports
    // sharing a displayName can't both resolve the same free path and clobber.
    private val publishLock = Mutex()

    override suspend fun writeStreaming(
        displayName: String,
        produce: suspend (appender: suspend (buf: ByteArray, len: Int) -> Unit) -> Unit,
    ): String? = withContext(dispatchers.io) {
        val dir = ensureDownloadsDir()
        val safeName = displayName.substringAfterLast('/').ifEmpty { "file" }
        // Name-independent temp; the collision-free final name is chosen under
        // publishLock at rename time so concurrent same-name exports don't race.
        val tmpPath = "$dir/.${NSUUID().UUIDString()}.partial"

        val manager = NSFileManager.defaultManager
        if (manager.fileExistsAtPath(tmpPath)) manager.removeItemAtPath(tmpPath, null)
        manager.createFileAtPath(tmpPath, contents = null, attributes = null)
        val file: CPointer<FILE> = fopen(tmpPath, "wb")
            ?: run {
                logger.warn(tag = TAG, message = "export: could not open Downloads temp for $safeName")
                return@withContext null
            }

        var written = 0L
        try {
            produce { buf, len ->
                if (len > 0) {
                    val n = buf.usePinned { pinned ->
                        fwrite(pinned.addressOf(0), 1.convert<size_t>(), len.convert<size_t>(), file)
                    }
                    require(n.toLong() == len.toLong()) {
                        "short write to Downloads temp: wrote $n of $len"
                    }
                    written += len
                }
            }
        } catch (e: CancellationException) {
            fclose(file)
            remove(tmpPath)
            throw e
        } catch (e: Exception) {
            // Producer (decrypt loop) failed — drop the partial so no truncated
            // file is published, and re-throw so the caller maps the real reason.
            fclose(file)
            remove(tmpPath)
            throw e
        }

        // fclose flushes + fsync's the bytes before the atomic rename publishes.
        fclose(file)
        // Pick the collision-free name + publish under the lock so a sibling
        // export sharing this displayName can't rename onto the same path.
        publishLock.withLock {
            val finalPath = nonCollidingPath(dir, safeName)
            if (rename(tmpPath, finalPath) != 0) {
                logger.warn(tag = TAG, message = "export: atomic rename failed for ${finalPath.substringAfterLast('/')}")
                remove(tmpPath)
                null
            } else {
                logger.info(
                    tag = TAG,
                    message = "export: wrote $written-byte plaintext to Downloads/" +
                        finalPath.substringAfterLast('/'),
                )
                finalPath
            }
        }
    }

    /**
     * Resolves `dir/<name>` if free, else `dir/<base> (n).<ext>` for the first
     * `n ≥ 1` that doesn't exist. Split at the LAST dot preserves a compound
     * extension boundary (`report.tar.gz` → base `report.tar`, ext `gz`); a
     * dotfile or extensionless name de-dupes as `<name> (n)`.
     */
    private fun nonCollidingPath(dir: String, name: String): String {
        val manager = NSFileManager.defaultManager
        val first = "$dir/$name"
        if (!manager.fileExistsAtPath(first)) return first

        val dotIndex = name.lastIndexOf('.')
        val base: String
        val ext: String
        if (dotIndex > 0) {
            base = name.substring(0, dotIndex)
            ext = name.substring(dotIndex) // includes the leading '.'
        } else {
            base = name
            ext = ""
        }
        var n = 1
        while (true) {
            val candidate = "$dir/$base ($n)$ext"
            if (!manager.fileExistsAtPath(candidate)) return candidate
            n++
        }
    }

    private fun ensureDownloadsDir(): String {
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
        const val TAG = "ExportDownloads"

        // Subfolder of the Files-exposed Documents dir → "On My iPhone →
        // Foldio → Downloads". MUST be a child of Documents (the only dir
        // UIFileSharingEnabled / LSSupportsOpeningDocumentsInPlace expose).
        const val DIR_NAME = "Downloads"
    }
}
