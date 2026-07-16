package com.plcoding.foldio.downloads.data

import android.content.Context
import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import com.plcoding.foldio.downloads.domain.DownloadCacheStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.RandomAccessFile

/**
 * Android file-backed [DownloadCacheStore] (R5.4 / ADR-019). Mirrors
 * [com.plcoding.foldio.upload.data.AndroidFileTempCipherStore] but persists
 * completed downloads rather than transient upload buffers.
 *
 * ## Location
 *
 * `context.filesDir/download_cipher_cache/<fileId>_<versionId>.bin`.
 *
 * `filesDir` (NOT `cacheDir`) because `cacheDir` is reclaimable by the OS
 * under storage pressure — that would silently evict a user's offline file,
 * violating CLAUDE.md §Offline. App-private; excluded from cloud backup via
 * the production manifest's `android:allowBackup="false"`. Only [delete]
 * (user eviction) or uninstall removes content.
 *
 * ## Thread + cancellation model
 *
 * All file IO is dispatched onto [DispatcherProvider.io] with cooperative
 * [ensureActive] checks. [delete] runs in [NonCancellable] so eviction cleanup
 * completes even if the caller's coroutine is already cancelled. No
 * `runCatching` around blocking IO — `try/catch (CancellationException) { throw e }`
 * is the structured-cancellation-respecting form.
 */
internal class AndroidFileDownloadCacheStore(
    private val context: Context,
    private val dispatchers: DispatcherProvider,
) : DownloadCacheStore {

    override suspend fun write(
        fileId: String,
        versionId: String,
        envelope: ByteArray,
    ): String = withContext(dispatchers.io) {
        currentCoroutineContext().ensureActive()
        val file = fileFor(fileId, versionId)
        // Atomic-ish replace: write to a temp sibling then rename, so a crash
        // mid-write can never leave a truncated envelope masquerading as a
        // complete cached file.
        val tmp = File(file.parentFile, "${file.name}.tmp")
        if (tmp.exists()) tmp.delete()
        tmp.writeBytes(envelope)
        currentCoroutineContext().ensureActive()
        if (file.exists()) file.delete()
        require(tmp.renameTo(file)) { "could not finalize download cache file: ${file.absolutePath}" }
        "$SCHEME${file.absolutePath}"
    }

    override suspend fun read(fileId: String, versionId: String): ByteArray? =
        withContext(dispatchers.io) {
            currentCoroutineContext().ensureActive()
            val file = fileFor(fileId, versionId)
            if (!file.exists()) null else file.readBytes()
        }

    override suspend fun size(fileId: String, versionId: String): Long? =
        withContext(dispatchers.io) {
            val file = fileFor(fileId, versionId)
            if (!file.exists()) null else file.length()
        }

    override suspend fun delete(fileId: String, versionId: String): Unit =
        withContext(dispatchers.io + NonCancellable) {
            fileFor(fileId, versionId).delete()
            Unit
        }

    // --- W5b PR1 — resumable-download partial primitives ----------------
    // A `.part` sibling of the final `.bin` accumulates ciphertext as the
    // download streams in. It survives process death (filesDir, like the
    // `.bin`), so a resumed download appends from the last persisted offset
    // rather than re-fetching from zero. [promotePartial] atomically renames
    // the completed `.part` onto the final `.bin`; [deletePartial] discards
    // an abandoned/superseded partial.

    override suspend fun appendPartial(
        fileId: String,
        versionId: String,
        bytes: ByteArray,
    ): Unit = withContext(dispatchers.io) {
        currentCoroutineContext().ensureActive()
        val file = partialFileFor(fileId, versionId)
        // Append-mode seek-to-end, mirroring AndroidFileTempCipherStore.append.
        // RandomAccessFile("rw") creates the file if absent; seek to current
        // length so a resumed download continues from the persisted offset.
        RandomAccessFile(file, "rw").use { raf ->
            raf.seek(raf.length())
            raf.write(bytes)
        }
    }

    override suspend fun partialSize(fileId: String, versionId: String): Long =
        withContext(dispatchers.io) {
            val file = partialFileFor(fileId, versionId)
            if (!file.exists()) 0L else file.length()
        }

    override suspend fun promotePartial(fileId: String, versionId: String): String =
        withContext(dispatchers.io) {
            currentCoroutineContext().ensureActive()
            val part = partialFileFor(fileId, versionId)
            val file = fileFor(fileId, versionId)
            // Atomic finalize: delete any stale complete file, then rename the
            // `.part` onto the final `.bin`. Same idiom as [write]'s tmp→final
            // rename — a crash here can never leave a truncated `.bin`.
            if (file.exists()) file.delete()
            require(part.renameTo(file)) {
                "could not promote partial download cache file: ${part.absolutePath}"
            }
            "$SCHEME${file.absolutePath}"
        }

    override suspend fun deletePartial(fileId: String, versionId: String): Unit =
        withContext(dispatchers.io + NonCancellable) {
            partialFileFor(fileId, versionId).delete()
            Unit
        }

    private fun fileFor(fileId: String, versionId: String): File {
        val dir = File(context.filesDir, DIR_NAME)
        if (!dir.exists()) dir.mkdirs()
        return File(dir, cacheFileName(fileId, versionId))
    }

    private fun partialFileFor(fileId: String, versionId: String): File {
        val bin = fileFor(fileId, versionId)
        return File(bin.parentFile, "${bin.name}.part")
    }

    companion object {
        // Shared with DownloadExportWorker's cache-hit path (same package).
        internal const val DIR_NAME = "download_cipher_cache"
        private const val SCHEME = "file://"
    }
}

/**
 * Builds the on-disk file name for a `(fileId, versionId)` pair. Both are
 * canonical UUID strings (hex + hyphens), so they are filesystem-safe as-is
 * and the `_` separator can't collide. Shared by both platform stores via the
 * `commonMain`-visible expect/actual seam is unnecessary — each actual keeps
 * its own copy to avoid an `expect`-fun ceremony for one line.
 */
internal fun cacheFileName(fileId: String, versionId: String): String =
    "${fileId}_$versionId.bin"
