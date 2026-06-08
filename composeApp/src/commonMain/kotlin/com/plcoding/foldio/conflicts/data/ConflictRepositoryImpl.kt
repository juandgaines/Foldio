package com.plcoding.foldio.conflicts.data

import com.plcoding.foldio.conflicts.data.database.ConflictDao
import com.plcoding.foldio.conflicts.domain.ConflictRecord
import com.plcoding.foldio.conflicts.domain.ConflictRepository
import com.plcoding.foldio.conflicts.domain.ConflictResolutionError
import com.plcoding.foldio.conflicts.domain.ConflictStatus
import com.plcoding.foldio.core.data.network.DeviceIdProvider
import com.plcoding.foldio.core.domain.crypto.MasterKeyVault
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.core.logging.FoldioLogger
import com.plcoding.foldio.upload.domain.BackgroundUploadScheduler
import com.plcoding.foldio.upload.domain.PendingUploadQuery
import com.plcoding.foldio.upload.domain.PreservedTempDecoder
import com.plcoding.foldio.upload.domain.UploadError
import com.plcoding.foldio.upload.domain.UploadRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlin.time.Clock

/**
 * Production [ConflictRepository] (ADR-025).
 *
 * Three roles:
 *
 *  1. R4 store wrapper: upsert / delete / observe rows from the `conflicts`
 *     table via [dao]. Unchanged from R4.
 *  2. Client-local resolution: [keepMine] / [saveAsNew] / [discardLocal].
 *     The first two route through [uploadRepository.upload] with the
 *     preserved temp blob's plaintext; the third is purely local
 *     cleanup. No server `/resolve/...` endpoint exists — the phantom
 *     `ConflictApiService` was deleted alongside this rewrite.
 *  3. D1 / D2 synthesis bridges ([recordEditEditConflict],
 *     [synthesizeDeletedElsewhere]) — unchanged from the pre-ADR-025
 *     implementation. The Sync screen + ConflictResolutionViewModel both
 *     observe via [observeConflicts].
 *
 * All methods rethrow [CancellationException] per
 * [[feedback_data_layer_patterns]]; other throwables map to
 * [ConflictResolutionError.Unknown] so a single failed resolution doesn't
 * tear down the dispatcher / VM loop.
 */
