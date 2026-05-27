package com.plcoding.foldio.settings.data

import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import com.plcoding.foldio.settings.domain.CacheManager
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.NonCancellable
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
 * Note (R5.4): decrypt-on-access currently decrypts in memory, so this
 * directory may not exist yet — both methods treat an absent directory as an
 * empty cache. When a decrypt-to-disk cache lands it must write here.
 */
@OptIn(ExperimentalForeignApi::class)
internal class IosCacheManager(
    private val dispatchers: DispatcherProvider,
) : CacheManager {

    override suspend fun evictableCacheSize(): Long = withContext(dispatchers.io) {
        val dir = cacheDir()
        val manager = NSFileManager.defaultManager
        if (!manager.fileExistsAtPath(dir)) 0L else dirSize(dir)
    }

    override suspend fun clearCache(): Long = withContext(dispatchers.io + NonCancellable) {
        val dir = cacheDir()
        val manager = NSFileManager.defaultManager
        if (!manager.fileExistsAtPath(dir)) return@withContext 0L
        val reclaimed = dirSize(dir)
        // Remove the directory wholesale; the next decrypt re-creates it.
        manager.removeItemAtPath(dir, error = null)
        reclaimed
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
