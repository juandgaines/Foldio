package com.plcoding.foldio.settings.data

import com.plcoding.foldio.core.data.IosAppDirectories
import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.EmptyResult
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.core.database.EditEnvelopeDao
import com.plcoding.foldio.externaledit.data.ExportCipherSweeper
import com.plcoding.foldio.externaledit.domain.EditEnvelopeCacheStore
import com.plcoding.foldio.settings.domain.CacheManager
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.withContext
import platform.Foundation.NSCachesDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSFileSize
import platform.Foundation.NSSearchPathDirectory
import platform.Foundation.NSUserDomainMask

/**
 * iOS [CacheManager]. Reaps the evictable ADR-026 warm edit-envelope cache under
 * `NSCachesDirectory/$EDIT_ENVELOPE_CACHE_DIR`, plus orphaned export staging
 * ciphertext under `ApplicationSupport/export_cipher` (via [ExportCipherSweeper]).
 *
 * `NSCachesDirectory` (NOT Application Support) is deliberate and the inverse
 * of [com.plcoding.foldio.upload.data.IosFileTempCipherStore]: caches content is
 * evictable by definition — iOS may reclaim it under storage pressure or
 * between launches, and a user "Clear cache" does the same on demand.
 *
 * Offline downloads and in-flight upload temp ciphertext live under
 * `IosAppDirectories.appSupport()` (ADR-036) and are untouched here (see
 * [CacheManager] KDoc).
 *
 * [cacheSizeBytes] is backed by a [MutableStateFlow] snapshotted lazily on first
 * collection ([onStart]) and re-snapshotted after each [clearCache]. No
 * filesystem watcher — see the interface KDoc.
 */
@OptIn(ExperimentalForeignApi::class)
internal class IosCacheManager(
    private val editEnvelopeCacheStore: EditEnvelopeCacheStore,
    private val editEnvelopeDao: EditEnvelopeDao,
    private val exportCipherSweeper: ExportCipherSweeper,
    private val dispatchers: DispatcherProvider,
) : CacheManager {

    private val sizeState = MutableStateFlow(0L)

    override val cacheSizeBytes: Flow<Long> = sizeState.onStart {
        sizeState.value = readSize()
    }

    override suspend fun refreshSize() {
        sizeState.value = runCatching { readSize() }.getOrDefault(sizeState.value)
    }

    override suspend fun clearCache(): EmptyResult<DataError> =
        withContext(dispatchers.io + NonCancellable) {
            var anyFailure = false
            // 1. ADR-026 warm-cache (edit-envelope ciphertext + Room rows).
            try {
                editEnvelopeCacheStore.deleteAll()
                editEnvelopeDao.deleteAll()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                anyFailure = true
            }
            // 2. Orphaned export staging ciphertext (ApplicationSupport/export_cipher).
            //    Delegated to the sweeper so Clear cache uses the SAME live-export
            //    guards as the boot sweep. Load-bearing on iOS: a background
            //    URLSession job can sit AWAITING_DECRYPT across launches, and
            //    dropping its staged bytes would strand an export the user is
            //    still waiting on.
            try {
                exportCipherSweeper.sweep()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                anyFailure = true
            }
            // Re-measure rather than assume 0: export_cipher legitimately retains a
            // live export's staged bytes, so a post-clear read is the only honest
            // number. Reads 0 in the common case (nothing in flight).
            sizeState.value = runCatching { readSize() }.getOrDefault(0L)
            if (anyFailure) Result.Failure(DataError.Local.UNKNOWN) else Result.Success(Unit)
        }

    /**
     * Size of the measured set: the ADR-026 warm edit-envelope cache
     * ([EDIT_ENVELOPE_CACHE_DIR]) plus export staging ciphertext. Each dir is
     * best-effort (absent reads as 0).
     *
     * `export_cipher` is measured whole while a clear spares blobs owned by a
     * live export, so the two agree except while an export is actually in flight
     * — where reporting the bytes that really are on disk is the honest read.
     */
    private suspend fun readSize(): Long = withContext(dispatchers.io) {
        val manager = NSFileManager.defaultManager
        measuredDirs().sumOf { dir ->
            if (manager.fileExistsAtPath(dir)) dirSize(dir) else 0L
        }
    }

    private fun measuredDirs(): List<String> = listOf(
        "${directoryPath(NSCachesDirectory)}/$EDIT_ENVELOPE_CACHE_DIR",
        // ADR-036: resolve through IosAppDirectories, never hand-roll the root. Building this
        // from directoryPath(NSApplicationSupportDirectory) measured an un-scoped *sibling* of
        // the bundle-id root — a dir nothing writes, so Settings would report 0 forever while
        // real ciphertext piled up in the scoped one.
        IosAppDirectories.exportCipher(),
    )

    private fun dirSize(dir: String): Long {
        val manager = NSFileManager.defaultManager
        val entries = manager.subpathsAtPath(dir) ?: return 0L
        var total = 0L
        for (entry in entries) {
            val path = "$dir/$entry"
            val attrs = manager.attributesOfItemAtPath(path, error = null) ?: continue
            total += (attrs[NSFileSize] as? Number)?.toLong() ?: 0L
        }
        return total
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
        // Kept in sync with IosEditEnvelopeCacheStore.DIR_NAME — the warm cache
        // clearCache() removes, so the size figure stays in lockstep.
        const val EDIT_ENVELOPE_CACHE_DIR = "edit_envelope_cache"
    }
}
