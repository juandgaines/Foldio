package com.plcoding.foldio.settings.data

import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.EmptyResult
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.externaledit.data.database.EditEnvelopeDao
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
 * iOS [CacheManager]. Operates on the evictable decrypt-on-access / preview
 * cache directory under `NSCachesDirectory/$DIR_NAME`.
 *
 * `NSCachesDirectory` (NOT `NSDocumentDirectory`) is deliberate and the inverse
 * of [com.plcoding.foldio.upload.data.IosFileTempCipherStore]: caches content is
 * evictable by definition — iOS may reclaim it under storage pressure or
 * between launches, and a user "Clear cache" does the same on demand.
 *
 * Offline downloads and in-flight upload temp ciphertext live under
 * `NSDocumentDirectory` and are untouched here (see [CacheManager] KDoc).
 *
 * [cacheSizeBytes] is backed by a [MutableStateFlow] snapshotted lazily on first
 * collection ([onStart]) and re-snapshotted after each [clearCache]. No
 * filesystem watcher — see the interface KDoc.
 *
 * Note (R5.4): decrypt-on-access currently decrypts in memory, so this
 * directory may not exist yet — an absent directory reads as an empty cache.
 * When a decrypt-to-disk cache lands it must write here.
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

    override suspend fun clearCache(): EmptyResult<DataError> =
        withContext(dispatchers.io + NonCancellable) {
            var anyFailure = false
            // 1. Decrypt-on-access plaintext cache (existing; R5.4 / ADR-019).
            try {
                val dir = cacheDir()
                val manager = NSFileManager.defaultManager
                if (manager.fileExistsAtPath(dir)) {
                    manager.removeItemAtPath(dir, error = null)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                anyFailure = true
            }
            // 2. ADR-026 warm-cache (edit-envelope ciphertext + Room rows).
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

    private suspend fun readSize(): Long = withContext(dispatchers.io) {
        val dir = cacheDir()
        val manager = NSFileManager.defaultManager
        if (!manager.fileExistsAtPath(dir)) 0L else dirSize(dir)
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

    private fun cacheDir(): String {
        val caches = directoryPath(NSCachesDirectory)
        return "$caches/$DIR_NAME"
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
        const val DIR_NAME = "decrypt_cache"
    }
}
