package com.plcoding.foldio.externaledit.data

import android.content.Context
import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import com.plcoding.foldio.externaledit.domain.EditEnvelopeCacheStore
import com.plcoding.foldio.externaledit.domain.EnvelopeKey
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Android file-backed [EditEnvelopeCacheStore] (ADR-026). Sibling to
 * [com.plcoding.foldio.downloads.data.AndroidFileDownloadCacheStore] but
 * deliberately routed under `cacheDir` instead of `filesDir`.
 *
 * ## Location
 *
 * `context.cacheDir/edit_envelope_cache/<fileId>_<versionId>.bin`
 *
 * `cacheDir` (NOT `filesDir`) because warm-cache bytes are re-derivable
 * from the server's `/download-url` endpoint. Worst case the OS reclaims
 * the file under storage pressure and the next Edit-open falls through to
 * the network leg and re-populates. The in-app `EditEnvelopeSweeper` is a
 * second line of defense (TTL + adaptive LRU + min-keep).
 *
 * The naming convention `<fileId>_<versionId>.bin` matches
 * [com.plcoding.foldio.downloads.data.cacheFileName] so a pin-elevation
 * operation (Phase E — warm → persistent on explicit Download) can rename
 * the file in place without changing its name.
 *
 * ## Thread + cancellation model
 *
 * All file IO dispatched onto [DispatcherProvider.io] with cooperative
 * [ensureActive] checks. [delete] / [deleteAll] run in [NonCancellable] so
 * eviction cleanup completes even if the caller's coroutine is already
 * cancelled. No `runCatching` around blocking IO — `try/catch
 * (CancellationException) { throw e }` is the structured-cancellation
 * form.
 *
 * Atomic-rename pattern on [write] (temp sibling → rename) so a SAF
 * cancellation racing with the write can't leave a truncated envelope on
 * disk masquerading as a complete cached file.
 */
internal class AndroidEditEnvelopeCacheStore(
    private val context: Context,
    private val dispatchers: DispatcherProvider,
) : EditEnvelopeCacheStore {

    override suspend fun write(
        fileId: String,
        versionId: String,
        envelope: ByteArray,
    ): String = withContext(dispatchers.io) {
        currentCoroutineContext().ensureActive()
        val file = fileFor(fileId, versionId)
        val tmp = File(file.parentFile, "${file.name}.tmp")
        if (tmp.exists()) tmp.delete()
        tmp.writeBytes(envelope)
        currentCoroutineContext().ensureActive()
        if (file.exists()) file.delete()
        require(tmp.renameTo(file)) {
            "could not finalize edit-envelope cache file: ${file.absolutePath}"
        }
        "$SCHEME${file.absolutePath}"
    }

    override suspend fun read(fileId: String, versionId: String): ByteArray? =
        withContext(dispatchers.io) {
            currentCoroutineContext().ensureActive()
            val file = fileFor(fileId, versionId)
            if (!file.exists()) null else file.readBytes()
        }

    override suspend fun existsOnDisk(fileId: String, versionId: String): Boolean =
        withContext(dispatchers.io) {
            fileFor(fileId, versionId).exists()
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

    override suspend fun deleteByFileId(fileId: String): Unit =
        withContext(dispatchers.io + NonCancellable) {
            val dir = File(context.cacheDir, DIR_NAME)
            if (!dir.exists()) return@withContext
            // Filename convention `<fileId>_<versionId>.bin` (see
            // [editEnvelopeCacheFileName]) — match the `<fileId>_`
            // prefix to drop every version of this file in one walk.
            val prefix = "${fileId}_"
            dir.listFiles()
                ?.asSequence()
                ?.filter { it.isFile && it.name.startsWith(prefix) && it.name.endsWith(BIN_SUFFIX) }
                ?.forEach { it.delete() }
            Unit
        }

    override suspend fun deleteAll(): Unit = withContext(dispatchers.io + NonCancellable) {
        val dir = File(context.cacheDir, DIR_NAME)
        if (dir.exists()) {
            // Walk children, NOT a recursive deleteRecursively() — we want to
            // preserve the directory itself so subsequent writes don't need to
            // mkdirs() (and so a concurrent write racing this clear gets a
            // dir-already-exists, not a missing-parent error).
            dir.listFiles()?.forEach { it.delete() }
        }
        Unit
    }

    override suspend fun listOnDiskKeys(): Set<EnvelopeKey> = withContext(dispatchers.io) {
        val dir = File(context.cacheDir, DIR_NAME)
        if (!dir.exists()) return@withContext emptySet()
        dir.listFiles()
            ?.asSequence()
            ?.filter { it.isFile && it.name.endsWith(BIN_SUFFIX) }
            ?.mapNotNull { parseFileName(it.name) }
            ?.toSet()
            ?: emptySet()
    }

    private fun fileFor(fileId: String, versionId: String): File {
        val dir = File(context.cacheDir, DIR_NAME)
        if (!dir.exists()) dir.mkdirs()
        return File(dir, cacheFileName(fileId, versionId))
    }

    private fun parseFileName(name: String): EnvelopeKey? {
        // Format: <fileId>_<versionId>.bin where both are UUIDs (36 chars
        // with hyphens). The `_` separator splits at the boundary between
        // the two canonical UUIDs.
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

/** Matches [com.plcoding.foldio.downloads.data.cacheFileName] for pin-elevation parity. */
internal fun editEnvelopeCacheFileName(fileId: String, versionId: String): String =
    "${fileId}_$versionId.bin"

private fun cacheFileName(fileId: String, versionId: String): String =
    editEnvelopeCacheFileName(fileId, versionId)
