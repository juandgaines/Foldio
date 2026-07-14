package com.plcoding.foldio.downloads.data

import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import com.plcoding.foldio.downloads.domain.DownloadCacheStore
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSSearchPathDirectory
import platform.Foundation.NSURL
import platform.Foundation.NSUserDomainMask
import platform.posix.SEEK_END
import platform.posix.fclose
import platform.posix.fopen
import platform.posix.fread
import platform.posix.fseek
import platform.posix.ftell
import platform.posix.fwrite
import platform.posix.remove
import platform.posix.rename
import platform.posix.size_t

/**
 * iOS file-backed [DownloadCacheStore] (R5.4 / ADR-019). Mirrors
 * [com.plcoding.foldio.upload.data.IosFileTempCipherStore] but persists
 * completed downloads.
 *
 * ## Location
 *
 * `NSDocumentDirectory/download_cipher_cache/<fileId>_<versionId>.bin`.
 *
 * `NSDocumentDirectory` (NOT `NSCachesDirectory`/`NSTemporaryDirectory`)
 * because iOS reclaims caches under storage pressure, which would silently
 * evict an offline file (CLAUDE.md §Offline). Excluded from iCloud backup via
 * `NSURLIsExcludedFromBackupKey`. Same `file://<absolute path>` handle shape as
 * Android so the common repository never branches on platform.
 *
 * Uses POSIX `fopen`/`fread`/`fwrite` for the same reason as the upload-side
 * iOS store: the throwing `NSFileHandle` cinterop bindings are fragile.
 */