internal class ConflictRepositoryImpl(
    private val dao: ConflictDao,
    private val pendingUploads: PendingUploadQuery,
    private val uploadRepository: UploadRepository,
    private val scheduler: BackgroundUploadScheduler,
    private val preservedTempDecoder: PreservedTempDecoder,
    private val masterKeyVault: MasterKeyVault,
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

    // ------------------------------------------------------------------------
    // ADR-025 — Keep Mine / Save As New / Discard
    // ------------------------------------------------------------------------

    override suspend fun keepMine(
        fileId: String,
    ): Result<Unit, ConflictResolutionError> {
        return try {
            val pending = pendingUploads.findByFileId(fileId)
                ?: return Result.Failure(ConflictResolutionError.LocalSourceMissing)
            val masterKey = masterKeyVault.get()
                ?: return Result.Failure(ConflictResolutionError.LocalSourceMissing)
            val plaintext = preservedTempDecoder.decryptPreservedTemp(pending, masterKey)
                ?: return Result.Failure(ConflictResolutionError.LocalSourceMissing)

            val source = ByteArraySourceFile(
                bytes = plaintext,
                displayName = pending.displayName,
                mimeType = pending.mimeType,
            )

            // Read the conflict's theirsVersionId BEFORE we cancel the
            // stale row + start the new upload. The conflict row's lifecycle
            // is independent of the pending_uploads row; reading it up front
            // makes the failure mode "no conflict row" (returns
            // LocalSourceMissing) explicit instead of letting the upload
            // attempt continue with a missing base. See fix-loop 1r below.
            val conflictRow = dao.findByFileId(fileId)
                ?: return Result.Failure(ConflictResolutionError.LocalSourceMissing)
            // EditEdit conflicts carry theirsVersionId (the server's current
            // version at conflict-detect time, i.e. what the OCC racing
            // upload uncovered). DeletedElsewhere has no such value — Keep
            // Mine is unavailable for D2 (the D2 dialog offers Discard /
            // Save as new copy instead), so we never reach this path with a
            // null theirsVersionId in practice. Defensive guard preserves
            // the invariant.
            val theirsVersionId = conflictRow.theirsVersionId
                ?: return Result.Failure(ConflictResolutionError.LocalSourceMissing)

            // Cancel the stale conflict-awaiting row + wipe its temp BEFORE
            // enqueueing the new overwrite upload. The plaintext is already
            // in memory (decryptPreservedTemp above), so the source temp can
            // be safely wiped now. If we cancelled AFTER upload(...) instead,
            // `cancelPendingUploadFor` would call `findByFileId(fileId)`
            // which returns the most recent row by createdAt DESC — that's
            // the NEW IN_FLIGHT row created by upload(...), not the OLD
            // AWAITING_CONFLICT_RESOLUTION row. The Worker would then run
            // against a deleted row + missing temp, and Device B's bytes
            // would never reach the server.
            // Mirrors the order saveAsNew uses for the same fileId-collision
            // reason. Bug surfaced on PR #198 device-test (fix-loop 1n) —
            // "Keep Mine persisted Device A's version, not Device B's."
            cancelPendingUploadFor(fileId)

            // Keep Mine — same fileId, baseVersionId = the conflict's
            // theirsVersionId (server's current at conflict-detect time),
            // overwrite=true. Per ADR-025 + spec
            // `docs/backend-api/04-upload-flow.md`.
            //
            // Fix-loop 1r (device-test, 2026-06-04): an earlier comment
            // here claimed "no baseVersionId (server ignores OCC when
            // overwrite=true)" and passed `null`. That was correct for the
            // OCC check at `/initiate` (overwrite=true does bypass it) but
            // wrong for the version-chain metadata required at `/complete`:
            // the server's `/complete` rejects existing-file updates that
            // omit baseVersionId with `400 INVALID_COMPLETE_REQUEST`
            // ("baseVersionId is required for existing files"), and the
            // Worker then retries the same 400 indefinitely. Thread
            // theirsVersionId here so the eventual `/complete` body carries
            // it; `overwrite=true` still skips the OCC validation.
            val uploadResult = uploadRepository.upload(
                source = source,
                parentId = pending.parentId,
                baseVersionId = theirsVersionId,
                keepBothToken = null,
                existingFileId = fileId,
                overwrite = true,
            )
            when (uploadResult) {
                is Result.Success -> {
                    logger.info(
                        tag = TAG,
                        message = "keepMine: enqueued recovery upload uploadId=${uploadResult.data} " +
                            "for fileId=$fileId (overwrite=true)",
                    )
                    dao.delete(fileId)
                    Result.Success(Unit)
                }
                is Result.Failure -> {
                    logger.warn(
                        tag = TAG,
                        message = "keepMine: upload enqueue failed for fileId=$fileId — ${uploadResult.error}",
                    )
                    Result.Failure(uploadResult.error.toConflictResolutionError())
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: IllegalStateException) {
            logger.warn(TAG, "keepMine: IllegalStateException for $fileId", e)
            Result.Failure(ConflictResolutionError.Unknown(e.message))
        } catch (e: Exception) {
            logger.warn(TAG, "keepMine: failed for $fileId", e)
            Result.Failure(ConflictResolutionError.Unknown(e.message))
        }
    }

    override suspend fun saveAsNew(
        fileId: String,
    ): Result<Unit, ConflictResolutionError> {
        return try {
            val pending = pendingUploads.findByFileId(fileId)
                ?: return Result.Failure(ConflictResolutionError.LocalSourceMissing)
            val masterKey = masterKeyVault.get()
                ?: return Result.Failure(ConflictResolutionError.LocalSourceMissing)
            // ADR-025 — uses the PRESERVED temp ciphertext (the user's
            // intended-upload bytes) rather than re-loading the BASE version
            // from disk. The previous implementation called
            // `FileContentResolver.loadPlaintext(fileId, baseVersionId)` which
            // returned the BASE-version plaintext — semantically broken: the
            // recovery file would have been a copy of an already-superseded
            // version, not the user's edits.
            val plaintext = preservedTempDecoder.decryptPreservedTemp(pending, masterKey)
                ?: return Result.Failure(ConflictResolutionError.LocalSourceMissing)

            val recoveredName = recoveredDisplayName(pending.displayName)
            val source = ByteArraySourceFile(
                bytes = plaintext,
                displayName = recoveredName,
                mimeType = pending.mimeType,
            )

            // Cancel the stale pending row BEFORE enqueueing the new upload
            // so a race on the same fileId doesn't end up with two competing
            // Workers.
            cancelPendingUploadFor(fileId)

            // Save As New — brand-new file (existingFileId=null, no
            // baseVersionId, no overwrite, no keepBothToken). Creates an
            // entirely separate fileId server-side.
            val uploadResult = uploadRepository.upload(
                source = source,
                parentId = pending.parentId,
                baseVersionId = null,
                keepBothToken = null,
                existingFileId = null,
                overwrite = false,
            )
            when (uploadResult) {
                is Result.Success -> {
                    logger.info(
                        tag = TAG,
                        message = "saveAsNew: enqueued recovery upload uploadId=${uploadResult.data} " +
                            "for original fileId=$fileId as name=$recoveredName",
                    )
                    dao.delete(fileId)
                    Result.Success(Unit)
                }
                is Result.Failure -> {
                    logger.warn(
                        tag = TAG,
                        message = "saveAsNew: upload enqueue failed for fileId=$fileId — ${uploadResult.error}",
                    )
                    Result.Failure(uploadResult.error.toConflictResolutionError())
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: IllegalStateException) {
            logger.warn(TAG, "saveAsNew: IllegalStateException for $fileId", e)
            Result.Failure(ConflictResolutionError.Unknown(e.message))
        } catch (e: Exception) {
            logger.warn(TAG, "saveAsNew: failed for $fileId", e)
            Result.Failure(ConflictResolutionError.Unknown(e.message))
        }
    }

    override suspend fun discardLocal(
        fileId: String,
    ): Result<Unit, ConflictResolutionError> {
        return try {
            // No server call — used for both D1 "Use Server" (accept the
            // server's current version) AND D2 "Discard" (file gone
            // server-side, nothing to accept). The repository action is
            // semantically identical in both cases.
            cancelPendingUploadFor(fileId)
            dao.delete(fileId)
            Result.Success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: IllegalStateException) {
            logger.warn(TAG, "discardLocal: IllegalStateException for $fileId", e)
            Result.Failure(ConflictResolutionError.Unknown(e.message))
        } catch (e: Exception) {
            logger.warn(TAG, "discardLocal: failed for $fileId", e)
            Result.Failure(ConflictResolutionError.Unknown(e.message))
        }
    }

    // ------------------------------------------------------------------------
    // D1 / D2 synthesis (unchanged from pre-ADR-025)
    // ------------------------------------------------------------------------

    override suspend fun synthesizeDeletedElsewhere(
        fileId: String,
    ): Result<ConflictStatus, ConflictResolutionError> {
        return try {
            val pending = pendingUploads.findByFileId(fileId)
                ?: return Result.Success(ConflictStatus.NO_CONFLICT)
            val baseVersionId = pending.baseVersionId
                ?: return Result.Success(ConflictStatus.NO_CONFLICT)

            // EXT-014 — D2 synthesis must NOT generate user-visible English
            // copy in the data layer (kmp-architecture rule). Persist the
            // structured platform identifier instead; the VM resolves it to
            // a localized `Res.string.device_label_*` resource at render
            // time. `mineDeviceName` stays null on the D2 path.
            dao.upsert(
                ConflictRecord(
                    fileId = fileId,
                    mineVersionId = baseVersionId,
                    detection = ConflictRecord.Detection.DeletedElsewhere,
                    kind = null,
                    status = ConflictRecord.STATUS_DETECTED,
                    detectedAt = clock.now().toString(),
                    mineDeviceName = null,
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
        } catch (e: IllegalStateException) {
            logger.warn(TAG, "synthesizeDeletedElsewhere IllegalStateException for $fileId", e)
            Result.Failure(ConflictResolutionError.Unknown(e.message))
        } catch (e: Exception) {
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
        } catch (e: IllegalStateException) {
            logger.warn(TAG, "recordEditEditConflict IllegalStateException for $fileId", e)
            Result.Failure(ConflictResolutionError.Unknown(e.message))
        } catch (e: Exception) {
            logger.warn(TAG, "recordEditEditConflict failed for $fileId", e)
            Result.Failure(ConflictResolutionError.Unknown(e.message))
        }
    }

    // ------------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------------

    /**
     * Cancels the most recent pending upload session for [fileId] (if any),
     * removes the row from `pending_uploads`, and wipes the temp blob.
     * Best-effort: scheduler / repository failures are logged + swallowed so
     * the calling resolution path doesn't surface them. No-op when no
     * pending row exists.
     */
    private suspend fun cancelPendingUploadFor(fileId: String) {
        val pending = pendingUploads.findByFileId(fileId) ?: return
        // Best-effort Worker cancel — if the Worker is mid-chunk it tears
        // down cooperatively; if it's already finished we're a no-op. Don't
        // use runCatching here per
        // [[feedback_avoid_runcatching_swallows_cancellation]].
        try {
            scheduler.cancelUpload(pending.uploadId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logger.warn(TAG, "cancelPending: scheduler.cancelUpload threw for ${pending.uploadId}", e)
        }
        // uploadRepository.cancel unconditionally deletes the pending row +
        // wipes the temp blob inside its withContext block (see
        // UploadRepositoryImpl.cancel).
        try {
            uploadRepository.cancel(pending.uploadId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logger.warn(TAG, "cancelPending: uploadRepository.cancel threw for ${pending.uploadId}", e)
        }
    }

    /**
     * Builds the "{stem} (recovered).{ext}" display name for the
     * Save As New path. Handles:
     *  - normal `report.pdf` → `report (recovered).pdf`
     *  - no-extension `report` → `report (recovered)`
     *  - multi-dot `archive.tar.gz` → `archive.tar (recovered).gz`
     *  - leading dot `.bashrc` → `.bashrc (recovered)` (treated as no-ext)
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

    /**
     * Maps the upload-layer's [UploadError] surface (returned by Keep Mine /
     * Save As New's re-upload call) into the feature-local
     * [ConflictResolutionError] sealed shape so the dialog VM can pattern
     * match without re-importing the upload domain.
     */
    private fun UploadError.toConflictResolutionError(): ConflictResolutionError = when (this) {
        UploadError.FileNotFound -> ConflictResolutionError.FileNotFound
        is UploadError.VersionConflict -> ConflictResolutionError.VersionMismatch
        is UploadError.Network -> ConflictResolutionError.Network
        UploadError.VaultLocked -> ConflictResolutionError.LocalSourceMissing
        is UploadError.SourceUnreadable -> ConflictResolutionError.LocalSourceMissing
        else -> ConflictResolutionError.Unknown(this::class.simpleName)
    }

    private companion object {
        const val TAG = "ConflictRepository"
    }
}
