package com.plcoding.foldio.downloads.data

import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import com.plcoding.foldio.core.domain.crypto.ChunkCipher
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.downloads.data.database.DownloadDao
import com.plcoding.foldio.downloads.data.database.DownloadEntity
import com.plcoding.foldio.downloads.domain.DownloadCacheStore
import com.plcoding.foldio.downloads.domain.DownloadRepository
import com.plcoding.foldio.downloads.domain.DownloadState
import com.plcoding.foldio.downloads.domain.DownloadStatus
import com.plcoding.foldio.externaledit.data.database.EditEnvelopeDao
import com.plcoding.foldio.externaledit.domain.EditEnvelopeCacheStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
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
    private val cacheStore: DownloadCacheStore,
    private val editEnvelopeCacheStore: EditEnvelopeCacheStore,
    private val editEnvelopeDao: EditEnvelopeDao,
    private val dispatchers: DispatcherProvider,
    private val clock: Clock = Clock.System,
) : DownloadRepository {

    override fun observeDownloads(): Flow<List<DownloadStatus>> =
        downloadDao.observeAll().map { rows -> rows.map { it.toDomain() } }

    @OptIn(ExperimentalUuidApi::class)
    override suspend fun queueDownload(
        fileId: String,
        versionId: String,
        displayName: String,
    ): Result<Unit, DataError> {
        val existing = downloadDao.byFileId(fileId)
        val existingState = existing?.state?.toStateOrNull()
        if (existingState == DownloadState.COMPLETED ||
            existingState == DownloadState.DOWNLOADING ||
            existingState == DownloadState.QUEUED ||
            existingState == DownloadState.PAUSED
        ) {
            // Idempotent: already cached or in-flight (incl. queued/paused).
            return Result.Success(Unit)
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
                )
                if (elevated) return Result.Success(Unit)
                // else fall through to the regular fetch path — the
                // helper logged + restored state before returning false.
            }
        }

        downloadDao.upsert(
            DownloadEntity(
                downloadId = downloadId,
                fileId = fileId,
                versionId = versionId,
                displayName = displayName,
                state = DownloadState.DOWNLOADING.name,
                bytesDownloaded = 0L,
                totalBytes = null,
                localCiphertextPath = null,
                sizeBytes = null,
                createdAt = existing?.createdAt ?: now,
                lastAccessedAt = existing?.lastAccessedAt,
                errorReason = null,
                wrappedDek = "",
            )
        )

        val (envelope, wrappedDek) = when (val fetched = fetchWithUrlRefresh(fileId, versionId)) {
            is Result.Success -> fetched.data.ciphertext to fetched.data.wrappedDek
            is Result.Failure -> {
                markFailed(downloadId, fileId, versionId, displayName, now, fetched.error)
                return Result.Failure(fetched.error)
            }
        }

        // Mirror the fetchWithUrlRefresh error path: route any non-cancellation
        // throwable from the cipher-store write (Android: `tmp.renameTo(file)`
        // failure, iOS: short fwrite, plus any IOException) and the subsequent
        // COMPLETED upsert through markFailed. Otherwise the row stays in
        // DOWNLOADING forever and the idempotency guard at the top of this
        // method silently returns Success on every retry, making the stuck row
        // unretryable except via cancelDownload. (Phase 6c review finding on
        // PR #126 — DownloadRepositoryImpl.kt:103.)
        val handle = try {
            cacheStore.write(fileId, versionId, envelope)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            markFailed(downloadId, fileId, versionId, displayName, now, DataError.Local.DISK_FULL)
            return Result.Failure(DataError.Local.DISK_FULL)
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
                    createdAt = existing?.createdAt ?: now,
                    lastAccessedAt = existing?.lastAccessedAt,
                    errorReason = null,
                    wrappedDek = wrappedDek,
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            // The bytes landed on disk but the DAO upsert failed — keep the
            // file orphan-collectable rather than leaving the row stuck in
            // DOWNLOADING. (Same Phase 6c finding.)
            markFailed(downloadId, fileId, versionId, displayName, now, DataError.Local.UNKNOWN)
            return Result.Failure(DataError.Local.UNKNOWN)
        }
        return Result.Success(Unit)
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
        // v1 has no streaming/resumable transfer, so a "pause" just parks the
        // row in PAUSED; the next queueDownload re-fetches from scratch. The
        // method exists so the UI can wire the control now (background phase
        // will make it a true mid-stream pause).
        val existing = downloadDao.byFileId(fileId) ?: return Result.Success(Unit)
        if (existing.state.toStateOrNull() == DownloadState.DOWNLOADING) {
            downloadDao.upsert(existing.copy(state = DownloadState.PAUSED.name))
        }
        return Result.Success(Unit)
    }

    override suspend fun cancelDownload(fileId: String) {
        val existing = downloadDao.byFileId(fileId) ?: return
        // Drop any partially-written cache bytes and the tracking row.
        cacheStore.delete(fileId, existing.versionId)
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
        )
    }

    private companion object {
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
