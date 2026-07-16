package com.plcoding.foldio.core.data

import android.app.usage.StorageStatsManager
import android.content.Context
import android.os.Environment
import android.os.Process
import android.os.StatFs
import android.os.storage.StorageManager
import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import com.plcoding.foldio.core.domain.storage.DeviceRawUsage
import com.plcoding.foldio.core.domain.storage.DeviceStorageProvider
import com.plcoding.foldio.downloads.data.AndroidExportCipherStore
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Android [DeviceStorageProvider] (Unit 2, issue #162). Reports the raw
 * device-storage numbers the Settings → Storage breakdown card consumes; the
 * `total - free - foldio - cache` "other apps" split is derived upstream in
 * [com.plcoding.foldio.settings.domain.DeviceStorageRepository], so this class
 * never inspects other apps and needs no `QUERY_ALL_PACKAGES` /
 * `READ_EXTERNAL_STORAGE` (AC U2-AND-001, SEC-004).
 *
 * - `totalBytes` / `freeBytes`: [StatFs] on the volume backing
 *   `Environment.getDataDirectory()` (internal storage) — same blocking
 *   `statvfs(2)` pattern as [AndroidDiskSpaceProbe]. `availableBytes` already
 *   discounts the reserved root quota.
 * - `appCacheBytes`: the set [com.plcoding.foldio.settings.data.AndroidCacheManager]
 *   reaps — summed by directory walk, NOT `StorageStatsManager.cacheBytes`
 *   (whose whole-app accounting includes `code_cache` and other OS cache that a
 *   "Clear cache" tap does not remove). Keeping these equal is the hard
 *   constraint (AC U2-FUNC-004 / U5-FUNC-007): after a clear, the bar segment
 *   must drop to ~0. Note `edit_temp` (`noBackupFilesDir`) and `export_cipher`
 *   (`filesDir`) are `cacheDir` siblings, NOT under `cacheDir` — both are
 *   deliberately durable but user-reclaimable, so they count as cache here.
 *   `export_cipher` is measured whole while a clear spares blobs owned by a live
 *   export; the two differ only while an export is in flight.
 * - `appDataBytes`: the OS's whole-app `dataBytes` (which already counts
 *   `filesDir`, the Room DB, and `noBackupFilesDir`) MINUS [appCacheBytes], so
 *   the foldio (non-cache) segment and the cache segment never double-count.
 *
 * All blocking work runs on [DispatcherProvider.io] (AC PERF-001). Each measure
 * is best-effort: a failure returns 0 for that field rather than crashing the
 * Settings screen (AC U2-ERR-001 / REL-001 — the repository surfaces the
 * skeleton+snackbar path on a thrown read). No file names or content are logged
 * (AC SEC-002).
 */
internal class AndroidDeviceStorageProvider(
    private val context: Context,
    private val dispatchers: DispatcherProvider,
) : DeviceStorageProvider {

    override suspend fun rawUsage(): DeviceRawUsage = withContext(dispatchers.io) {
        val dataPath = Environment.getDataDirectory().path
        val statFs = runCatching { StatFs(dataPath) }.getOrNull()
        val totalBytes = statFs?.totalBytes ?: 0L
        val freeBytes = statFs?.availableBytes ?: 0L

        val appCacheBytes = readCacheBytes()
        // dataBytes from queryStatsForUid already includes the cache dirs; the
        // non-evictable footprint is the remainder. Floored at 0 in case OS
        // rounding makes cache momentarily exceed the reported app total.
        val appDataBytes = (readAppDataBytes() - appCacheBytes).coerceAtLeast(0L)

        DeviceRawUsage(
            totalBytes = totalBytes,
            freeBytes = freeBytes,
            appDataBytes = appDataBytes,
            appCacheBytes = appCacheBytes,
        )
    }

    /**
     * Whole-app on-disk footprint via [StorageStatsManager.queryStatsForUid] for
     * THIS app's own uid ([Process.myUid]) on the default (internal) storage
     * volume — no cross-uid query, so no `QUERY_ALL_PACKAGES`. `dataBytes`
     * covers `filesDir` + the Room DB + `noBackupFilesDir` + the app's cache.
     */
    private fun readAppDataBytes(): Long = runCatching {
        val statsManager = context.getSystemService(StorageStatsManager::class.java)
            ?: return@runCatching 0L
        statsManager.queryStatsForUid(
            StorageManager.UUID_DEFAULT,
            Process.myUid(),
        ).dataBytes
    }.getOrDefault(0L)

    /**
     * Sum of the clear-cache directories. Mirrors
     * [com.plcoding.foldio.settings.data.AndroidCacheManager]'s clearable set so
     * the figures stay in lockstep. Each dir is summed independently and
     * best-effort — an unreadable dir contributes 0, never an exception.
     */
    private fun readCacheBytes(): Long {
        val dirs = listOf(
            File(context.cacheDir, EDIT_ENVELOPE_CACHE_DIR),
            File(context.noBackupFilesDir, EDIT_TEMP_DIR),
            File(context.filesDir, AndroidExportCipherStore.DIR_NAME),
        )
        return dirs.sumOf { dir ->
            runCatching { dir.sizeRecursively() }.getOrDefault(0L)
        }
    }

    private fun File.sizeRecursively(): Long =
        if (!exists()) 0L else walkBottomUp().filter { it.isFile }.sumOf { it.length() }

    private companion object {
        // Kept in sync with the dirs AndroidCacheManager.clearCache() removes
        // (AndroidEditEnvelopeCacheStore.DIR_NAME, EditTempStore.EDIT_TEMP_DIR)
        // — see the class KDoc for why these must match.
        const val EDIT_ENVELOPE_CACHE_DIR = "edit_envelope_cache"
        const val EDIT_TEMP_DIR = "edit_temp"
    }
}
