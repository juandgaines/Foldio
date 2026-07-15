package com.plcoding.foldio.settings.data

import android.content.Context
import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.EmptyResult
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.core.database.EditEnvelopeDao
import com.plcoding.foldio.externaledit.domain.EditEnvelopeCacheStore
import com.plcoding.foldio.externaledit.domain.EditTempCleaner
import com.plcoding.foldio.settings.domain.CacheManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Android [CacheManager]. Clears the full transient-cache set that
 * [com.plcoding.foldio.core.data.AndroidDeviceStorageProvider] counts as the
 * "Foldio cache" bar (U5-FUNC-007): the ADR-026 warm edit-envelope cache + rows,
 * and the ADR-020 transient decrypted plaintext temp
 * (`noBackupFilesDir/edit_temp`, via [EditTempCleaner]).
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
 * [cacheSizeBytes] is backed by a [MutableStateFlow] that lazily snapshots the
 * on-disk size on first collection ([onStart]) and is re-snapshotted after each
 * [clearCache]. No filesystem watcher — cache writes aren't observed, so a
 * passive size row doesn't justify one.
 */
internal class AndroidCacheManager(
    private val context: Context,
    private val editEnvelopeCacheStore: EditEnvelopeCacheStore,
    private val editEnvelopeDao: EditEnvelopeDao,
    private val editTempCleaner: EditTempCleaner,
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
            //    The two sides commit together: file deletion is best-effort
            //    inside the store (NonCancellable); Row deleteAll mirrors.
            try {
                editEnvelopeCacheStore.deleteAll()
                editEnvelopeDao.deleteAll()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                anyFailure = true
            }
            // 2. ADR-020 transient decrypted plaintext temp (noBackupFilesDir/
            //    edit_temp). Counted by AndroidDeviceStorageProvider.appCacheBytes,
            //    so a clear must reach it too (U5-FUNC-007). Best-effort, never throws.
            try {
                editTempCleaner.deleteAll()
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
     * Size of the FULL clearable set — the exact dirs [clearCache] removes and
     * [com.plcoding.foldio.core.data.AndroidDeviceStorageProvider] counts as
     * "Foldio cache". Each dir is best-effort.
     */
    private suspend fun readSize(): Long = withContext(dispatchers.io) {
        clearableDirs().sumOf { dir ->
            runCatching { dir.takeIf { it.exists() }?.sizeRecursively() ?: 0L }
                .getOrDefault(0L)
        }
    }

    private fun clearableDirs(): List<File> = listOf(
        File(context.cacheDir, EDIT_ENVELOPE_CACHE_DIR),
        File(context.noBackupFilesDir, EDIT_TEMP_DIR),
    )

    private fun File.sizeRecursively(): Long =
        walkBottomUp().filter { it.isFile }.sumOf { it.length() }

    private companion object {
        // Kept in sync with AndroidEditEnvelopeCacheStore.DIR_NAME and
        // EditTempStore.EDIT_TEMP_DIR — the same set clearCache() removes and
        // AndroidDeviceStorageProvider sums (the figures must stay in lockstep).
        const val EDIT_ENVELOPE_CACHE_DIR = "edit_envelope_cache"
        const val EDIT_TEMP_DIR = "edit_temp"
    }
}