@OptIn(ExperimentalForeignApi::class)
internal class IosFileDownloadCacheStore(
    private val dispatchers: DispatcherProvider,
) : DownloadCacheStore {

    override suspend fun write(
        fileId: String,
        versionId: String,
        envelope: ByteArray,
    ): String = withContext(dispatchers.io) {
        // Atomic write — mirrors AndroidFileDownloadCacheStore (Phase 6c review
        // finding on PR #126: a crash, OOM, or jetsam between in-place truncate
        // and final close would leave either no file or a truncated file at
        // `path`, while the `downloads` Room row still references it as
        // COMPLETED → next decrypt-on-access hits an AES-GCM tag mismatch on a
        // file marked "Available offline". Write to a `.tmp` sibling, fsync via
        // fclose, then POSIX-rename — atomic on the same filesystem.
        val path = binPathFor(fileId, versionId)
        val tmp = "$path.tmp"
        val manager = NSFileManager.defaultManager
        // Clean any leftover .tmp from a prior crashed write.
        if (manager.fileExistsAtPath(tmp)) {
            manager.removeItemAtPath(tmp, null)
        }
        manager.createFileAtPath(tmp, contents = null, attributes = null)
        if (envelope.isNotEmpty()) {
            val file = fopen(tmp, "wb") ?: error("Could not open for write: $tmp")
            try {
                envelope.usePinned { pinned ->
                    val written = fwrite(
                        pinned.addressOf(0),
                        1.convert<size_t>(),
                        envelope.size.convert<size_t>(),
                        file,
                    )
                    require(written.toInt() == envelope.size) {
                        "short write to $tmp: wrote $written of ${envelope.size}"
                    }
                }
            } finally {
                fclose(file)
            }
        }
        // Atomic publish: rename(tmp, path) overwrites any existing file at
        // `path` on POSIX systems, so we don't need a separate remove first.
        require(rename(tmp, path) == 0) {
            "atomic rename failed: $tmp → $path"
        }
        // Exclude from iCloud backup — per-device offline cache, must not sync.
        NSURL.fileURLWithPath(path)
            .setResourceValue(true, forKey = "NSURLIsExcludedFromBackupKey", error = null)
        "$SCHEME$path"
    }

    override suspend fun read(fileId: String, versionId: String): ByteArray? =
        withContext(dispatchers.io) {
            val path = binPathFor(fileId, versionId)
            if (!NSFileManager.defaultManager.fileExistsAtPath(path)) {
                return@withContext null
            }
            val file = fopen(path, "rb") ?: return@withContext null
            try {
                fseek(file, 0L.convert(), SEEK_END)
                // ftell returns Long (POSIX `long`, 64-bit on iOS/LP64). Keep it
                // Long and bounds-check before allocating; .toInt() would
                // silently wrap for files ≥ 2 GiB and either throw
                // NegativeArraySizeException (2-4 GiB) or silently truncate
                // (≥ 4 GiB) — a Phase 6c review finding on PR #126.
                val length = ftell(file)
                fseek(file, 0L.convert(), platform.posix.SEEK_SET)
                if (length < 0L) error("ftell failed for $path")
                require(length <= Int.MAX_VALUE.toLong()) {
                    "envelope too large for single-read: $length bytes at $path"
                }
                val intLength = length.toInt()
                if (intLength == 0) return@withContext ByteArray(0)
                val out = ByteArray(intLength)
                val read = out.usePinned { pinned ->
                    fread(
                        pinned.addressOf(0),
                        1.convert<size_t>(),
                        intLength.convert<size_t>(),
                        file,
                    )
                }
                require(read.toInt() == intLength) {
                    "short read from $path: got $read, expected $intLength"
                }
                out
            } finally {
                fclose(file)
            }
        }

    override suspend fun size(fileId: String, versionId: String): Long? =
        withContext(dispatchers.io) {
            val path = binPathFor(fileId, versionId)
            if (!NSFileManager.defaultManager.fileExistsAtPath(path)) {
                return@withContext null
            }
            val file = fopen(path, "rb") ?: return@withContext null
            try {
                fseek(file, 0L.convert(), SEEK_END)
                ftell(file)
            } finally {
                fclose(file)
            }
        }

    override suspend fun delete(fileId: String, versionId: String): Unit =
        // NonCancellable so eviction cleanup completes even if the caller's
        // coroutine is cancelled mid-evict — otherwise the file could persist
        // after the Room row is deleted, leaving the two stores inconsistent.
        // Matches AndroidFileDownloadCacheStore.delete.
        withContext(dispatchers.io + NonCancellable) {
            remove(binPathFor(fileId, versionId))
            // PR2b CRIT-001: cancel/evict (commonMain cancelDownload / evictDownload both call this)
            // must also drop any orphaned URLSession resume-data blob, else a later download of the
            // same fileId could resume stale/corrupt bytes and mark COMPLETED — silent corruption.
            remove(resumeDataPathFor(fileId))
            Unit
        }

    // ─── W5b — resumable range-download partials ──────────────────────────
    // A `.part` sibling of the final `.bin` accumulates fetched ranges across
    // attempts so an interrupted download resumes from `partialSize` instead
    // of re-fetching from zero. POSIX append (`fopen("ab")` + `fwrite`) mirrors
    // IosFileTempCipherStore.append. On completion the `.part` is atomically
    // promoted to the final `.bin` handle.

    override suspend fun appendPartial(
        fileId: String,
        versionId: String,
        bytes: ByteArray,
    ): Unit = withContext(dispatchers.io) {
        val partPath = partPathFor(fileId, versionId)
        // First allocate: ensure the directory exists and the partial is
        // excluded from iCloud backup before any bytes land. A mid-download
        // partial must not sync (ADR-028) — same call `write` makes on the
        // final `.bin`. fopen("ab") creates the file on first append.
        val firstAllocate = !NSFileManager.defaultManager.fileExistsAtPath(partPath)
        if (firstAllocate) {
            ensureDir()
        }
        val file = fopen(partPath, "ab")
            ?: error("Could not open partial for append: $partPath")
        if (firstAllocate) {
            // fopen("ab") just created the `.part` — mark it backup-excluded
            // NOW, before any bytes, so a short-write-then-retry can't leave a
            // backup-eligible partial on disk (ADR-028; the retry would see
            // fileExistsAtPath == true and skip this otherwise).
            NSURL.fileURLWithPath(partPath)
                .setResourceValue(true, forKey = "NSURLIsExcludedFromBackupKey", error = null)
        }
        try {
            if (bytes.isNotEmpty()) {
                bytes.usePinned { pinned ->
                    val written = fwrite(
                        pinned.addressOf(0),
                        1.convert<size_t>(),
                        bytes.size.convert<size_t>(),
                        file,
                    )
                    require(written.toInt() == bytes.size) {
                        "short write to $partPath: wrote $written of ${bytes.size}"
                    }
                }
            }
        } finally {
            fclose(file)
        }
    }

    override suspend fun partialSize(fileId: String, versionId: String): Long =
        withContext(dispatchers.io) {
            val partPath = partPathFor(fileId, versionId)
            if (!NSFileManager.defaultManager.fileExistsAtPath(partPath)) {
                return@withContext 0L
            }
            val file = fopen(partPath, "rb") ?: return@withContext 0L
            try {
                fseek(file, 0L.convert(), SEEK_END)
                ftell(file)
            } finally {
                fclose(file)
            }
        }

    override suspend fun promotePartial(fileId: String, versionId: String): String =
        withContext(dispatchers.io) {
            val partPath = partPathFor(fileId, versionId)
            val binPath = binPathFor(fileId, versionId)
            // Atomic publish: POSIX rename overwrites any existing `.bin` on the
            // same filesystem, so a re-download replaces the prior cache without
            // a transient missing-file window.
            require(rename(partPath, binPath) == 0) {
                "atomic rename failed: $partPath → $binPath"
            }
            "$SCHEME$binPath"
        }

    override suspend fun deletePartial(fileId: String, versionId: String): Unit =
        // NonCancellable so partial cleanup completes even if the caller is
        // cancelled mid-evict — mirrors `delete`.
        withContext(dispatchers.io + NonCancellable) {
            remove(partPathFor(fileId, versionId))
            Unit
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

    companion object {
        const val DIR_NAME = "download_cipher_cache"
        const val SCHEME = "file://"

        // Path builders on the companion (single source of truth) so the IosDownloadUrlSession
        // delegate lands the finished temp at the exact path promotePartial renames from
        // (WARN-001: independent path strings drift = lost file).
        fun binPathFor(fileId: String, versionId: String): String = "${ensureDir()}/${fileId}_$versionId.bin"

        fun partPathFor(fileId: String, versionId: String): String = "${binPathFor(fileId, versionId)}.part"

        /** Persisted URLSession resume-data blob path (keyed by fileId, versionId-independent — a pin
         *  refresh reuses the fileId). Same durable cache dir; [delete] clears it on cancel/evict. */
        fun resumeDataPathFor(fileId: String): String = "${ensureDir()}/$fileId.resume"

        private fun ensureDir(): String {
            val docs = NSFileManager.defaultManager.URLForDirectory(
                directory = NSDocumentDirectory,
                inDomain = NSUserDomainMask,
                appropriateForURL = null,
                create = false,
                error = null,
            )?.path ?: error("iOS NSDocumentDirectory unavailable")
            val dir = "$docs/$DIR_NAME"
            val manager = NSFileManager.defaultManager
            if (!manager.fileExistsAtPath(dir)) {
                manager.createDirectoryAtPath(dir, withIntermediateDirectories = true, attributes = null, error = null)
            }
            return dir
        }
    }
}
