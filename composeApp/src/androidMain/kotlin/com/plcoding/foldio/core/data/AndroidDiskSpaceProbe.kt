package com.plcoding.foldio.core.data

import android.content.Context
import android.os.StatFs
import com.plcoding.foldio.core.domain.DiskSpaceProbe
import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import kotlinx.coroutines.withContext

/**
 * Android [DiskSpaceProbe] (W5b — resumable downloads). Reports free bytes on
 * the volume backing `Context.filesDir` — the same volume the download cipher
 * cache writes to ([com.plcoding.foldio.downloads.data.AndroidFileDownloadCacheStore]),
 * so a pre-flight space check reflects where the bytes will actually land.
 *
 * `StatFs.availableBytes` returns the space available to a normal app
 * (already discounting the reserved root quota). The probe hops onto
 * [DispatcherProvider.io] because `StatFs` performs a blocking `statvfs(2)`
 * syscall.
 */
internal class AndroidDiskSpaceProbe(
    private val context: Context,
    private val dispatchers: DispatcherProvider,
) : DiskSpaceProbe {

    override suspend fun availableBytes(): Long = withContext(dispatchers.io) {
        StatFs(context.filesDir.path).availableBytes
    }
}
