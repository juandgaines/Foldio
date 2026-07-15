package com.plcoding.foldio.externaledit.data

import com.plcoding.foldio.core.data.IosAppDirectories
import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import com.plcoding.foldio.externaledit.domain.ExportCipherStore
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.withContext
import platform.Foundation.NSDate
import platform.Foundation.NSFileManager
import platform.Foundation.NSFileModificationDate
import platform.Foundation.timeIntervalSince1970
import platform.posix.remove

/**
 * iOS [ExportCipherStore] over `ApplicationSupport/export_cipher/` — the dir
 * [IosExportEngine] stages export ciphertext into. [DIR_NAME] is the single
 * source of truth for the path; the engine reads it from here.
 *
 * ApplicationSupport (NOT Documents, NOT Caches) is the engine's deliberate
 * choice: Documents is surfaced to the Files app by `UIFileSharingEnabled`, and
 * Caches is OS-reclaimable mid-export. Durable-and-invisible is also why an
 * orphan here needs an explicit reaper (see [ExportCipherSweeper]).
 *
 * Paths are built with the exact same `directoryPath(...) + "/" + DIR_NAME`
 * construction [IosExportEngine.ensureCipherDir] uses, so the handles returned
 * here are byte-identical to the `ExportJobEntity.cipherPath` values the sweep
 * compares them against.
 */
@OptIn(ExperimentalForeignApi::class)
internal class IosExportCipherStore(
    private val dispatchers: DispatcherProvider,
) : ExportCipherStore {

    override suspend fun listHandles(): List<String> = withContext(dispatchers.io) {
        val dir = cipherDir()
        val manager = NSFileManager.defaultManager
        // Don't create the dir just to list it — absent dir = no blobs.
        if (!manager.fileExistsAtPath(dir)) return@withContext emptyList()
        val names = manager.contentsOfDirectoryAtPath(dir, error = null) ?: return@withContext emptyList()
        names.mapNotNull { entry ->
            (entry as? String)?.takeIf { it.endsWith(".bin") }?.let { "$dir/$it" }
        }
    }

    override suspend fun lastModifiedEpochMs(handle: String): Long? = withContext(dispatchers.io) {
        val attrs = NSFileManager.defaultManager.attributesOfItemAtPath(handle, error = null)
            ?: return@withContext null
        val date = attrs[NSFileModificationDate] as? NSDate ?: return@withContext null
        (date.timeIntervalSince1970 * 1000.0).toLong()
    }

    override suspend fun delete(handle: String) {
        withContext(dispatchers.io) {
            // Idempotent — POSIX remove returns -1 if missing, which we ignore.
            remove(handle)
            Unit
        }
    }

    /**
     * ADR-036: resolves the SAME definition `IosExportEngine` and `IosExportUrlSession` write
     * through. This previously hand-rolled `URLForDirectory(NSApplicationSupportDirectory)`,
     * which became a *sibling* of the bundle-id root the moment ADR-036 scoped it — the sweeper
     * would have enumerated an empty directory while live ciphertext accumulated, unreapable,
     * where nothing looked.
     */
    private fun cipherDir(): String = IosAppDirectories.exportCipher()

    internal companion object {
        internal const val DIR_NAME = IosAppDirectories.EXPORT_CIPHER_DIR
    }
}
