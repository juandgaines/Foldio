package com.plcoding.foldio.core.data

import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import com.plcoding.foldio.core.domain.DiskSpaceProbe
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.withContext
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSFileSystemFreeSize
import platform.Foundation.NSNumber
import platform.Foundation.NSSearchPathDirectory
import platform.Foundation.NSUserDomainMask

/**
 * iOS [DiskSpaceProbe] (W5b). Reports the device's free disk space so the
 * download layer can pre-flight a range download against available capacity.
 *
 * Backed by `NSFileManager.attributesOfFileSystemForPath` keyed on the app's
 * `NSDocumentDirectory` — the same volume the [DownloadCacheStore] writes to,
 * so the figure reflects the space actually available to a cached download.
 * `NSFileSystemFreeSize` is an `NSNumber` (POSIX `f_bavail * f_bsize`); we read
 * it via `longLongValue` so files/volumes ≥ 2 GiB don't wrap. Returns `0L` if
 * the attribute is unavailable (treated as "no headroom" by callers).
 */
@OptIn(ExperimentalForeignApi::class)
internal class IosDiskSpaceProbe(
    private val dispatchers: DispatcherProvider,
) : DiskSpaceProbe {

    override suspend fun availableBytes(): Long = withContext(dispatchers.io) {
        val attributes = NSFileManager.defaultManager.attributesOfFileSystemForPath(
            path = directoryPath(NSDocumentDirectory),
            error = null,
        )
        (attributes?.get(NSFileSystemFreeSize) as? NSNumber)?.longLongValue ?: 0L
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
}
