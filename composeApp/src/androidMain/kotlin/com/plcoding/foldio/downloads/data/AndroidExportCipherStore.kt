package com.plcoding.foldio.downloads.data

import android.content.Context
import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import com.plcoding.foldio.externaledit.domain.ExportCipherStore
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Android [ExportCipherStore] over `filesDir/export_cipher/` — the dir
 * [DownloadExportWorker] stages export ciphertext into. [DIR_NAME] is the single
 * source of truth for the path; the worker reads it from here (same convention as
 * `AndroidFileDownloadCacheStore.DIR_NAME`).
 *
 * `filesDir` (NOT `cacheDir`) is the worker's deliberate choice so the OS can't
 * reclaim staged bytes mid-export — which is exactly why an orphan here needs an
 * explicit reaper (see [com.plcoding.foldio.externaledit.data.ExportCipherSweeper]).
 */
internal class AndroidExportCipherStore(
    private val context: Context,
    private val dispatchers: DispatcherProvider,
) : ExportCipherStore {

    override suspend fun listHandles(): List<String> = withContext(dispatchers.io) {
        currentCoroutineContext().ensureActive()
        // Don't create the dir just to list it — absent dir = no blobs.
        File(context.filesDir, DIR_NAME)
            .listFiles()
            ?.filter { it.isFile }
            ?.map { it.absolutePath }
            ?: emptyList()
    }

    override suspend fun lastModifiedEpochMs(handle: String): Long? = withContext(dispatchers.io) {
        // File.lastModified() returns 0L if the file is gone / unreadable.
        File(handle).lastModified().takeIf { it > 0L }
    }

    override suspend fun delete(handle: String) {
        withContext(dispatchers.io) {
            // Idempotent — delete() returns false if already gone, which we ignore.
            File(handle).delete()
        }
    }

    internal companion object {
        internal const val DIR_NAME = "export_cipher"
    }
}
