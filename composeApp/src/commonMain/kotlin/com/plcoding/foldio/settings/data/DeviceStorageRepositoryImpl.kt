package com.plcoding.foldio.settings.data

import com.plcoding.foldio.core.database.DownloadDao
import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import com.plcoding.foldio.core.domain.storage.DeviceStorageProvider
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.settings.domain.DeviceStorageReport
import com.plcoding.foldio.settings.domain.DeviceStorageRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext

/**
 * Default [DeviceStorageRepository] (Unit 2, issue #162). Reads the raw physical
 * numbers from [DeviceStorageProvider] and the offline-downloads total from
 * [DownloadDao.completedSizeBytes], then derives the four mutually-exclusive bar
 * segments per [DeviceStorageReport]'s computation rules.
 *
 * `foldioCacheBytes` mirrors [com.plcoding.foldio.settings.domain.CacheManager]:
 * the provider measures the exact same three clear-cache dirs, so after a Clear
 * cache the "Foldio cache" segment drops to ~0.
 *
 * // Unit 5: keep DeviceStorageProvider's appCacheBytes dirs in sync with
 * //         CacheManager.clearCache() — both must sum {decrypt_cache,
 * //         edit_envelope_cache, edit_temp} or the bar won't drop to ~0 after a
 * //         clear. edit_temp is added to clearCache() in Unit 5.
 */
internal class DeviceStorageRepositoryImpl(
    private val provider: DeviceStorageProvider,
    private val downloadDao: DownloadDao,
    private val dispatchers: DispatcherProvider,
) : DeviceStorageRepository {

    override suspend fun getReport(): Result<DeviceStorageReport, DataError> =
        withContext(dispatchers.io) {
            try {
                val raw = provider.rawUsage()
                val manageOffline = downloadDao.completedSizeBytes()

                val otherApps = (raw.totalBytes - raw.freeBytes - raw.appDataBytes - raw.appCacheBytes)
                    .coerceAtLeast(0L)

                Result.Success(
                    DeviceStorageReport(
                        totalBytes = raw.totalBytes,
                        freeBytes = raw.freeBytes,
                        otherAppsBytes = otherApps,
                        foldioBytes = raw.appDataBytes,
                        foldioCacheBytes = raw.appCacheBytes,
                        manageOfflineBytes = manageOffline,
                    ),
                )
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Provider / DAO read failed (e.g. StatFs syscall error). The VM
                // keeps the card in skeleton state + shows a snackbar; never blanks
                // (AC U2-ERR-001, REL-001).
                Result.Failure(DataError.Local.UNKNOWN)
            }
        }
}
