package com.plcoding.foldio.settings.domain

/**
 * The assembled device-storage breakdown for the Settings → Storage "Device
 * storage" card (Unit 2, issue #162; Figma node `2730:14321`).
 *
 * Built by [DeviceStorageRepository] from
 * [com.plcoding.foldio.core.domain.storage.DeviceRawUsage] plus the offline
 * downloads byte total. The four *bar* segments ([otherAppsBytes],
 * [foldioBytes], [foldioCacheBytes], [freeBytes]) are mutually exclusive and,
 * by construction, sum to [totalBytes]; the segmented bar renders them
 * proportionally with "Free" as the bare-track remainder.
 *
 * ## Computation rules (see [DeviceStorageRepository])
 * ```
 * totalBytes      = raw.totalBytes
 * freeBytes       = raw.freeBytes
 * foldioCacheBytes= raw.appCacheBytes          // the clear-cache dirs; drops to ~0 after Clear cache
 * foldioBytes     = raw.appDataBytes           // Foldio non-cache footprint
 * otherAppsBytes  = (total - free - foldio - foldioCache).coerceAtLeast(0)   // inferred, floored at 0
 * ```
 * `otherAppsBytes` is floored at 0 (AC U2-ERR-002) because OS rounding across
 * the independent `StatFs` / `StorageStatsManager` reads can make the naive
 * subtraction slightly negative on a near-full device.
 *
 * @property totalBytes Physical capacity of the device's data volume.
 * @property freeBytes Free space on that volume → bar "Free" remainder + "Free" legend row.
 * @property otherAppsBytes Everything that is neither free nor Foldio (other apps
 *   + OS) → "Other apps" segment/legend. Derived, never measured directly.
 * @property foldioBytes Foldio's non-evictable footprint → "Foldio" segment/legend.
 * @property foldioCacheBytes Foldio's evictable cache (the [CacheManager.clearCache]
 *   dirs) → "Foldio cache" segment/legend. Kept in sync with `CacheManager`.
 * @property manageOfflineBytes Sum of all COMPLETED offline-download plaintext
 *   sizes. NOT a bar segment — it drives the separate "Manage offline files" row
 *   trailing value (AC U2-FUNC-006). It is a *subset* of [foldioBytes] (the
 *   download ciphertext lives under `filesDir`), so it is reported separately
 *   rather than added, to avoid double-counting the bar.
 */
data class DeviceStorageReport(
    val totalBytes: Long,
    val freeBytes: Long,
    val otherAppsBytes: Long,
    val foldioBytes: Long,
    val foldioCacheBytes: Long,
    val manageOfflineBytes: Long,
)
