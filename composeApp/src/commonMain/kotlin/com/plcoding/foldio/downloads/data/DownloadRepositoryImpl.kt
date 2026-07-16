package com.plcoding.foldio.downloads.data

import com.plcoding.foldio.core.data.paging.DataErrorException
import com.plcoding.foldio.core.domain.DiskSpaceProbe
import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import com.plcoding.foldio.core.domain.crypto.ChunkCipher
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.core.database.DownloadDao
import com.plcoding.foldio.core.database.DownloadEntity
import com.plcoding.foldio.core.database.RefreshBudgetDao
import com.plcoding.foldio.core.database.VersionDao
import com.plcoding.foldio.core.logging.FoldioLogger
import com.plcoding.foldio.core.logging.NoOpFoldioLogger
import com.plcoding.foldio.downloads.domain.BackgroundDownloadScheduler
import com.plcoding.foldio.downloads.domain.DownloadCacheStore
import com.plcoding.foldio.downloads.domain.DownloadRepository
import com.plcoding.foldio.downloads.domain.DownloadState
import com.plcoding.foldio.downloads.domain.DownloadStatus
import com.plcoding.foldio.downloads.domain.RefreshingDownload
import com.plcoding.foldio.core.database.EditEnvelopeDao
import com.plcoding.foldio.externaledit.domain.EditEnvelopeCacheStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlin.time.Clock
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/**
 * Foreground v1 [DownloadRepository] for the offline-download cache
 * (R5.4 / ADR-019).
 *
 * Flow of [queueDownload]:
 *  1. Idempotency check — a file already `QUEUED`, `DOWNLOADING`, or `COMPLETED`
 *     is a no-op success (no duplicate fetch / row churn). `PAUSED` is also
 *     treated as in-flight per the interface contract.
 *  2. Mark the Room row `DOWNLOADING` so the durable feed shows it immediately
 *     (survives process death — a restored `DOWNLOADING` row with no Worker is
 *     a resumable/failed candidate for the background phase, out of scope v1).
 *  3. `getDownloadUrl` → `fetchCiphertext` (single-shot for v1; no chunked /
 *     resumable streaming yet).
 *  4. Persist the fetched ciphertext envelope to [DownloadCacheStore]
 *     (encrypted-at-rest — it is the already-encrypted ZK envelope).
 *  5. Mark the row `COMPLETED` with the cache handle + derived plaintext size.
 *
 * Plaintext is NOT produced here — that happens lazily on access via
 * `FileContentResolver` / `FileDecryptor`, so no decrypted bytes ever touch
 * disk in this path.
 *
 * `displayName` is supplied by the caller (which already holds the
 * `filemanagement.domain.Item`) and persisted on the row. Passing it through
 * the interface keeps the downloads data layer from reaching into the
 * file-management data layer (`ItemDao`) — a cross-feature coupling — while
 * still giving the durable row the real name so it survives process death and
 * renders correctly in the feed / Offline Files without a per-emission join.
 */
