package com.plcoding.foldio.conflicts.data

import com.plcoding.foldio.conflicts.data.database.ConflictDao
import com.plcoding.foldio.conflicts.domain.ConflictRecord
import com.plcoding.foldio.conflicts.domain.ConflictRepository
import com.plcoding.foldio.conflicts.domain.ConflictResolutionError
import com.plcoding.foldio.conflicts.domain.ConflictStatus
import com.plcoding.foldio.core.data.network.DeviceIdProvider
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.core.logging.FoldioLogger
import com.plcoding.foldio.downloads.domain.DownloadCacheStore
import com.plcoding.foldio.downloads.domain.FileContentResolver
import com.plcoding.foldio.filemanagement.domain.FileRepository
import com.plcoding.foldio.upload.domain.BackgroundUploadScheduler
import com.plcoding.foldio.upload.domain.PendingUploadQuery
import com.plcoding.foldio.upload.domain.UploadRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlin.time.Clock

/**
 * Production [ConflictRepository]. Three roles:
 *
 *  1. R4 store wrapper: upsert / delete / observe rows from the `conflicts`
 *     table via [dao]. Unchanged from R4.
 *  2. W5' D1 EditEdit resolution: calls into [conflictApiService] for the
 *     three resolve endpoints. Keep-Both additionally orchestrates a
 *     brand-new background upload via [uploadRepository] / [scheduler] using
 *     the user's local plaintext recovered through [fileContentResolver].
 *  3. W5' D2 DeletedElsewhere resolution: client-side cleanup only. No
 *     server resolve call — the file is already gone server-side and
 *     would return 404. Cancels the now-stale pending upload, wipes cached
 *     plaintext, deletes the conflict row.
 *
 * All methods catch broad exceptions to keep the dispatcher / VM loop alive
 * (a single failed resolution must not break the conflicts surface), but
 * rethrow [CancellationException] per [[feedback_data_layer_patterns]].
 */
