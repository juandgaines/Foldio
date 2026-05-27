package com.plcoding.foldio.downloads.domain

import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.Result
import kotlinx.coroutines.flow.Flow

/**
 * Program-scaffold stub (ADR-019). The stable contract that lets the Downloads
 * feature (C) IMPLEMENT and the External-Edit feature (D) CONSUME the download
 * path in parallel:
 *  - D's edit "download-gating" reads [observeDownloads] (is this file COMPLETED?)
 *    and calls [queueDownload] when it isn't.
 *  - C provides the real impl (custom Ktor downloader, ciphertext-at-rest,
 *    decrypt-on-access — ADR-019), Room v6 persistence, and projects the feed
 *    into the Sync screen (ADR-018).
 *
 * No binding is registered yet (the scaffold `downloadsModule` is empty); C adds
 * `single<DownloadRepository> { ... }`. Until then nothing injects this.
 */
interface DownloadRepository {

    /** All tracked downloads (active + completed), durable across restart. */
    fun observeDownloads(): Flow<List<DownloadStatus>>

    /**
     * Queue [fileId] (at [versionId]) for offline download. Idempotent: a file
     * already queued/downloading/completed is a no-op success. Fetches
     * ciphertext and stores it at rest (ADR-019); progress surfaces in the
     * Sync feed.
     *
     * @param displayName the file's name, supplied by the caller (which already
     *   has the [com.plcoding.foldio.filemanagement.domain.Item]). Persisted on
     *   the durable row so the feed / Offline Files render the real name and it
     *   survives process death — without the downloads layer reaching into the
     *   file-management data layer to resolve it.
     */
    suspend fun queueDownload(
        fileId: String,
        versionId: String,
        displayName: String,
    ): Result<Unit, DataError>

    /** Pause an in-flight download; resumable later. */
    suspend fun pauseDownload(fileId: String): Result<Unit, DataError>

    /** Cancel an in-flight/queued download and drop any partial bytes. Best-effort. */
    suspend fun cancelDownload(fileId: String)

    /** Remove a completed download's cached ciphertext (free space). Best-effort. */
    suspend fun evictDownload(fileId: String)
}