internal class DownloadRepositoryImpl(
    private val apiService: DownloadApiService,
    private val downloadDao: DownloadDao,
    private val versionDao: VersionDao,
    private val refreshBudgetDao: RefreshBudgetDao,
    private val cacheStore: DownloadCacheStore,
    private val editEnvelopeCacheStore: EditEnvelopeCacheStore,
    private val editEnvelopeDao: EditEnvelopeDao,
    private val scheduler: BackgroundDownloadScheduler,
    private val diskSpaceProbe: DiskSpaceProbe,
    private val dispatchers: DispatcherProvider,
    // Bug C — tap-path visibility: log the QUEUED->enqueue handoff and the
    // QUEUED->DOWNLOADING flip so a stuck 'Available offline' download can be
    // traced (whether the transfer ever actually started). Defaults to a no-op
    // for tests; production DI supplies the real logger.
    private val logger: FoldioLogger = NoOpFoldioLogger,
    private val clock: Clock = Clock.System,
) : DownloadRepository {

    override fun observeDownloads(): Flow<List<DownloadStatus>> =
        downloadDao.observeAll().map { rows -> rows.map { it.toDomain() } }

    /**
     * Issue #281 — the in-flight pinned-refresh window the `downloads` feed can't
     * see. `RefreshBudgetDao.observePending()` is a reactive view of every
     * `refresh_budget` row still at `PENDING` (queued/running); a row exists for
     * the file from refresh-enqueue until [refreshDownload] (via the Slice 2/3/4
     * runners) marks it DONE. Project to the bare `fileId` set the VMs need for
     * the badge — `distinctUntilChanged` so a no-op re-emit (an unrelated column
     * churn that leaves the PENDING fileId set unchanged) doesn't ripple a fresh
     * map down the long-lived `combine` (this repo's combine→flatMapLatest
     * teardown pitfall).
     */
    override fun observeRefreshingFileIds(): Flow<Set<String>> =
        refreshBudgetDao.observePending()
            .map { rows -> rows.map { it.fileId }.toSet() }
            .distinctUntilChanged()

    /**
     * #282 — joins the COMPLETED `downloads` row for the file name (the
     * `refresh_budget` row carries none). versionNumber is the refresh TARGET, not
     * the stale on-disk one, so the feed shows where it's headed.
     */
    override fun observeRefreshing(): Flow<List<RefreshingDownload>> =
        refreshBudgetDao.observePending()
            .map { rows ->
                rows.map { row ->
                    val dl = downloadDao.byFileId(row.fileId)
                    RefreshingDownload(
                        fileId = row.fileId,
                        displayName = dl?.displayName ?: row.fileId,
                        versionNumber = resolveVersionNumber(row.targetVersionId),
                    )
                }
            }
            .distinctUntilChanged()

    @OptIn(ExperimentalUuidApi::class)
    override suspend fun queueDownload(
        fileId: String,
        versionId: String,
        displayName: String,
        versionNumber: Int?,
    ): Result<Unit, DataError> {
        val existing = downloadDao.byFileId(fileId)
        val existingState = existing?.state?.toStateOrNull()
        if (existingState == DownloadState.COMPLETED) {
            // Already cached at rest — nothing to do.
            return Result.Success(Unit)
        }
        if (existing != null &&
            (existingState == DownloadState.DOWNLOADING ||
                existingState == DownloadState.QUEUED ||
                existingState == DownloadState.PAUSED)
        ) {
            // In-flight — OR a zombie row left behind by a Worker that died (or a
            // no-op scheduler in a partial rollout). Don't recreate the row; just
            // (re)ensure a background Worker is scheduled. enqueueUniqueWork(KEEP)
            // dedups — a live Worker is kept, a missing one is recreated — so this
            // self-heals a QUEUED/DOWNLOADING row that has no live work behind it
            // (otherwise a re-tap would be a silent no-op and the row stays stuck).
            //
            // Key on the EXISTING row's version, NOT the call parameter: the
            // Worker runs resumeDownload(fileId), which streams into the
            // `(fileId, existing.versionId).part`. If the param version differs
            // (SSE advanced the server version while this row is in-flight and
            // the user re-taps), keying on the param would spawn a SECOND Worker
            // under a different unique key — KEEP can't dedup mismatched keys —
            // and both would stream into the same .part, corrupting chunk
            // alignment (AEAD failure at decrypt). Migrating a pin to a newer
            // version is refreshDownload's job, not this self-heal branch.
            scheduler.enqueueDownload(fileId, existing.versionId)
            return Result.Success(Unit)
        }

        // Coarse disk-full guard for instant feedback at tap time; the precise
        // size-aware check runs in resumeDownload once getDownloadUrl discloses
        // the envelope size.
        if (diskSpaceProbe.availableBytes() < DISK_HEADROOM_BYTES) {
            return Result.Failure(DataError.Local.DISK_FULL)
        }

        val now = clock.now().toEpochMilliseconds()
        val downloadId = existing?.downloadId ?: Uuid.random().toString()

        // ADR-026 §1 + Phase E — pin elevation. If the warm cache already
        // holds the exact (fileId, versionId) the user is pinning, promote
        // those bytes into the persistent cache instead of re-fetching
        // from the network. Saves a round-trip for files the user opened
        // for Edit and then explicitly chose to Download.
        //
        // The warm entry's `wrappedDek` and `byteSize` carry over; we
        // recompute `plaintextSize` from the envelope size to match
        // [queueDownload]'s COMPLETED upsert below. After the persistent
        // write commits, the warm row + file are deleted — they're now
        // duplicated in the persistent cache and there's no value in
        // keeping the parallel entry.
        val warmRow = editEnvelopeDao.byFileVersion(fileId, versionId)
        if (warmRow != null && warmRow.wrappedDek.isNotEmpty()) {
            val warmBytes = editEnvelopeCacheStore.read(fileId, versionId)
            if (warmBytes != null) {
                val elevated = elevateWarmToPersistent(
                    downloadId = downloadId,
                    fileId = fileId,
                    versionId = versionId,
                    displayName = displayName,
                    envelope = warmBytes,
                    wrappedDek = warmRow.wrappedDek,
                    createdAt = existing?.createdAt ?: now,
                    lastAccessedAt = existing?.lastAccessedAt,
                    versionNumber = versionNumber,
                )
                if (elevated) return Result.Success(Unit)
                // else fall through to the regular fetch path — the
                // helper logged + restored state before returning false.
            }
        }

        // W5b — enqueue-and-return. Persist a durable QUEUED row, then hand off
        // to the background runner; the ranged fetch + cache write happen in the
        // Worker / BGTask via [resumeDownload]. The row starts QUEUED (the Worker
        // flips it to DOWNLOADING); the idempotency guard above already treats
        // QUEUED as in-flight, so a double-tap is a no-op.
        val queued = DownloadEntity(
            downloadId = downloadId,
            fileId = fileId,
            versionId = versionId,
            displayName = displayName,
            state = DownloadState.QUEUED.name,
            bytesDownloaded = 0L,
            totalBytes = null,
            localCiphertextPath = null,
            sizeBytes = null,
            createdAt = existing?.createdAt ?: now,
            lastAccessedAt = existing?.lastAccessedAt,
            errorReason = null,
            wrappedDek = "",
            // VM-supplied display number (Unit 4) — carried to the COMPLETED row
            // by resumeDownload so the Offline list shows v{N} even for a file
            // whose version history was never opened (downloads stays decoupled
            // from the versioning feature; the VM resolves the number).
            versionNumber = versionNumber,
        )
        if (existing != null) {
            // Re-queueing a FAILED row (the only non-skip state left) — replace it
            // in place (same downloadId); any `.part` is kept for resume.
            downloadDao.upsert(queued)
        } else if (!downloadDao.queueIfAbsent(queued)) {
            // Lost the double-tap race — a concurrent queueDownload already
            // inserted the row + enqueued. No-op (queueIfAbsent is @Transaction).
            return Result.Success(Unit)
        }
        logger.info(
            tag = TAG,
            message = "queueDownload: row QUEUED (fileId=$fileId, versionId=$versionId) -> scheduler.enqueue",
        )
        scheduler.enqueueDownload(fileId, versionId)
        return Result.Success(Unit)
    }

    override suspend fun resumeDownload(fileId: String): Result<Unit, DataError> {
        val existing = downloadDao.byFileId(fileId) ?: return Result.Success(Unit)
        val versionId = existing.versionId
        if (existing.state.toStateOrNull() == DownloadState.COMPLETED &&
            existing.localCiphertextPath != null
        ) {
            // Idempotent re-run (e.g. a duplicate Worker) — already done.
            return Result.Success(Unit)
        }
        logger.info(
            tag = TAG,
            message = "resumeDownload: QUEUED->DOWNLOADING (fileId=$fileId, versionId=$versionId) — transfer starting",
        )
        downloadDao.upsert(existing.copy(state = DownloadState.DOWNLOADING.name, errorReason = null))

        var urlInfo = when (val r = apiService.getDownloadUrl(fileId, versionId)) {
            is Result.Success -> r.data
            // Leave the row DOWNLOADING — a transient failure is retried by the
            // Worker; the `.part` (if any) is untouched.
            is Result.Failure -> return Result.Failure(r.error)
        }

        // Size-aware disk precondition. Upper bound = (chunkSize + overhead) *
        // chunkCount; the final chunk is smaller, so this slightly over-reserves
        // (the safe direction). Subtract what the `.part` already holds.
        val expectedEnvelope =
            (urlInfo.chunkSize.toLong() + ChunkCipher.OVERHEAD_BYTES) * urlInfo.chunkCount
        val remaining =
            (expectedEnvelope - cacheStore.partialSize(fileId, versionId)).coerceAtLeast(0L)
        if (diskSpaceProbe.availableBytes() < remaining + DISK_HEADROOM_BYTES) {
            markFailed(
                existing.downloadId, fileId, versionId, existing.displayName,
                existing.createdAt, DataError.Local.DISK_FULL,
            )
            return Result.Failure(DataError.Local.DISK_FULL)
        }
        // Surface the total in the row while it downloads.
        downloadDao.upsert(existing.copy(state = DownloadState.DOWNLOADING.name, totalBytes = expectedEnvelope))

        // One open-ended `Range: bytes=partialSize-` returns the whole remainder
        // in a single streamed 206 (or 200=restart / 416=already-complete). A
        // mid-stream drop throws → Failure, but the bytes already streamed are on
        // the `.part` for the next resume. Refresh the presigned URL once on a
        // 403/404 expiry.
        when (val first = streamFromPartial(existing, versionId, urlInfo.url, expectedEnvelope)) {
            is Result.Success -> Unit
            is Result.Failure -> {
                if (first.error == DataError.Remote.FORBIDDEN ||
                    first.error == DataError.Remote.NOT_FOUND
                ) {
                    urlInfo = when (val u = apiService.getDownloadUrl(fileId, versionId)) {
                        is Result.Success -> u.data
                        is Result.Failure -> return Result.Failure(u.error)
                    }
                    when (val retry = streamFromPartial(existing, versionId, urlInfo.url, expectedEnvelope)) {
                        is Result.Success -> Unit
                        is Result.Failure -> return Result.Failure(retry.error)
                    }
                } else {
                    return Result.Failure(first.error)
                }
            }
        }

        // The `.part` now holds the full envelope — promote it atomically and
        // settle the row COMPLETED with the per-version wrappedDek (decrypt-on-
        // access reads it later).
        val envelopeSize = cacheStore.partialSize(fileId, versionId)
        val handle = try {
            cacheStore.promotePartial(fileId, versionId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            markFailed(
                existing.downloadId, fileId, versionId, existing.displayName,
                existing.createdAt, DataError.Local.DISK_FULL,
            )
            return Result.Failure(DataError.Local.DISK_FULL)
        }
        try {
            downloadDao.upsert(
                existing.copy(
                    state = DownloadState.COMPLETED.name,
                    bytesDownloaded = envelopeSize,
                    totalBytes = envelopeSize,
                    localCiphertextPath = handle,
                    sizeBytes = plaintextSizeFromEnvelope(envelopeSize),
                    errorReason = null,
                    wrappedDek = urlInfo.wrappedDek,
                    partialPath = null,
                    // VM-supplied number (persisted on the QUEUED row) wins; the
                    // DAO read is the fallback for rows queued before Unit 4.
                    versionNumber = existing.versionNumber ?: resolveVersionNumber(versionId),
                ),
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            markFailed(
                existing.downloadId, fileId, versionId, existing.displayName,
                existing.createdAt, DataError.Local.UNKNOWN,
            )
            return Result.Failure(DataError.Local.UNKNOWN)
        }
        return Result.Success(Unit)
    }

    /**
     * Streams `Range: bytes=partialSize-` straight onto the `.part` by collecting
     * the [RangeEvent] flow: a `200`-restart [RangeEvent.Header] truncates the
     * `.part` (deletePartial) before the first [RangeEvent.Chunk] appends, so the
     * bytes always land from the right offset. HTTP errors arrive as
     * [DataErrorException]; a mid-stream socket drop arrives as a generic
     * exception — either way the bytes already appended survive on the `.part`.
     *
     * As chunks land it updates the durable row's `bytesDownloaded` (throttled to
     * every [PROGRESS_UPDATE_BYTES]) so [observeDownloads]'s `progressFraction`
     * advances live — the Sync feed shows a real progress bar and the Worker's
     * foreground notification can mirror it (W5b progress, ADR-018).
     */
    private suspend fun streamFromPartial(
        existing: DownloadEntity,
        versionId: String,
        url: String,
        expectedEnvelope: Long,
    ): Result<Unit, DataError> {
        val fileId = existing.fileId
        var written = cacheStore.partialSize(fileId, versionId)
        var lastReported = written
        return try {
            apiService.fetchCiphertextRangeStreaming(url = url, startByte = written).collect { event ->
                when (event) {
                    is RangeEvent.Header ->
                        if (event.isFullRestart) {
                            cacheStore.deletePartial(fileId, versionId)
                            written = 0L
                            lastReported = 0L
                        }
                    is RangeEvent.Chunk -> {
                        cacheStore.appendPartial(fileId, versionId, event.bytes)
                        written += event.bytes.size
                        if (written - lastReported >= PROGRESS_UPDATE_BYTES) {
                            lastReported = written
                            downloadDao.upsert(
                                existing.copy(
                                    state = DownloadState.DOWNLOADING.name,
                                    bytesDownloaded = written.coerceAtMost(expectedEnvelope),
                                    totalBytes = expectedEnvelope,
                                ),
                            )
                        }
                    }
                }
            }
            Result.Success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: DataErrorException) {
            // Mapped HTTP status (403/404 URL expiry → caller refreshes; others
            // are retryable transients).
            Result.Failure(e.dataError)
        } catch (e: Exception) {
            // Mid-stream transport drop (socket timeout / connection reset). The
            // bytes already appended survive on the .part; map to a transient code
            // so the Worker retries and resumes from the cursor (not a dead end).
            Result.Failure(DataError.Remote.REQUEST_TIMEOUT)
        }
    }

    @OptIn(ExperimentalUuidApi::class)
    override suspend fun refreshDownload(
        fileId: String,
        newVersionId: String,
    ): Result<Unit, DataError> {
        val existing = downloadDao.byFileId(fileId)
        if (existing == null) {
            // No pin to refresh — caller should use queueDownload instead.
            // Returning Success keeps the call site simple (Phase I just
            // calls and moves on); a missing pin means the user never
            // explicitly downloaded the file, so the warm-cache leg of
            // resolvePlaintext takes over.
            return Result.Success(Unit)
        }
        if (existing.versionId == newVersionId &&
            existing.state == DownloadState.COMPLETED.name
        ) {
            // Pin already at the requested version — no-op.
            return Result.Success(Unit)
        }

        // Stash the previous versionId so we can drop its cached bytes
        // after the new ones land (the persistent cache is keyed on
        // (fileId, versionId), so the new write doesn't clobber the
        // old file — eviction has to be explicit).
        val previousVersionId = existing.versionId

        val (envelope, wrappedDek) = when (val fetched = fetchWithUrlRefresh(fileId, newVersionId)) {
            is Result.Success -> fetched.data.ciphertext to fetched.data.wrappedDek
            is Result.Failure -> {
                // Refresh failure — leave the existing pin alone (the user
                // can still open the old version offline). Don't mark
                // FAILED; that would imply the original download broke.
                return Result.Failure(fetched.error)
            }
        }

        val handle = try {
            cacheStore.write(fileId, newVersionId, envelope)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            return Result.Failure(DataError.Local.DISK_FULL)
        }
        val plaintextSize = plaintextSizeFromEnvelope(envelope.size.toLong())

        try {
            downloadDao.upsert(
                DownloadEntity(
                    downloadId = existing.downloadId,
                    fileId = fileId,
                    versionId = newVersionId,
                    displayName = existing.displayName,
                    state = DownloadState.COMPLETED.name,
                    bytesDownloaded = envelope.size.toLong(),
                    totalBytes = envelope.size.toLong(),
                    localCiphertextPath = handle,
                    sizeBytes = plaintextSize,
                    createdAt = existing.createdAt,
                    lastAccessedAt = existing.lastAccessedAt,
                    errorReason = null,
                    wrappedDek = wrappedDek,
                    // Proactive refresh to a NEW version — the DAO carries it
                    // (the refresh path runs after a version-list sync).
                    versionNumber = resolveVersionNumber(newVersionId),
                ),
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            return Result.Failure(DataError.Local.UNKNOWN)
        }

        // Best-effort cleanup of the superseded version's bytes — failure
        // here just leaves an orphan file on disk (no row points at it
        // now), which is fine for cleanup-by-uninstall and bounded by the
        // platform store's own conventions. The previous row was REPLACED
        // by the upsert above (same downloadId+fileId), so no Room delete
        // is needed.
        if (previousVersionId != newVersionId) {
            try {
                cacheStore.delete(fileId, previousVersionId)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                // ignore — orphan handled by next pin elevation or app uninstall
            }
        }
        return Result.Success(Unit)
    }

    override suspend fun pauseDownload(fileId: String): Result<Unit, DataError> {
        // W5b — a real mid-stream pause now: cancel the Worker and KEEP the
        // `.part`, so resuming continues from where it stopped. (No user-facing
        // Pause control ships in v1, but the partial-retention also benefits the
        // cold-start resume path.)
        val existing = downloadDao.byFileId(fileId) ?: return Result.Success(Unit)
        val state = existing.state.toStateOrNull()
        if (state == DownloadState.DOWNLOADING || state == DownloadState.QUEUED) {
            scheduler.cancelDownload(fileId, existing.versionId)
            downloadDao.upsert(existing.copy(state = DownloadState.PAUSED.name))
        }
        return Result.Success(Unit)
    }

    override suspend fun cancelDownload(fileId: String) {
        val existing = downloadDao.byFileId(fileId) ?: return
        scheduler.cancelDownload(fileId, existing.versionId)
        // Drop any completed bytes AND any in-flight partial, then the row.
        cacheStore.delete(fileId, existing.versionId)
        cacheStore.deletePartial(fileId, existing.versionId)
        downloadDao.delete(fileId)
    }

    override suspend fun evictDownload(fileId: String) {
        val existing = downloadDao.byFileId(fileId) ?: return
        cacheStore.delete(fileId, existing.versionId)
        downloadDao.delete(fileId)
    }

    /**
     * Promotes a warm-cache entry to the persistent cache (ADR-026 Phase E).
     * Returns `true` if the persistent write + Row insert + warm cleanup
     * all succeed — the caller can short-circuit. Returns `false` on any
     * failure; the caller falls through to the regular network fetch path.
     *
     * Half-success states are intentionally lenient:
     *  - If the warm cleanup fails after the persistent write commits, the
     *    next sweeper pass cleans the orphan up. We don't roll back the
     *    persistent write — it's authoritative now.
     *  - If the persistent write or Row upsert fails, we fall through to
     *    the network fetch path which exercises the same code paths and
     *    will surface the same problem (or recover).
     */
    private suspend fun elevateWarmToPersistent(
        downloadId: String,
        fileId: String,
        versionId: String,
        displayName: String,
        envelope: ByteArray,
        wrappedDek: String,
        createdAt: Long,
        lastAccessedAt: Long?,
        versionNumber: Int?,
    ): Boolean {
        val handle = try {
            cacheStore.write(fileId, versionId, envelope)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            return false
        }
        val plaintextSize = plaintextSizeFromEnvelope(envelope.size.toLong())
        try {
            downloadDao.upsert(
                DownloadEntity(
                    downloadId = downloadId,
                    fileId = fileId,
                    versionId = versionId,
                    displayName = displayName,
                    state = DownloadState.COMPLETED.name,
                    bytesDownloaded = envelope.size.toLong(),
                    totalBytes = envelope.size.toLong(),
                    localCiphertextPath = handle,
                    sizeBytes = plaintextSize,
                    createdAt = createdAt,
                    lastAccessedAt = lastAccessedAt,
                    errorReason = null,
                    wrappedDek = wrappedDek,
                    versionNumber = versionNumber ?: resolveVersionNumber(versionId),
                ),
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            // Persistent bytes are on disk but Row insert failed — the
            // sweeper will leave the file (no Row pointing at it) and the
            // next queueDownload retry will re-write it. Returning false
            // makes the current call fall through to the network path,
            // which will re-write the same bytes + Row.
            return false
        }
        // Best-effort warm cleanup — orphan-tolerant.
        try {
            editEnvelopeDao.delete(fileId, versionId)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            // ignore — sweeper will reap
        }
        try {
            editEnvelopeCacheStore.delete(fileId, versionId)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            // ignore — sweeper will reap
        }
        return true
    }

    private suspend fun markFailed(
        downloadId: String,
        fileId: String,
        versionId: String,
        displayName: String,
        createdAt: Long,
        error: DataError,
    ) {
        downloadDao.upsert(
            DownloadEntity(
                downloadId = downloadId,
                fileId = fileId,
                versionId = versionId,
                displayName = displayName,
                state = DownloadState.FAILED.name,
                bytesDownloaded = 0L,
                totalBytes = null,
                localCiphertextPath = null,
                sizeBytes = null,
                createdAt = createdAt,
                lastAccessedAt = null,
                errorReason = error.toString(),
                wrappedDek = "",
            )
        )
    }

    /**
     * Fetches the ciphertext + the per-version `wrappedDek` from the
     * `/download-url` response (ADR-023), transparently re-requesting the
     * presigned URL once if the first fetch reports it expired (403/404 against
     * the 15-min S3 TTL). Mirrors `DefaultFileContentResolver.fetchWithUrlRefresh`.
     *
     * Returns both so the COMPLETED upsert can persist `wrappedDek` on the
     * `downloads` row — that's what enables the External-Edit cache-hit
     * shortcut to decrypt offline (issue #188) without re-issuing the
     * `download-url` call on every open.
     */
    private suspend fun fetchWithUrlRefresh(
        fileId: String,
        versionId: String,
    ): Result<FetchedEnvelope, DataError> {
        val firstUrl = when (val r = apiService.getDownloadUrl(fileId, versionId)) {
            is Result.Success -> r.data
            is Result.Failure -> return Result.Failure(r.error)
        }
        when (val r = apiService.fetchCiphertext(firstUrl.url)) {
            is Result.Success -> return Result.Success(
                FetchedEnvelope(ciphertext = r.data, wrappedDek = firstUrl.wrappedDek),
            )
            is Result.Failure -> {
                val expired = r.error == DataError.Remote.FORBIDDEN ||
                    r.error == DataError.Remote.NOT_FOUND
                if (!expired) return Result.Failure(r.error)
            }
        }
        val freshUrl = when (val r = apiService.getDownloadUrl(fileId, versionId)) {
            is Result.Success -> r.data
            is Result.Failure -> return Result.Failure(r.error)
        }
        return when (val r = apiService.fetchCiphertext(freshUrl.url)) {
            is Result.Success -> Result.Success(
                FetchedEnvelope(ciphertext = r.data, wrappedDek = freshUrl.wrappedDek),
            )
            is Result.Failure -> Result.Failure(r.error)
        }
    }

    /** Ciphertext envelope + the per-version DEK envelope needed to decrypt it. */
    private data class FetchedEnvelope(
        val ciphertext: ByteArray,
        val wrappedDek: String,
    )

    /**
     * Best-effort resolution of a [versionId]'s display number (#162 Unit 4)
     * from the cache-first `versions` table — the same store the version-history
     * screen reads. Persisted onto the COMPLETED `downloads` row so the Offline
     * Files list can render `· v{N} ·` without a per-emission join.
     *
     * Returns null when the version was never cached locally. The primary source
     * for the pin paths is the [queueDownload] `versionNumber` argument the VM
     * supplies (resolved there against the versioning feature — the downloads
     * data layer stays decoupled from it); this DAO read is only the fallback for
     * the internal resume / proactive-refresh paths, where the QUEUED row already
     * carries the VM-supplied number. A null is non-blocking — the row renders
     * without the version segment rather than failing the download.
     */
    private suspend fun resolveVersionNumber(versionId: String): Int? =
        versionDao.getById(versionId)?.versionNumber

    private fun DownloadEntity.toDomain(): DownloadStatus {
        val domainState = state.toStateOrNull() ?: DownloadState.FAILED
        val progress = when (domainState) {
            DownloadState.DOWNLOADING ->
                if (totalBytes != null && totalBytes > 0) {
                    (bytesDownloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
                } else 0f
            else -> 0f
        }
        return DownloadStatus(
            fileId = fileId,
            versionId = versionId,
            displayName = displayName,
            state = domainState,
            progressFraction = progress,
            sizeBytes = sizeBytes,
            versionNumber = versionNumber,
        )
    }

    private companion object {
        /** Free-space headroom required beyond the download's own size (W5b). */
        const val DISK_HEADROOM_BYTES = 50L * 1024 * 1024

        /** Log tag for the tap-path download trace (Bug C). */
        const val TAG = "Downloads"

        /**
         * Throttle for live `bytesDownloaded` row updates while streaming — one
         * DB write per ~4 MiB of ciphertext (not per 64 KiB stream window, which
         * would be ~1300 writes for an 80 MB file). Keeps `progressFraction`
         * moving smoothly for the Sync feed + notification without DB churn.
         */
        const val PROGRESS_UPDATE_BYTES = 4L * 1024 * 1024

        /**
         * Recovers the original plaintext byte count from the encrypted
         * envelope size. Per [ChunkCipher], `E = P + chunkCount * OVERHEAD`
         * and `chunkCount = ceil(P / CHUNK_SIZE)`. Each full plaintext chunk
         * contributes `CHUNK_SIZE + OVERHEAD` wire bytes, so the number of
         * full chunks is `E / (CHUNK_SIZE + OVERHEAD)`; whatever remains is
         * the final (possibly short) chunk minus its overhead.
         */
        fun plaintextSizeFromEnvelope(envelopeSize: Long): Long {
            if (envelopeSize <= 0L) return 0L
            val wireFull = (ChunkCipher.CHUNK_SIZE_BYTES + ChunkCipher.OVERHEAD_BYTES).toLong()
            val fullChunks = envelopeSize / wireFull
            val remainder = envelopeSize - fullChunks * wireFull
            val lastPlain = if (remainder > 0L) remainder - ChunkCipher.OVERHEAD_BYTES else 0L
            return fullChunks * ChunkCipher.CHUNK_SIZE_BYTES + lastPlain.coerceAtLeast(0L)
        }
    }
}

private fun String.toStateOrNull(): DownloadState? =
    DownloadState.entries.firstOrNull { it.name == this }
