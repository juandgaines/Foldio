package com.plcoding.foldio.settings.data

import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.EmptyResult
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.core.database.EditEnvelopeDao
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
 * iOS [CacheManager]. Operates on the evictable ADR-026 warm edit-envelope cache
 * under `NSCachesDirectory/$EDIT_ENVELOPE_CACHE_DIR`.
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
            sizeState.value = if (anyFailure) {
                runCatching { readSize() }.getOrDefault(0L)
            } else {
                0L
            }
            if (anyFailure) Result.Failure(DataError.Local.UNKNOWN) else Result.Success(Unit)
        }

    /**
     * Size of the FULL clearable set [clearCache] removes: the ADR-026 warm
     * edit-envelope cache ([EDIT_ENVELOPE_CACHE_DIR]). Each dir is best-effort
     * (absent reads as 0).
     */
    private suspend fun readSize(): Long = withContext(dispatchers.io) {
        val manager = NSFileManager.defaultManager
        clearableDirs().sumOf { dir ->
            if (manager.fileExistsAtPath(dir)) dirSize(dir) else 0L
        }
    }

    private fun clearableDirs(): List<String> {
        val caches = directoryPath(NSCachesDirectory)
        return listOf("$caches/$EDIT_ENVELOPE_CACHE_DIR")
    }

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
