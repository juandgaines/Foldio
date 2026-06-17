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
     * Reactive set of `fileId`s with an in-flight *pinned refresh* (issue #281).
     *
     * A pinned-for-offline file that is refreshing to a newer server version
     * keeps its `downloads` row at COMPLETED (the OLD version stays readable
     * offline) and tracks the in-flight refresh in a SEPARATE `refresh_budget`
     * table. [observeDownloads] therefore never sees the refresh — the row never
     * leaves COMPLETED — so the badge would stay green "Available" the whole time.
     *
     * This flow exposes that otherwise-invisible window: a `fileId` is in the set
     * while its proactive refresh is PENDING (queued/running) and drops out when
     * the refresh completes (the row is marked DONE / removed). The Files / Home /
     * Recents ViewModels fold this into their per-item facet map and map any
     * member to [com.plcoding.foldio.core.designsystem.components.ItemSyncFacet.SYNCING]
     * — an Activity-tier facet that wins over the COMPLETED→AVAILABLE offline
     * readiness, so the row shows Syncing for the duration of the refresh:
     * Available → (refresh enqueued) Syncing → (done) Available.
     */
    fun observeRefreshingFileIds(): Flow<Set<String>>

    /**
     * In-flight pinned refreshes (`refresh_budget` PENDING) joined with the
     * COMPLETED `downloads` row for the display name, for the unified Sync feed
     * (#282). Where [observeRefreshingFileIds] yields bare ids for the per-item
     * badges, this yields a richer row (name + version) so the feed can render an
     * indeterminate "Updating…" entry. Default is empty so non-sync
     * consumers/fakes need not implement it.
     */
    fun observeRefreshing(): Flow<List<RefreshingDownload>> =
        kotlinx.coroutines.flow.flowOf(emptyList())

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
     * @param versionNumber the downloaded version's display number (`v{N}`),
     *   resolved by the caller (the VM coordinates with the versioning feature).
     *   Persisted on the row so the Offline list shows `· v{N} ·` even for a file
     *   whose version history was never fetched locally (e.g. a directly-pinned
     *   image). Pass null when unknown — the row falls back to the locally cached
     *   `versions` table and otherwise renders without the version segment. This
     *   keeps the downloads data layer decoupled from the versioning feature.
     */
    suspend fun queueDownload(
        fileId: String,
        versionId: String,
        displayName: String,
        versionNumber: Int? = null,
    ): Result<Unit, DataError>

    /**
     * Replace an existing persistent download entry with a fresh version
     * pulled from the server (ADR-026 §5 / Phase I — lazy refresh on
     * Edit-open). Used when a pinned file's `currentVersionId` has advanced
     * and the user opens it for Edit while online. The new ciphertext +
     * `wrappedDek` upsert in place; the row's `pin` intent survives
     * (the user pinned this fileId — the persistent cache just got
     * refreshed to a newer versionId).
     *
     * Idempotent: a refresh request matching the existing pinned versionId
     * is a no-op success. Errors are surfaced like [queueDownload].
     */
    suspend fun refreshDownload(
        fileId: String,
        newVersionId: String,
    ): Result<Unit, DataError>

    /**
     * Worker / BGTask entry point (W5b / Gap B): resume the queued download of
     * [fileId] from wherever its `.part` left off — a `Range: bytes=partialSize-`
     * fetch streamed onto the partial, then an atomic promote to the final `.bin`
     * + COMPLETED upsert. Survives app-kill: the `.part` + the durable
     * QUEUED/DOWNLOADING row are all the next run needs.
     *
     * No master key needed — downloads store ciphertext at rest; decryption is
     * on-access (ADR-019). Transient failures leave the `.part` + row in place so
     * the Worker's own retry resumes; terminal failures mark the row FAILED.
     */
    suspend fun resumeDownload(fileId: String): Result<Unit, DataError>

    /** Pause an in-flight download; resumable later. */
    suspend fun pauseDownload(fileId: String): Result<Unit, DataError>

    /** Cancel an in-flight/queued download and drop any partial bytes. Best-effort. */
    suspend fun cancelDownload(fileId: String)

    /** Remove a completed download's cached ciphertext (free space). Best-effort. */
    suspend fun evictDownload(fileId: String)
}
