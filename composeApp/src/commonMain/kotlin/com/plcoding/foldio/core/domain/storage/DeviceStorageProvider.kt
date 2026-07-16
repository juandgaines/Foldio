package com.plcoding.foldio.core.domain.storage

/**
 * Raw, platform-measured device-storage numbers — the unprocessed inputs the
 * [com.plcoding.foldio.settings.domain.DeviceStorageRepository] turns into a
 * [DeviceStorageReport] (Unit 2, issue #162).
 *
 * All values are byte counts on the *physical volume backing the app's data
 * directory* (Android internal storage / iOS app container volume). The provider
 * never measures other apps directly — "other apps" is derived arithmetically in
 * the repository (`total - free - foldio - cache`) so no cross-app inspection
 * API (`QUERY_ALL_PACKAGES` / `READ_EXTERNAL_STORAGE`) is ever required
 * (AC U2-AND-001, SEC-004).
 *
 * @property totalBytes Physical capacity of the volume (Android
 *   `StatFs(dataDir).totalBytes`; iOS `NSFileSystemSize`).
 * @property freeBytes Free space on that volume available to a normal app
 *   (Android `StatFs.availableBytes`; iOS `NSFileSystemFreeSize`).
 * @property appDataBytes Foldio's *non-evictable* on-disk footprint: `filesDir`
 *   (downloads ciphertext, upload temp ciphertext) + the encrypted Room
 *   database + `noBackupFilesDir`, EXCLUDING the evictable cache measured in
 *   [appCacheBytes]. This becomes `DeviceStorageReport.foldioBytes`. On Android
 *   this is `StorageStatsManager.queryStatsForUid(...).dataBytes - appCacheBytes`
 *   (own uid via `Process.myUid()`); on iOS it is the summed size of the app
 *   container minus the cache dirs.
 * @property appCacheBytes Foldio's *evictable* cache footprint — the same bytes
 *   [com.plcoding.foldio.settings.domain.CacheManager.clearCache] reaps, so the
 *   "Foldio cache" segment drops to ~0 after a clear (AC U2-FUNC-004,
 *   U5-FUNC-007). This is the sum of the clear-cache dirs:
 *     1. `cacheDir/edit_envelope_cache`      (warm edit-envelope ciphertext)
 *     2. `noBackupFilesDir/edit_temp`        (edit temp — Android only)
 *     3. `filesDir/export_cipher` (Android) / `ApplicationSupport/export_cipher`
 *        (iOS)                               (export staging ciphertext)
 *   (3) is measured whole while a clear spares blobs owned by a live export, so
 *   the two agree except while an export is in flight.
 *   This becomes `DeviceStorageReport.foldioCacheBytes`.
 */
data class DeviceRawUsage(
    val totalBytes: Long,
    val freeBytes: Long,
    val appDataBytes: Long,
    val appCacheBytes: Long,
)

/**
 * Reads the raw physical device-storage numbers for the Settings → Storage
 * "Device storage" breakdown card (Unit 2, issue #162; spec
 * `009-storage-management`).
 *
 * Modelled as a plain interface (not `expect`/`actual`) — the same convention as
 * [com.plcoding.foldio.core.domain.DiskSpaceProbe] — so tests can substitute a
 * fake and the platform `actual`s are ordinary classes bound in the platform
 * Koin modules:
 *   - `androidMain`: `AndroidDeviceStorageProvider` (`StatFs` + `StorageStatsManager`)
 *   - `iosMain`:     `IosDeviceStorageProvider`     (`NSFileManager` attributes + container enumeration)
 *
 * Implementations MUST do their blocking filesystem / `statvfs` work on
 * [com.plcoding.foldio.core.domain.coroutines.DispatcherProvider.io] — never the
 * main thread (AC PERF-001, U2-IOS-001) — and MUST NOT log file names or content
 * (AC SEC-002).
 */
interface DeviceStorageProvider {

    /** One-shot snapshot of the raw device-storage numbers. */
    suspend fun rawUsage(): DeviceRawUsage
}
