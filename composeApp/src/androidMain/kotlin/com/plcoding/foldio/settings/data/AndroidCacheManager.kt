package com.plcoding.foldio.settings.data

import android.content.Context
import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import com.plcoding.foldio.settings.domain.CacheManager
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Android [CacheManager]. Operates on the evictable decrypt-on-access /
 * preview cache directory under `context.cacheDir/$DIR_NAME`.
 *
 * `cacheDir` (NOT `filesDir`) is deliberate and the inverse of
 * [com.plcoding.foldio.upload.data.AndroidFileTempCipherStore]: this content is
 * evictable by definition — the OS may already reclaim it under storage
 * pressure, and a user "Clear cache" does the same on demand. Losing it is
 * harmless; the next file open re-fetches the ciphertext and re-decrypts.
 *
 * Offline downloads and in-flight upload temp ciphertext live under `filesDir`
 * and are untouched here (see [CacheManager] KDoc).
 *
 * Note (R5.4): decrypt-on-access currently decrypts in memory. The cache
 * directory may therefore not exist yet — both methods treat an absent
 * directory as an empty cache (size `0`, clear no-op). When a decrypt-to-disk
 * cache lands, it must write under this same directory for Clear Cache to reach
 * it.
 */
internal class AndroidCacheManager(
    private val context: Context,
    private val dispatchers: DispatcherProvider,
) : CacheManager {

    override suspend fun evictableCacheSize(): Long = withContext(dispatchers.io) {
        currentCoroutineContext().ensureActive()
        cacheDir().takeIf { it.exists() }?.sizeRecursively() ?: 0L
    }

    override suspend fun clearCache(): Long = withContext(dispatchers.io + NonCancellable) {
        val dir = cacheDir()
        if (!dir.exists()) return@withContext 0L
        val reclaimed = dir.sizeRecursively()
        dir.deleteRecursively()
        reclaimed
    }

    private fun cacheDir(): File = File(context.cacheDir, DIR_NAME)

    private fun File.sizeRecursively(): Long =
        walkBottomUp().filter { it.isFile }.sumOf { it.length() }

    private companion object {
        const val DIR_NAME = "decrypt_cache"
    }
}
