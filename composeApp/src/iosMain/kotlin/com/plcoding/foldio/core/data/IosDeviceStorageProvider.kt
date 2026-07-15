package com.plcoding.foldio.core.data

import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import com.plcoding.foldio.core.domain.storage.DeviceRawUsage
import com.plcoding.foldio.core.domain.storage.DeviceStorageProvider
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import platform.Foundation.NSCachesDirectory
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSFileSize
import platform.Foundation.NSFileSystemFreeSize
import platform.Foundation.NSFileSystemSize
import platform.Foundation.NSNumber
import platform.Foundation.NSSearchPathDirectory
import platform.Foundation.NSUserDomainMask

/**
 * iOS [DeviceStorageProvider] (#162, Unit 2). Reports the physical device
 * volume size/free plus Foldio's own on-disk footprint, split into the
 * clear-cache-evictable bytes and the persistent app-data bytes. commonMain's
 * `DeviceStorageRepository` derives `otherAppsBytes`/`foldioBytes` from these
 * raw figures so the cross-platform derivation stays platform-neutral.
 *
 * ## Volume size / free
 * `NSFileManager.attributesOfFileSystemForPath` keyed on `NSDocumentDirectory`
 * (the volume Foldio actually writes to). `NSFileSystemSize`/`NSFileSystemFreeSize`
 * are `NSNumber`s read via `longLongValue` so volumes ≥ 2 GiB don't wrap — the
 * same read [IosDiskSpaceProbe] already relies on.
 *
 * ## appCacheBytes — MUST match [com.plcoding.foldio.settings.data.IosCacheManager]
 * The clear-cache affordance reaps these dirs, so this figure must sum the SAME
 * set or the "Foldio cache" bar segment won't fall to ~0 after a clear:
 *   - `NSCachesDirectory/edit_envelope_cache`     (ADR-026 warm edit-envelope cache)
 *   - `ApplicationSupport/export_cipher`          (export staging ciphertext)
 * `export_cipher` is measured whole while a clear spares blobs owned by a live
 * export; the two differ only while an export is actually in flight.
 * iOS has no `edit_temp` store today (Android-only; Unit 5 may add an iOS
 * counterpart later) — when it lands under `NSCachesDirectory`, add it here AND
 * to `IosCacheManager.clearCache()` together.
 *
 * ## appDataBytes — Foldio's persistent (non-cache) footprint
 * Directory enumeration of BOTH persistent roots (ADR-036):
 *   - [IosAppDirectories.appSupport] — the SQLCipher DB (`foldio.db` + `-wal`/`-shm`),
 *     the wrapped passphrase, the session DataStore, `download_cipher_cache` (offline
 *     pins), and in-flight `upload_temp_cipher`.
 *   - `NSDocumentDirectory` — now holds only `Downloads/` (user-visible exports).
 * Summing both keeps this figure whole after ADR-036 moved the private artifacts out
 * of Documents; enumerating Documents alone would silently under-report to ~exports.
 *
 * `export_cipher` is the one overlap and IS subtracted: ADR-036 nested it under
 * [IosAppDirectories.appSupport], so enumerating that root counts it — while the
 * clear-cache set above counts it too. The bar's segments are documented as mutually
 * exclusive ([DeviceRawUsage] → `otherApps = total - free - data - cache`), so
 * double-counting would inflate Foldio and deflate "Other apps". It is evictable
 * (the sweeper reaps it, Clear cache reclaims it), so `appCacheBytes` is its home
 * and `appDataBytes` nets it out.
 *
 * Best-effort: every step is wrapped so a transient FS error yields 0 for that
 * component rather than crashing the Settings screen (U2-ERR-001). All work runs
 * on `dispatchers.io` (U2-IOS-001, PERF-001). No file names or content are
 * logged (SEC-002); no permission-gated API is touched (SEC-004).
 */
@OptIn(ExperimentalForeignApi::class)
internal class IosDeviceStorageProvider(
    private val dispatchers: DispatcherProvider,
) : DeviceStorageProvider {

    override suspend fun rawUsage(): DeviceRawUsage = withContext(dispatchers.io) {
        val documents = directoryPath(NSDocumentDirectory)
        val caches = directoryPath(NSCachesDirectory)

        val volumeAttributes = NSFileManager.defaultManager.attributesOfFileSystemForPath(
            path = documents,
            error = null,
        )
        val totalBytes = (volumeAttributes?.get(NSFileSystemSize) as? NSNumber)?.longLongValue ?: 0L
        val freeBytes = (volumeAttributes?.get(NSFileSystemFreeSize) as? NSNumber)?.longLongValue ?: 0L

        // Measured once and netted out of appDataBytes below — export_cipher sits INSIDE
        // appSupport() (ADR-036), so counting it in both figures would break the bar's
        // mutual-exclusivity invariant.
        val exportCipherBytes = dirSize(IosAppDirectories.exportCipher())
        val appCacheBytes = CACHE_DIR_NAMES.sumOf { name -> dirSize("$caches/$name") } +
            exportCipherBytes
        val appDataBytes = (
            dirSize(IosAppDirectories.appSupport()) - exportCipherBytes + dirSize(documents)
            ).coerceAtLeast(0L)

        DeviceRawUsage(
            totalBytes = totalBytes,
            freeBytes = freeBytes,
            appDataBytes = appDataBytes,
            appCacheBytes = appCacheBytes,
        )
    }

    /**
     * Recursive byte size of [dir], summing `NSFileSize` over every entry
     * reported by `subpathsAtPath` (recursive). Returns 0 for a missing dir or
     * any per-entry read failure — never throws (best-effort, U2-ERR-001).
     */
    private fun dirSize(dir: String): Long {
        return try {
            val manager = NSFileManager.defaultManager
            if (!manager.fileExistsAtPath(dir)) return 0L
            val entries = manager.subpathsAtPath(dir) ?: return 0L
            var total = 0L
            for (entry in entries) {
                val path = "$dir/$entry"
                val attrs = manager.attributesOfItemAtPath(path, error = null) ?: continue
                total += (attrs[NSFileSize] as? Number)?.toLong() ?: 0L
            }
            total
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            0L
        }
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
        // Must stay in lockstep with IosCacheManager.clearCache() + the iOS
        // EditEnvelopeCacheStore DIR_NAME, under NSCachesDirectory.
        val CACHE_DIR_NAMES = listOf("edit_envelope_cache")
    }
}
