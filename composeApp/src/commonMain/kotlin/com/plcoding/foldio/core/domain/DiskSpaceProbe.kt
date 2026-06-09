package com.plcoding.foldio.core.domain

/**
 * Reports free space on the volume backing the app's *persistent* storage
 * (Android `filesDir`, iOS `NSDocumentDirectory`) — the same volume the
 * download cache (`DownloadCacheStore`) writes `.bin` / `.bin.part` files to
 * (W5b / ADR-027).
 *
 * Used as a pre-flight guard before queueing a resumable download (and re-checked
 * inside the Worker) so the app can fail fast with `DataError.Local.DISK_FULL`
 * instead of writing a truncated envelope when the device is near-full.
 *
 * Platform `actual`s live in `androidMain` (`StatFs(path).availableBytes`) and
 * `iosMain` (`NSFileManager.attributesOfFileSystemForPath` →
 * `NSFileSystemFreeSize`); their Koin bindings are contributed by the platform
 * modules. Kept as an interface (not `expect`) so tests can substitute a fake.
 */
interface DiskSpaceProbe {

    /** Free bytes on the volume backing app persistent storage. */
    suspend fun availableBytes(): Long
}