internal class ConflictRepositoryImpl(
    private val dao: ConflictDao,
    private val conflictApiService: ConflictApiService,
    private val pendingUploads: PendingUploadQuery,
    private val uploadRepository: UploadRepository,
    private val scheduler: BackgroundUploadScheduler,
    private val fileContentResolver: FileContentResolver,
    private val downloadCacheStore: DownloadCacheStore,
    private val fileRepository: FileRepository,
    private val deviceIdProvider: DeviceIdProvider,
    private val logger: FoldioLogger,
    private val clock: Clock = Clock.System,
) : ConflictRepository {

    override suspend fun upsertConflict(conflict: ConflictRecord) {
        dao.upsert(conflict.toEntity())
    }

    override suspend fun deleteConflict(fileId: String) {
        dao.delete(fileId)
    }

    override fun observeConflicts(): Flow<List<ConflictRecord>> =
        dao.observeAll().map { rows -> rows.map { it.toDomain() } }

    override suspend fun keepMine(
        fileId: String,
        baseVersionId: String,
        mineVersionId: String,
    ): Result<Unit, ConflictResolutionError> {
        // Server-side compare-and-swap. On success, the SSE
        // `FILE_VERSION_CONFLICT_RESOLVED` clears the local row via
        // SyncEventDispatcher.handleConflictResolved — we don't delete here.
        return when (val r = conflictApiService.keepMine(
            fileId = fileId,
            baseVersionId = baseVersionId,
            mineVersionId = mineVersionId,
        )) {
            is Result.Success -> Result.Success(Unit)
            is Result.Failure -> Result.Failure(r.error)
        }
    }

    override suspend fun keepTheirs(
        fileId: String,
        baseVersionId: String,
    ): Result<Unit, ConflictResolutionError> {
        return when (val r = conflictApiService.keepTheirs(
            fileId = fileId,
            baseVersionId = baseVersionId,
        )) {
            is Result.Success -> {
                // The user has chosen the server's version. The local pending
                // update-upload (if any) is now meaningless — cancel it so we
                // don't keep retrying against a base that the user just
                // abandoned. Best-effort: failure to cancel doesn't fail the
                // resolution (the server call already succeeded; SSE will
                // clear the conflict row).
                cancelPendingUploadFor(fileId)
                Result.Success(Unit)
            }
            is Result.Failure -> Result.Failure(r.error)
        }
    }

    override suspend fun keepBoth(
        fileId: String,
        baseVersionId: String,
        mineVersionId: String,
    ): Result<Unit, ConflictResolutionError> {
        // (a) Mint the keep-both token. Server emits SSE
        //     `..._RESOLVED(KEEP_BOTH, PENDING)` here; FINALIZED arrives after
        //     the orchestrated upload completes.
        val coordination = when (val r = conflictApiService.keepBoth(
            fileId = fileId,
            baseVersionId = baseVersionId,
            sourceVersionId = mineVersionId,
        )) {
            is Result.Success -> r.data
            is Result.Failure -> return Result.Failure(r.error)
        }

        // (b) Resolve the local plaintext for `mineVersionId`. R5.4
        //     `FileContentResolver` handles both cache-hit and cache-miss
        //     paths transparently (it falls back to a network fetch + decrypt
        //     when bytes aren't already on disk).
        val plaintext = try {
            when (val r = fileContentResolver.loadPlaintext(fileId, mineVersionId)) {
                is Result.Success -> r.data
                is Result.Failure -> {
                    logger.warn(
                        tag = TAG,
                        message = "keepBoth: failed to load plaintext for " +
                            "fileId=$fileId versionId=$mineVersionId — ${r.error}",
                    )
                    return Result.Failure(ConflictResolutionError.LocalSourceMissing)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            logger.warn(TAG, "keepBoth: plaintext load threw", e)
            return Result.Failure(ConflictResolutionError.LocalSourceMissing)
        }

        // (c) Recover the original metadata (parent folder, MIME) — try the
        //     pending upload row first (still has the user's intended values),
        //     fall back to the cached Item, then to safe defaults.
        val pending = pendingUploads.findByFileId(fileId)
        val cachedItem = fileRepository.getCachedItem(fileId)
        val parentId: String? = pending?.parentId ?: cachedItem?.parentId
        val mimeType: String = pending?.mimeType
            ?: cachedItem?.mimeType
            ?: "application/octet-stream"
        val displayName = coordination.suggestedFileName

        val source = ByteArraySourceFile(
            bytes = plaintext,
            displayName = displayName,
            mimeType = mimeType,
        )

        // (d) Enqueue the brand-new upload through the regular pipeline. The
        //     keepBothToken authorizes /uploads/initiate to mint a new fileId
        //     server-side; baseVersionId = null + existingFileId = null
        //     because this is a NEW file (not a version-update of the
        //     conflicting one).
        return try {
            when (val r = uploadRepository.upload(
                source = source,
                parentId = parentId,
                baseVersionId = null,
                keepBothToken = coordination.keepBothToken,
                existingFileId = null,
            )) {
                is Result.Success -> {
                    logger.info(
                        tag = TAG,
                        message = "keepBoth: enqueued new upload uploadId=${r.data} " +
                            "for fileId=$fileId (suggested name=$displayName)",
                    )
                    Result.Success(Unit)
                }
                is Result.Failure -> {
                    logger.warn(
                        tag = TAG,
                        message = "keepBoth: upload enqueue failed for fileId=$fileId — ${r.error}",
                    )
                    Result.Failure(ConflictResolutionError.Unknown(r.error.toString()))
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            logger.warn(TAG, "keepBoth: enqueue threw", e)
            Result.Failure(ConflictResolutionError.Unknown(e.message))
        }
    }

    override suspend fun discardLocal(
        fileId: String,
    ): Result<Unit, ConflictResolutionError> {
        return try {
            // Capture baseVersionId BEFORE cancelling — cancelPendingUploadFor
            // deletes the pending_uploads row, so a re-query afterwards returns
            // null and the cache wipe below would become dead code (EXT-004).
            // DownloadCacheStore is keyed on (fileId, versionId); we wipe the
            // only versionId we know about (the pending upload's
            // baseVersionId), which is the version the user's pending update
            // was based on.
            val baseVersionId = pendingUploads.findByFileId(fileId)?.baseVersionId
            cancelPendingUploadFor(fileId)
            baseVersionId?.let { versionId ->
                runCatching { downloadCacheStore.delete(fileId, versionId) }
                    .onFailure {
                        if (it is CancellationException) throw it
                        logger.warn(TAG, "discardLocal: cache delete failed for $fileId/$versionId", it)
                    }
            }
            dao.delete(fileId)
            Result.Success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            logger.warn(TAG, "discardLocal: failed for $fileId", e)
            Result.Failure(ConflictResolutionError.Unknown(e.message))
        }
    }

    override suspend fun saveAsNew(
        fileId: String,
    ): Result<Unit, ConflictResolutionError> {
        // D2 save-as-new: enqueue a brand-new upload (no baseVersionId, no
        // keepBothToken) using the local plaintext from the pending upload's
        // baseVersion. Recover everything from the pending row + cache.
        val pending = pendingUploads.findByFileId(fileId)
            ?: return Result.Failure(ConflictResolutionError.LocalSourceMissing)
        val baseVersionId = pending.baseVersionId
            ?: return Result.Failure(ConflictResolutionError.LocalSourceMissing)

        val plaintext = try {
            when (val r = fileContentResolver.loadPlaintext(fileId, baseVersionId)) {
                is Result.Success -> r.data
                is Result.Failure -> {
                    logger.warn(
                        tag = TAG,
                        message = "saveAsNew: failed to load plaintext for " +
                            "fileId=$fileId versionId=$baseVersionId — ${r.error}",
                    )
                    return Result.Failure(ConflictResolutionError.LocalSourceMissing)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            logger.warn(TAG, "saveAsNew: plaintext load threw", e)
            return Result.Failure(ConflictResolutionError.LocalSourceMissing)
        }

        val recoveredName = recoveredDisplayName(pending.displayName)
        val source = ByteArraySourceFile(
            bytes = plaintext,
            displayName = recoveredName,
            mimeType = pending.mimeType,
        )

        // Cancel the stale pending row BEFORE enqueueing the new upload so a
        // race on the same fileId doesn't end up with two competing Workers.
        cancelPendingUploadFor(fileId)

        return try {
            when (val r = uploadRepository.upload(
                source = source,
                parentId = pending.parentId,
                baseVersionId = null,
                keepBothToken = null,
                existingFileId = null,
            )) {
                is Result.Success -> {
                    logger.info(
                        tag = TAG,
                        message = "saveAsNew: enqueued recovery upload uploadId=${r.data} " +
                            "for fileId=$fileId as name=$recoveredName",
                    )
                    dao.delete(fileId)
                    Result.Success(Unit)
                }
                is Result.Failure -> {
                    logger.warn(
                        tag = TAG,
                        message = "saveAsNew: upload enqueue failed for fileId=$fileId — ${r.error}",
                    )
                    Result.Failure(ConflictResolutionError.Unknown(r.error.toString()))
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            logger.warn(TAG, "saveAsNew: enqueue threw", e)
            Result.Failure(ConflictResolutionError.Unknown(e.message))
        }
    }

    override suspend fun synthesizeDeletedElsewhere(
        fileId: String,
    ): Result<ConflictStatus, ConflictResolutionError> {
        // Single helper for the three D2 triggers (Path X / II / III). Body
        // lifted verbatim from the previous private
        // SyncEventDispatcher.synthesizeDeletedElsewhereIfNeeded so all three
        // callers go through one code path; de-dup is implicit via the
        // `conflicts` table PK on `fileId` + `@Upsert`.
        return try {
            val pending = pendingUploads.findByFileId(fileId)
                ?: return Result.Success(ConflictStatus.NO_CONFLICT)
            val baseVersionId = pending.baseVersionId
                ?: return Result.Success(ConflictStatus.NO_CONFLICT)

            // EXT-014 — D2 synthesis must NOT generate user-visible English
            // copy in the data layer (kmp-architecture rule). Persist the
            // structured platform identifier instead; the VM resolves it to
            // a localized `Res.string.device_label_*` resource at render
            // time. `mineDeviceName` stays null on the D2 path — its
            // non-null shape is reserved for the D1 wire-string flow where
            // the backend supplies a per-model label.
            dao.upsert(
                ConflictRecord(
                    fileId = fileId,
                    mineVersionId = baseVersionId,
                    detection = ConflictRecord.Detection.DeletedElsewhere,
                    kind = null,
                    status = ConflictRecord.STATUS_DETECTED,
                    detectedAt = clock.now().toString(),
                    mineDeviceName = null,
                    // No "theirs" in a DeletedElsewhere conflict — the
                    // other side IS the deletion. The dialog renders only
                    // the local cell.
                    theirsDeviceName = null,
                    mineSizeBytes = pending.plaintextSize,
                    theirsSizeBytes = null,
                    minePlatform = deviceIdProvider.platform,
                ).toEntity(),
            )
            logger.info(
                tag = TAG,
                message = "Synthesized DeletedElsewhere conflict for fileId=$fileId " +
                    "(pending uploadId=${pending.uploadId} baseVersionId=$baseVersionId)",
            )
            Result.Success(ConflictStatus.CONFLICT)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            logger.warn(TAG, "synthesizeDeletedElsewhere failed for $fileId", e)
            Result.Failure(ConflictResolutionError.Unknown(e.message))
        }
    }

    override suspend fun recordEditEditConflict(
        fileId: String,
        theirsVersionId: String,
        mineVersionId: String?,
        mineDeviceName: String?,
        theirsDeviceName: String?,
        mineSizeBytes: Long?,
        theirsSizeBytes: Long?,
    ): Result<Unit, ConflictResolutionError> {
        // D1 client-side synthesis from a 409 FILE_VERSION_CONFLICT response.
        // Mirrors what SyncEventDispatcher.handleConflictDetected writes when
        // the parallel SSE arrives — letting the Sync screen light up off the
        // 409 immediately, without waiting for the SSE round-trip. The SSE
        // upsert later overwrites this row by the `fileId` PK (semantically
        // identical wire data), so the two paths converge.
        //
        // The D1 wire flow keeps the backend-supplied device labels verbatim
        // in [mineDeviceName] / [theirsDeviceName] — distinct from D2 where the
        // local synthesis must use [minePlatform] (no English copy in data).
        // EXT-014: D1 uses the wire string; minePlatform stays null here.
        return try {
            dao.upsert(
                ConflictRecord(
                    fileId = fileId,
                    mineVersionId = mineVersionId,
                    detection = ConflictRecord.Detection.EditEdit(
                        theirsVersionId = theirsVersionId,
                    ),
                    kind = null,
                    status = ConflictRecord.STATUS_DETECTED,
                    detectedAt = clock.now().toString(),
                    mineDeviceName = mineDeviceName,
                    theirsDeviceName = theirsDeviceName,
                    mineSizeBytes = mineSizeBytes,
                    theirsSizeBytes = theirsSizeBytes,
                    minePlatform = null,
                ).toEntity(),
            )
            logger.info(
                tag = TAG,
                message = "Recorded EditEdit conflict from 409 for fileId=$fileId " +
                    "(theirsVersionId=$theirsVersionId mineVersionId=$mineVersionId)",
            )
            Result.Success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            logger.warn(TAG, "recordEditEditConflict failed for $fileId", e)
            Result.Failure(ConflictResolutionError.Unknown(e.message))
        }
    }

    /**
     * Cancels the most recent pending upload session for [fileId] (if any),
     * removes the row from `pending_uploads`, and is a no-op when none
     * exists. Used by both keepTheirs and the D2 discard / save-as-new paths.
     */
    private suspend fun cancelPendingUploadFor(fileId: String) {
        val pending = pendingUploads.findByFileId(fileId) ?: return
        // Best-effort Worker cancel — if the Worker is mid-chunk it will tear
        // down cooperatively; if it's already finished we're a no-op.
        runCatching { scheduler.cancelUpload(pending.uploadId) }
            .onFailure {
                if (it is CancellationException) throw it
                logger.warn(TAG, "cancelPending: scheduler.cancelUpload threw for ${pending.uploadId}", it)
            }
        // uploadRepository.cancel unconditionally deletes the row inside its
        // withContext block (see UploadRepositoryImpl.cancel) — the API call
        // failure is absorbed there, so a successful return implies the row is
        // gone. The previous belt-and-braces `pendingUploadDao.delete` was
        // dropped together with the cross-feature DAO dependency (EXT-007);
        // the only way the row survives is if cancel() throws, in which case
        // we log and continue per existing best-effort semantics.
        runCatching { uploadRepository.cancel(pending.uploadId) }
            .onFailure {
                if (it is CancellationException) throw it
                logger.warn(TAG, "cancelPending: uploadRepository.cancel threw for ${pending.uploadId}", it)
            }
    }

    /**
     * Builds the "{stem} (recovered).{ext}" display name for the D2 save-as-new
     * path. Falls back to suffix-append when there's no extension dot.
     */
    private fun recoveredDisplayName(original: String): String {
        val lastDot = original.lastIndexOf('.')
        return if (lastDot in 1 until original.length) {
            val stem = original.substring(0, lastDot)
            val ext = original.substring(lastDot) // includes the dot
            "$stem (recovered)$ext"
        } else {
            "$original (recovered)"
        }
    }

    private companion object {
        const val TAG = "ConflictRepository"
    }
}
