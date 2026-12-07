package com.plcoding.foldio.upload.data

import com.plcoding.foldio.upload.domain.BackgroundUploadScheduler

import com.plcoding.foldio.conflicts.domain.ConflictRepository
import com.plcoding.foldio.core.database.DownloadDao
import com.plcoding.foldio.core.database.DownloadEntity
import com.plcoding.foldio.downloads.domain.DownloadCacheStore
import com.plcoding.foldio.downloads.domain.DownloadState
import com.plcoding.foldio.core.database.EditEnvelopeDao
import com.plcoding.foldio.core.database.EditEnvelopeEntity
import com.plcoding.foldio.externaledit.domain.EditEnvelopeCacheStore
import com.plcoding.foldio.core.data.network.NetworkObserver
import com.plcoding.foldio.deviceinfo.domain.DeviceInfoProvider
import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import com.plcoding.foldio.core.domain.crypto.ChunkCipher
import com.plcoding.foldio.core.domain.crypto.CiphertextDigest
import com.plcoding.foldio.core.domain.crypto.MasterKey
import com.plcoding.foldio.core.domain.crypto.MasterKeyVault
import com.plcoding.foldio.core.domain.crypto.chunkAadPosition
import com.plcoding.foldio.core.domain.crypto.generateDek
import com.plcoding.foldio.core.domain.crypto.secureRandomBytes
import com.plcoding.foldio.core.domain.crypto.sha256Hex
import com.plcoding.foldio.core.domain.crypto.wrapDek
import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.core.logging.FoldioLogger
import com.plcoding.foldio.filemanagement.domain.Item
import com.plcoding.foldio.core.database.PendingUploadDao
import com.plcoding.foldio.core.database.PendingUploadEntity
import com.plcoding.foldio.upload.domain.UploadActivityStatus
import com.plcoding.foldio.upload.data.dto.CompleteUploadRequest
import com.plcoding.foldio.upload.data.dto.InitiateUploadRequest
import com.plcoding.foldio.upload.data.dto.UploadSessionStatus
import com.plcoding.foldio.upload.domain.BatchUploadEntry
import com.plcoding.foldio.upload.domain.SourceFile
import com.plcoding.foldio.upload.domain.UploadError
import com.plcoding.foldio.upload.domain.UploadProgress
import com.plcoding.foldio.upload.domain.UploadProgress.Phase
import com.plcoding.foldio.upload.domain.UploadRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.takeWhile
import kotlinx.coroutines.withContext
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

/**
 * R5.1 / R5.2c implementation of the encrypted upload pipeline.
 *
 * ## Two-pass design (per R5.1 delta § Open questions #1)
 *
 * `expectedCiphertextSha256` must be sent at `/uploads/initiate` — before
 * the first chunk PUT. There are two viable shapes:
 *
 *  - **Streaming with a "draft" initiate then update**: not supported by the
 *    backend contract.
 *  - **Two-pass encrypt-to-temp**: first pass writes ciphertext to a temp
 *    file while a streaming SHA-256 accumulates; second pass reads the
 *    temp file back during the chunk PUT loop.
 *
 * We pick the two-pass approach. Memory footprint is bounded to one chunk
 * (5 MiB) at a time; disk usage is up to 1 GB for a max-size upload (~3% of
 * a typical phone's free space). This is the contract documented in the
 * delta doc.
 *
 * ## Resume semantics
 *
 * On every successful chunk PUT we (a) update the local
 * `pending_uploads.lastSuccessfulChunk` mirror and (b) emit a progress
 * snapshot. On resume the implementation reads back from
 * `pending_uploads.temporaryCipherFilePath` rather than re-encrypting —
 * resume MUST NOT re-derive a nonce, which would otherwise risk producing
 * different ciphertext on a fresh `MasterKey` instance with the same bytes.
 * The persisted temp file is the canonical record of "what the server is
 * expecting".
 *
 * ## R5.2c enqueue-and-return contract
 *
 * Post-R5.2c, [upload] no longer awaits the chunk PUT loop. The sequence is:
 *
 *  1. Encrypt plaintext → temp cipher blob (one streaming pass).
 *  2. `POST /uploads/initiate` to mint the server `uploadId`.
 *  3. Persist `PendingUploadEntity` (canonical "this upload should be running").
 *  4. Enqueue the platform Worker / BGTask via [BackgroundUploadScheduler].
 *  5. Return `Result.Success(uploadId)` IMMEDIATELY.
 *
 * The Worker then calls [resumeUpload] with the master key it pulls from
 * [WorkerMasterKeyProvider] (ADR-011). Foreground observers watch terminal
 * state via WorkInfo. The Worker reads ciphertext from
 * `PendingUploadEntity.temporaryCipherFilePath` — no plaintext bytes ever
 * reach the Worker.
 *
 * ## What happens on cancel
 *
 * [cancel] calls `DELETE /uploads/{id}`, removes the `pending_uploads` row,
 * and tells the [TempCipherStore] to delete the underlying temp blob.
 * [cancelAllUploads] additionally cancels every in-flight Worker / BGTask
 * BEFORE the master-key Worker slot is wiped at logout sites — ordering
 * matters so a Worker mid-chunk-read terminates cooperatively rather than
 * having the key vanish on its next read (ADR-011 §Consequences).
 */
@OptIn(ExperimentalUuidApi::class)
internal class UploadRepositoryImpl(
    private val apiService: UploadApiService,
    private val chunkCipher: ChunkCipher,
    private val masterKeyVault: MasterKeyVault,
    private val pendingUploadDao: PendingUploadDao,
    private val tempCipherStore: TempCipherStore,
    // Phase E / Gap E (ADR-026 save-back promotion): the four cache leaves
    // below let `finalize` promote the just-uploaded temp ciphertext into the
    // persistent (pinned) or warm (unpinned) cache instead of wiping it. They
    // are acyclic leaves (DAOs + platform stores with no back-reference to
    // UploadRepository), injected directly rather than via a DownloadRepository
    // facade — mirrors how DownloadRepositoryImpl already reaches the
    // EditEnvelope DAO/store.
    private val downloadDao: DownloadDao,
    private val downloadCacheStore: DownloadCacheStore,
    private val editEnvelopeDao: EditEnvelopeDao,
    private val editEnvelopeCacheStore: EditEnvelopeCacheStore,
    private val dispatchers: DispatcherProvider,
    private val networkObserver: NetworkObserver,
    private val backgroundUploadScheduler: BackgroundUploadScheduler,
    private val deviceInfoProvider: DeviceInfoProvider,
    /**
     * Provider-style indirection so Koin's constructor graph doesn't see a
     * direct cycle (`ConflictRepository -> UploadRepository -> ConflictRepository`).
     * Path II is the only call site; it resolves the repo at 404 time, well
     * after module load. See [maybeSynthesizeDeletedElsewhere].
     */
    private val conflictRepositoryProvider: () -> ConflictRepository,
    /**
     * Process-lifetime supervisor scope (bound in `coreModule`) used to make
     * the conflict-awaiting row persistence in [internalUpload] outlive a
     * Worker cancellation. The persist `async { … }.await()` (ADR-025 Phase
     * A.2) is the only call site; the caller still awaits the result so the
     * `Result.Failure` returned from `/uploads/initiate` propagates AFTER
     * the durable row is committed.
     */
    private val applicationScope: CoroutineScope,
    private val logger: FoldioLogger,
    private val ciphertextDigestFactory: () -> CiphertextDigest = ::CiphertextDigest,
    private val uuidFactory: () -> String = { Uuid.random().toString() },
) : UploadRepository {

    // Per-upload progress flow. SharedFlow so multiple observers (e.g. UI +
    // notification badge) can subscribe without buffering.
    //
    // TODO(R5.2 — flagged by Phase 6 code review WARN-003): `replay = 0` means
    // a late subscriber (e.g. a ViewModel that subscribes after `Phase.DONE`
    // has already been emitted) hangs in `takeWhile { it.phase != DONE }`
    // indefinitely. R5.2 should either:
    //   - bump replay to 1 and key the cache per correlationId, or
    //   - switch to `StateFlow<Map<correlationId, UploadProgress>>`.
    // Acceptable for R5.1 because there are no UI subscribers yet. Post-R5.2c
    // this flow only carries pre-session ENCRYPTING / INITIATING events
    // (Worker-driven UPLOADING is observed via WorkInfo).
    private val progressEvents = MutableSharedFlow<UploadProgress>(
        replay = 0,
        extraBufferCapacity = 64,
    )

    override fun observeProgress(correlationId: String): Flow<UploadProgress> {
        return progressEvents.asSharedFlow()
            .filter { it.uploadId == correlationId }
            .takeWhile { it.phase != Phase.DONE }
    }

    override suspend fun upload(
        source: SourceFile,
        parentId: String?,
        baseVersionId: String?,
        keepBothToken: String?,
        existingFileId: String?,
        overwrite: Boolean,
    ): Result<String, UploadError> = withContext(dispatchers.default) {
        val masterKey = masterKeyVault.get()
            ?: return@withContext Result.Failure(UploadError.VaultLocked)
        internalUpload(
            source = source,
            parentId = parentId,
            baseVersionId = baseVersionId,
            keepBothToken = keepBothToken,
            existingFileId = existingFileId,
            overwrite = overwrite,
            uploadDek = UploadDek.Fresh(masterKey),
        )
    }

    override suspend fun uploadExternalEdit(
        source: SourceFile,
        parentId: String?,
        baseVersionId: String,
        existingFileId: String,
        dek: ByteArray,
        wrappedDek: String,
    ): Result<String, UploadError> = withContext(dispatchers.default) {
        // Worker-driven entry point: the DEK was prepared at edit-open (ADR-038 §4).
        internalUpload(
            source = source,
            parentId = parentId,
            baseVersionId = baseVersionId,
            keepBothToken = null,
            existingFileId = existingFileId,
            overwrite = false,
            uploadDek = UploadDek.Prepared(dek = dek, wrappedDek = wrappedDek),
        )
    }

    /** Where [internalUpload] gets the per-version DEK (ADR-038). */
    private sealed interface UploadDek {
        /** Mint a fresh DEK and wrap it under [masterKey]. */
        class Fresh(val masterKey: MasterKey) : UploadDek

        /** A DEK prepared elsewhere; [internalUpload] zeroes [dek] after the encrypt pass. */
        class Prepared(val dek: ByteArray, val wrappedDek: String) : UploadDek
    }

    private suspend fun internalUpload(
        source: SourceFile,
        parentId: String?,
        baseVersionId: String?,
        keepBothToken: String?,
        existingFileId: String?,
        overwrite: Boolean,
        uploadDek: UploadDek,
    ): Result<String, UploadError> {
        // Pre-flight validation: don't open a session if the encrypted
        // envelope would already overflow the 1 GB server limit. The server
        // would also reject this — we mirror the check client-side to avoid
        // wasting bandwidth on an inevitable 400.
        val plaintextSize = source.length
        val chunkSize = ChunkCipher.CHUNK_SIZE_BYTES
        if (plaintextSize <= 0) {
            return Result.Failure(
                UploadError.SourceUnreadable(detail = "plaintextSize=$plaintextSize"),
            )
        }
        val chunkCount = ((plaintextSize + chunkSize - 1) / chunkSize).toInt()
        val encryptedSize = plaintextSize + chunkCount.toLong() * ChunkCipher.OVERHEAD_BYTES
        if (encryptedSize > MAX_UPLOAD_BYTES) {
            return Result.Failure(UploadError.PayloadOverflow)
        }

        // ADR-023: the upload path generates a brand-new fileId/versionId per
        // upload. `existingFileId` is non-null only on the edit/new-version
        // path; a fresh upload generates a brand-new file id. Each version
        // gets its own random 32-byte DEK (or, for edit save-back, the
        // session's prepared one); the DEK is wrapped under the user's
        // masterKey and sent on /uploads/initiate. Chunks are then sealed
        // under the DEK with a random per-chunk nonce.
        val fileId = existingFileId ?: uuidFactory()
        val versionId = uuidFactory()

        // Resolve the per-version DEK BEFORE the encrypt pass so chunks are
        // sealed under it. Held in a local val (never in a class field, never
        // written to disk in the clear) for the duration of this call.
        val dek: ByteArray
        val wrappedDek: String
        when (uploadDek) {
            is UploadDek.Fresh -> {
                dek = generateDek()
                val masterKeyBytes = uploadDek.masterKey.copyBytes()
                wrappedDek = try {
                    wrapDek(dek = dek, masterKey = masterKeyBytes, chunkCipher = chunkCipher)
                } finally {
                    masterKeyBytes.fill(0)
                }
            }
            is UploadDek.Prepared -> {
                dek = uploadDek.dek
                wrappedDek = uploadDek.wrappedDek
            }
        }

        // --- Pass 1: encrypt every chunk to the temp store, accumulating SHA-256 ---

        val tempHandle = tempCipherStore.allocate(uploadId = "tmp-$fileId")
        val digest = ciphertextDigestFactory()

        try {
            encryptAllChunks(
                source = source,
                dek = dek,
                fileId = fileId,
                plaintextSize = plaintextSize,
                chunkSize = chunkSize,
                chunkCount = chunkCount,
                tempHandle = tempHandle,
                digest = digest,
            )
        } catch (e: CancellationException) {
            withContext(NonCancellable) { tempCipherStore.delete(tempHandle) }
            dek.fill(0)
            throw e
        } catch (e: Exception) {
            withContext(NonCancellable) { tempCipherStore.delete(tempHandle) }
            dek.fill(0)
            return Result.Failure(
                UploadError.SourceUnreadable(cause = e, detail = "encryption pass failed"),
            )
        }

        val ciphertextSha256 = digest.final()

        // Drop the DEK reference — the temp ciphertext is the canonical record
        // of "what to PUT", the wrapped DEK is on the row, and the worker
        // unwraps it again from there on resume.
        dek.fill(0)

        // --- /uploads/initiate ---

        val initiateRequest = InitiateUploadRequest.build(
            // ADR-023: send the client-generated ids + wrappedDek. The server
            // stores wrappedDek on the new version row; the client side
            // unwraps it on every read.
            fileId = fileId,
            versionId = versionId,
            fileName = source.displayName,
            plaintextSize = plaintextSize,
            mimeType = source.mimeType,
            parentId = parentId,
            chunkSize = chunkSize,
            ciphertextSha256 = ciphertextSha256,
            wrappedDek = wrappedDek,
            baseVersionId = baseVersionId,
            keepBothToken = keepBothToken,
            // ADR-025 — Keep Mine resolution sets this to true so the server
            // skips OCC and advances `currentVersionId` unconditionally on
            // complete. Every other caller passes false (or default).
            overwrite = overwrite,
            // #299 — attribute reserved quota per device so `GET /uploads`
            // groups in-flight uploads by device. Same source as `/complete`
            // (DeviceInfoProvider); blank → null so the field is elided.
            deviceName = deviceInfoProvider.getDeviceInfo().deviceName.takeIf { it.isNotBlank() },
        )

        // Pre-session phase: key on the client-generated fileId. See
        // `UploadRepository.observeProgress` KDoc for the correlation-id
        // contract (and Phase 6 code review WARN-001 for the rationale).
        emitProgress(
            UploadProgress(
                uploadId = fileId,
                totalChunks = chunkCount,
                completedChunks = 0,
                phase = Phase.INITIATING,
            )
        )

        val initiateResponse = when (val r = apiService.initiate(initiateRequest)) {
            is Result.Success -> r.data
            is Result.Failure -> {
                // D2 Path II: 404 on initiate with an UPDATE upload
                // (baseVersionId != null) and NO keepBothToken means the file
                // was deleted server-side while our upload was queued.
                // Synthesize the conflict BEFORE propagating the upload error
                // so the user sees an actionable Discard / Save-as-new dialog
                // alongside the failed pending row.
                maybeSynthesizeDeletedElsewhere(initiateRequest, r.error)
                // D1 path: 409 FILE_VERSION_CONFLICT carries the structured
                // `conflictDetected` block — synthesize a local ConflictRecord
                // off the 409 so the Sync screen lights up immediately, no SSE
                // round-trip needed. Idempotent vs the SSE-driven upsert.
                maybeRecordEditEditConflict(r.error)
                // ADR-025 — branch on error class so the user's encrypted
                // plaintext is preserved for the two recoverable cases
                // (VersionConflict at /initiate; FileNotFound when the file
                // was deleted server-side mid-queue). Everything else wipes
                // the temp. `mapInitiateError` re-maps a bare 404 against an
                // UPDATE upload to [UploadError.FileNotFound] (the typed
                // recoverable variant) so this branch and the durable feed
                // both surface the same semantic.
                val uploadErr = mapInitiateError(r.error, initiateRequest)
                val recoverable = isRecoverableInitiate(uploadErr)
                if (recoverable) {
                    // Persist on the app-lifetime scope so a Worker cancel
                    // mid-persist cannot leak the temp (the Worker's
                    // viewModelScope-equivalent would otherwise cancel this
                    // suspend chain before the row hits disk). We still
                    // `.await()` so the caller's `Result.Failure` returns
                    // AFTER the row is durably committed — the conflict
                    // dialog opens immediately after this on the foreground
                    // side and must find the row.
                    applicationScope.async {
                        persistConflictAwaitingRow(
                            initiateRequest = initiateRequest,
                            tempHandle = tempHandle,
                            wrappedDek = wrappedDek,
                            ciphertextSha256 = ciphertextSha256,
                            chunkCount = chunkCount,
                            lastErrorCode = uploadErr.toErrorCode(),
                        )
                    }.await()
                } else {
                    // Non-recoverable (validation, fatal protocol, etc.) —
                    // wipe under NonCancellable so a parent cancellation
                    // racing with this branch still completes the I/O.
                    withContext(NonCancellable) { tempCipherStore.delete(tempHandle) }
                }
                return Result.Failure(uploadErr)
            }
        }

        val uploadId = initiateResponse.uploadId

        // Persist the resume record so the Worker (and cold-start retry) can
        // pick up the in-flight session from `lastSuccessfulChunk + 1`. This
        // is the canonical "this upload should be running" marker.
        pendingUploadDao.upsert(
            PendingUploadEntity(
                uploadId = uploadId,
                fileId = fileId,
                versionId = versionId,
                plaintextSize = plaintextSize,
                chunkSize = chunkSize,
                chunkCount = chunkCount,
                lastSuccessfulChunk = -1,
                temporaryCipherFilePath = tempHandle,
                displayName = source.displayName,
                mimeType = source.mimeType,
                parentId = parentId,
                baseVersionId = baseVersionId,
                keepBothToken = keepBothToken,
                expectedCiphertextSha256 = ciphertextSha256,
                expiresAt = initiateResponse.expiresAt,
                createdAt = Clock.System.now().toEpochMilliseconds(),
                wrappedDek = wrappedDek,
            )
        )

        // --- Enqueue the Worker / BGTask and return ---
        //
        // Enqueue-and-return per R5.2c. The chunk PUT loop runs in the
        // platform Worker (Android) / BGTask handler (iOS); the VM observes
        // terminal state via WorkInfo keyed on `uploadId`.
        backgroundUploadScheduler.enqueueUpload(uploadId)
        return Result.Success(uploadId)
    }

    override suspend fun uploadBatch(
        sources: List<SourceFile>,
        parentId: String?,
        onEachEnqueued: suspend (BatchUploadEntry) -> Unit,
    ): Result<List<BatchUploadEntry>, UploadError> = withContext(dispatchers.default) {
        // Sequential per PERF-001: encryption is CPU-bound and per-file temp
        // cipher writes share the same I/O bus, so a serial loop avoids
        // N-times burst pressure. The chunk PUT loops themselves run in
        // separate Workers and can interleave per platform policy.
        val entries = mutableListOf<BatchUploadEntry>()
        var firstError: UploadError? = null
        for (source in sources) {
            // Capture displayName at the call site so the returned entry
            // pairs uploadId with the originating source — positional
            // pairing in the VM would misalign rows after the first failure
            // because the returned list is shorter than the input list.
            when (val r = upload(source, parentId)) {
                is Result.Success -> {
                    val entry = BatchUploadEntry(
                        uploadId = r.data,
                        displayName = source.displayName,
                    )
                    entries += entry
                    // Stream the entry to the caller (typically the VM's
                    // aggregator.addRow) so the sheet can render this row
                    // immediately — without waiting for the rest of the
                    // batch to finish encrypting + initiating. For 9 small
                    // files the user previously saw "nothing happens" for
                    // several seconds before the sheet appeared.
                    onEachEnqueued(entry)
                }
                is Result.Failure -> {
                    if (firstError == null) firstError = r.error
                    // Continue with the next source so siblings 0..N-1 that
                    // already enqueued are not aborted, and siblings
                    // N+1..end-1 still get their chance.
                }
            }
        }
        if (entries.isNotEmpty()) {
            Result.Success(entries)
        } else {
            // Every source failed — surface the first error so the VM can
            // route to an actionable snackbar.
            Result.Failure(
                firstError ?: UploadError.SourceUnreadable(detail = "empty batch")
            )
        }
    }

    override suspend fun resume(uploadId: String): Result<Item, UploadError> =
        withContext(dispatchers.default) {
            val masterKey = masterKeyVault.get()
                ?: return@withContext Result.Failure(UploadError.VaultLocked)
            streamResume(uploadId, masterKey)
        }

    override suspend fun resumeUpload(
        uploadId: String,
        masterKey: MasterKey,
    ): Result<Item, UploadError> = withContext(dispatchers.default) {
        // Worker-driven path: master key arrives as a parameter from
        // WorkerMasterKeyProvider so we never touch MasterKeyVault (the
        // foreground in-memory vault is empty after process death, which is
        // exactly when the Worker runs). See ADR-011.
        streamResume(uploadId, masterKey)
    }

    override suspend fun reinitiate(uploadId: String): Result<String, UploadError> =
        withContext(dispatchers.default) {
            // Re-open a FRESH server session reusing the dead row's encrypted
            // blob + metadata. The temp cipher blob is keyed by fileId
            // (tmp-$fileId), not by the server uploadId, so it survives the
            // session expiry — re-initiate = re-run ONLY initiate → persist →
            // enqueue, swapping in the new server uploadId. NO re-encryption
            // (see UploadRepository.reinitiate KDoc + class-level §Resume
            // semantics: re-deriving a nonce would produce different bytes).
            val old = pendingUploadDao.findById(uploadId)
                ?: return@withContext Result.Failure(
                    UploadError.SourceUnreadable(detail = "no pending row for $uploadId"),
                )

            // ADR-023: re-initiate reuses the ORIGINAL wrappedDek. The temp
            // ciphertext blob was sealed under the unwrapped form of THIS
            // wrapped value; a fresh DEK on the new server session would
            // make every chunk fail AEAD on read.
            val request = InitiateUploadRequest.build(
                // Reuse the ORIGINAL seal-time ids — the temp blob's chunks are
                // sealed against the ORIGINAL DEK; a fresh DEK or fresh id
                // would make every chunk fail INTEGRITY on read.
                fileId = old.fileId,
                versionId = old.versionId,
                fileName = old.displayName,
                plaintextSize = old.plaintextSize,
                mimeType = old.mimeType,
                parentId = old.parentId,
                chunkSize = old.chunkSize,
                ciphertextSha256 = old.expectedCiphertextSha256,
                wrappedDek = old.wrappedDek,
                baseVersionId = old.baseVersionId,
                keepBothToken = old.keepBothToken,
            )

            val response = when (val r = apiService.initiate(request)) {
                is Result.Success -> r.data
                // Old row untouched on failure so the user can retry again.
                is Result.Failure -> {
                    // D2 Path II also fires on the re-initiate path: a Worker
                    // re-opening a session after expiry can hit the same 404
                    // race against a remote delete. Same precondition filter.
                    maybeSynthesizeDeletedElsewhere(request, r.error)
                    // D1: a re-initiate can also hit a 409 if the file was
                    // updated by another device between the first attempt and
                    // the retry. Surface the local conflict row off the body.
                    maybeRecordEditEditConflict(r.error)
                    // ADR-025 — when the re-initiate failure is recoverable
                    // (D1 / D2), flip the existing row to AWAITING so the
                    // Worker doesn't spin on it. The temp blob stays put for
                    // Keep Mine / Save As New to re-upload from.
                    val mapped = mapInitiateError(r.error, request)
                    if (isRecoverableInitiate(mapped)) {
                        applicationScope.async {
                            pendingUploadDao.setStatus(
                                uploadId = uploadId,
                                status = PendingUploadEntity.STATUS_AWAITING_CONFLICT_RESOLUTION,
                            )
                            pendingUploadDao.setLastErrorCode(
                                uploadId = uploadId,
                                code = mapped.toErrorCode(),
                            )
                        }.await()
                    }
                    return@withContext Result.Failure(mapped)
                }
            }

            val newId = response.uploadId
            // New row reuses fileId / versionId / temp blob / metadata; reset
            // the cursor + error and stamp the new expiry. createdAt is
            // re-stamped with Clock.System to match how upload() stamps it.
            pendingUploadDao.upsert(
                old.copy(
                    uploadId = newId,
                    lastSuccessfulChunk = -1,
                    expiresAt = response.expiresAt,
                    lastErrorCode = null,
                    createdAt = Clock.System.now().toEpochMilliseconds(),
                ),
            )
            // Remove the dead (expired) row only after the new one is persisted
            // so a crash in between never loses the resume record. Guard
            // against the (unexpected) case where the server reissues the same
            // id — deleting it would wipe the row we just upserted.
            if (newId != uploadId) {
                pendingUploadDao.delete(uploadId)
            }

            // Worker's streamResume re-uploads the existing blob from chunk 0
            // and completes against the same expectedCiphertextSha256.
            backgroundUploadScheduler.enqueueUpload(newId)
            Result.Success(newId)
        }

    override suspend fun clearErrorCode(uploadId: String) {
        // Single-column update; Room is main-safe so no dispatcher hop needed.
        // No-ops cleanly if the row is already gone.
        pendingUploadDao.setLastErrorCode(uploadId, null)
    }

    override suspend fun cancel(uploadId: String): Result<Unit, UploadError> =
        // Ktor and Room are main-safe; cancel has no CPU-bound work. We use
        // `dispatchers.default` here to match the dispatcher used by
        // `upload`/`resume` for structural consistency (Phase 6 WARN-002).
        withContext(dispatchers.default) {
            val record = pendingUploadDao.findById(uploadId)
            // Best-effort server cancel; failure does not block local cleanup.
            apiService.cancel(uploadId)
            // Cancel the in-flight Worker / BGTask for this upload — symmetric
            // with the DELETE so the platform doesn't reschedule a stale row.
            try {
                backgroundUploadScheduler.cancelUpload(uploadId)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                // Best-effort — never block cleanup on the scheduler.
            }
            record?.let { tempCipherStore.delete(it.temporaryCipherFilePath) }
            pendingUploadDao.delete(uploadId)
            Result.Success(Unit)
        }

    override suspend fun listActiveUploads(): Result<List<com.plcoding.foldio.upload.domain.ActiveUpload>, DataError> =
        withContext(dispatchers.io) {
            // Ktor + JSON are main-safe; io keeps the network round-trip off
            // any caller's main thread (PERF-Q001). Map DTO → domain here — the
            // API service returns DTOs; mapping is the repository's job.
            when (val r = apiService.listActiveUploads()) {
                is Result.Success -> Result.Success(r.data.map { it.toDomain() })
                is Result.Failure -> Result.Failure(r.error)
            }
        }

    // #280 — project the durable pending_uploads feed to fileId → activity for
    // the file-row badge. AWAITING_CONFLICT_RESOLUTION rows are skipped (the
    // conflict badge already covers them via ConflictRepository). A terminal
    // error (lastErrorCode) → Failed; otherwise the in-flight row → Uploading.
    override fun observeUploadsByFileId(): Flow<Map<String, UploadActivityStatus>> =
        pendingUploadDao.observeAll()
            .map { rows ->
                rows.asSequence()
                    .filter { it.status != PendingUploadEntity.STATUS_AWAITING_CONFLICT_RESOLUTION }
                    .associate { row ->
                        row.fileId to if (row.lastErrorCode != null) {
                            UploadActivityStatus.Failed
                        } else {
                            UploadActivityStatus.Uploading
                        }
                    }
            }
            .distinctUntilChanged()

    override suspend fun cancelRemote(uploadId: String): Result<Unit, UploadError> =
        withContext(dispatchers.io) {
            // #299 — remote-only cancel (another device's session). Thin wrapper
            // over DELETE /uploads/{id}; deliberately NO backgroundUploadScheduler
            // / tempCipherStore / pendingUploadDao touch (REG-004, SEC-Q001) —
            // there is no local Worker for a remote upload id.
            when (val r = apiService.cancel(uploadId)) {
                is Result.Success -> Result.Success(Unit)
                is Result.Failure -> Result.Failure(r.error.toUploadError())
            }
        }

    override suspend fun cancelAllUploads() {
        // Called by session-loss sites BEFORE MasterKeyStore.clearWorkerKey().
        // Best-effort by contract — never propagate failures into the logout
        // flow. CancellationException is rethrown so structured concurrency
        // works (the calling coroutine may be tearing down).
        try {
            backgroundUploadScheduler.cancelAllUploads()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            // Swallowed — see KDoc.
        }
    }

    // ---------- Internal helpers ----------

    /**
     * Shared resume entry point used by both [resume] (foreground) and
     * [resumeUpload] (Worker). Reads `/uploads/{id}/status` for the
     * authoritative cursor, streams the missing chunks from the temp cipher
     * blob, then finalizes.
     *
     * [masterKey] is required for symmetry with the foreground / Worker call
     * sites — both must be able to prove they hold an unwrapped key — but
     * the chunk loop itself does NOT re-encrypt. The temp cipher blob is the
     * canonical ciphertext (re-deriving a nonce would produce different
     * bytes; see class-level §Resume semantics).
     */
    @Suppress("UNUSED_PARAMETER")
    private suspend fun streamResume(
        uploadId: String,
        masterKey: MasterKey,
    ): Result<Item, UploadError> {
        val record = pendingUploadDao.findById(uploadId)
            ?: return Result.Failure(
                UploadError.SourceUnreadable(detail = "no pending_uploads row for $uploadId")
            )

        // Authoritative cursor lives on the server.
        val status = when (val r = apiService.status(uploadId)) {
            is Result.Success -> r.data
            // A 404 here means the server session is GONE (expired past its
            // `expiresAt`, or never existed) — NOT a transient network blip.
            // Mapping it to Network would make the Worker `Result.retry()`
            // forever (WorkManager re-enqueues a dead session). Treat it as the
            // terminal SessionExpired so the row settles to Failed + the user
            // can re-upload. Other DataError.Remote stays Network (retryable).
            is Result.Failure -> return Result.Failure(
                if (r.error == DataError.Remote.NOT_FOUND) {
                    UploadError.SessionExpired
                } else {
                    UploadError.Network(r.error)
                },
            )
        }

        when (UploadSessionStatus.parse(status.status)) {
            UploadSessionStatus.COMPLETED -> {
                // The server already finalized this session (a prior /complete
                // committed server-side but the client didn't register success —
                // e.g. a post-commit network blip — leaving the row IN_FLIGHT).
                // The upload SUCCEEDED. Treating it as a fatal failure surfaced a
                // false FAILURE AND, because the IN_FLIGHT row kept being re-driven
                // (rescheduleActiveWork / cold-start sweep), looped forever
                // (device-tested via Keep-Mine). Clean the row + temp so it is not
                // re-driven, and report success with the refreshed item; the new
                // version also flows in via SSE ITEM_UPDATED.
                pendingUploadDao.delete(uploadId)
                runCatching { tempCipherStore.delete(record.temporaryCipherFilePath) }
                // The upload SUCCEEDED — report success with an item synthesised
                // from the (now-current) upload record. The authoritative item
                // refreshes via SSE ITEM_UPDATED / the next browse; we only need a
                // non-failing terminal so the Worker stops and no false failure
                // shows.
                return Result.Success(
                    com.plcoding.foldio.filemanagement.domain.Item(
                        id = record.fileId,
                        name = record.displayName,
                        type = com.plcoding.foldio.filemanagement.domain.FileType.REGULAR,
                        parentId = record.parentId,
                        mimeType = record.mimeType,
                        sizeBytes = record.plaintextSize,
                        currentVersionId = record.versionId,
                        createdAt = kotlin.time.Instant.fromEpochMilliseconds(record.createdAt),
                        updatedAt = kotlin.time.Instant.fromEpochMilliseconds(record.createdAt),
                    ),
                )
            }
            UploadSessionStatus.FAILED,
            UploadSessionStatus.CANCELLED ->
                return Result.Failure(UploadError.SessionExpired)
            else -> Unit // INITIATED / IN_PROGRESS — proceed
        }

        val startIndex = status.lastSuccessfulChunk + 1
        if (startIndex < record.chunkCount) {
            val terminal = streamChunksFrom(
                uploadId = uploadId,
                startIndex = startIndex,
                chunkCount = record.chunkCount,
                chunkSize = record.chunkSize,
                plaintextSize = record.plaintextSize,
                tempHandle = record.temporaryCipherFilePath,
            )
            if (terminal is Result.Failure) return terminal
        }

        return finalize(
            uploadId = uploadId,
            fileId = record.fileId,
            chunkCount = record.chunkCount,
            ciphertextSha256 = record.expectedCiphertextSha256,
            baseVersionId = record.baseVersionId,
            tempHandle = record.temporaryCipherFilePath,
            // Phase E — the V_new wrap that sealed the temp blob's chunks.
            // Promotion MUST carry this (not the existing download row's
            // V_old wrap) or the cached envelope is undecryptable.
            wrappedDek = record.wrappedDek,
        )
    }

    private suspend fun encryptAllChunks(
        source: SourceFile,
        dek: ByteArray,
        fileId: String,
        plaintextSize: Long,
        chunkSize: Int,
        chunkCount: Int,
        tempHandle: String,
        digest: CiphertextDigest,
    ) {
        for (index in 0 until chunkCount) {
            // The chunk loop's suspension points (tempCipherStore.append,
            // digest.update) are not guaranteed to be cooperative cancel
            // points; ensureActive() lets a Cancel-All / logout cancellation
            // be observed within one chunk rather than after the entire
            // encryption pass completes (a 1 GB file is ~200 chunks).
            currentCoroutineContext().ensureActive()
            val offset = index.toLong() * chunkSize
            val length = if (index == chunkCount - 1) {
                (plaintextSize - offset).toInt()
            } else {
                chunkSize
            }
            val plaintext = source.readChunk(offset, length)
            check(plaintext.size == length) {
                "SourceFile.readChunk returned ${plaintext.size}; expected $length at chunk $index"
            }
            // Per ADR-023: random nonce per chunk (no HKDF derivation), AAD
            // authenticates chunk position only, key is the per-version DEK.
            val nonce = secureRandomBytes(ChunkCipher.NONCE_BYTES)
            val aad = chunkAadPosition(index, chunkCount)
            val sealed = chunkCipher.seal(dek, nonce, aad, plaintext)
            val wire = sealed.toWireBytes()
            // Order matters: append AND digest in the same chunk-index order
            // so the assembled-ciphertext SHA-256 matches the server's
            // reassembly. Append first so a failure between digest update
            // and append leaves a consistent state.
            tempCipherStore.append(tempHandle, wire)
            digest.update(wire)

            // Pre-session phase: key on the client-generated fileId so a
            // ViewModel that subscribes via `observeProgress(fileId)` sees the
            // encrypt pass. See `UploadRepository.observeProgress` KDoc.
            emitProgress(
                UploadProgress(
                    uploadId = fileId,
                    totalChunks = chunkCount,
                    completedChunks = index + 1,
                    phase = Phase.ENCRYPTING,
                )
            )
        }
    }

    private suspend fun streamChunksFrom(
        uploadId: String,
        startIndex: Int,
        chunkCount: Int,
        chunkSize: Int,
        plaintextSize: Long,
        tempHandle: String,
    ): Result<Item, UploadError>? {
        for (index in startIndex until chunkCount) {
            val offset = index.toLong() * (chunkSize.toLong() + ChunkCipher.OVERHEAD_BYTES)
            val length = if (index == chunkCount - 1) {
                val lastPlainLen = (plaintextSize - index.toLong() * chunkSize).toInt()
                lastPlainLen + ChunkCipher.OVERHEAD_BYTES
            } else {
                chunkSize + ChunkCipher.OVERHEAD_BYTES
            }
            val encryptedChunk = tempCipherStore.read(tempHandle, offset, length)
            val checksumHex = sha256Hex(encryptedChunk)

            val attempt = uploadChunkWithRetries(
                uploadId = uploadId,
                chunkIndex = index,
                encryptedBytes = encryptedChunk,
                checksumHex = checksumHex,
            )
            if (attempt is Result.Failure) {
                return Result.Failure(attempt.error)
            }

            pendingUploadDao.setLastSuccessfulChunk(uploadId, index)
            emitProgress(
                UploadProgress(
                    uploadId = uploadId,
                    totalChunks = chunkCount,
                    completedChunks = index + 1,
                    phase = Phase.UPLOADING,
                )
            )
        }
        return null // no failure; caller proceeds to /complete
    }

    /**
     * One chunk PUT, retrying transient failures up to
     * [MAX_CHUNK_CHECKSUM_RETRIES] per AC-R5-1-029.
     *
     * Error-class handling:
     *  - [UploadErrorCode.InvalidChunkSize] — fatal, no retry (AC-R5-1-030);
     *    indicates a client-side logic bug. Mapped to
     *    [UploadError.FatalUploadProtocol].
     *  - [UploadErrorCode.WrongChunkIndex] — fatal, no retry (AC-R5-1-031);
     *    also a client bug.
     *  - [UploadErrorCode.ChunkChecksumMismatch] — retryable up to the
     *    budget; a successful retry proves the original failure was a
     *    transport-layer flip and not a deterministic encoder bug.
     *  - [UploadErrorCode.SessionExpired] — propagates as
     *    [UploadError.SessionExpired]; the caller re-initiates.
     *  - [DataError.Remote.NO_INTERNET] — pipeline suspends on
     *    `networkObserver.isConnected.first { it }` until connectivity
     *    returns, then transparently retries the in-flight chunk
     *    (AC-R5-1-035). Connectivity waits do NOT count against
     *    [MAX_CHUNK_CHECKSUM_RETRIES] because the retry budget exists to
     *    bound damage from server-side rejects; a network outage is an
     *    exogenous condition that should not exhaust it. Once connectivity
     *    returns, the same protocol-retry budget still applies to the
     *    resumed PUT.
     *  - Other transport / 5xx / generic 400 — retryable up to the budget.
     *
     * The server is idempotent for an already-accepted chunk index with a
     * matching checksum (AC-R5-1-036), so a transparent re-PUT after
     * reconnect is safe.
     */
    private suspend fun uploadChunkWithRetries(
        uploadId: String,
        chunkIndex: Int,
        encryptedBytes: ByteArray,
        checksumHex: String,
    ): Result<Unit, UploadError> {
        var attempts = 0
        while (true) {
            attempts++
            when (val r = apiService.putChunk(uploadId, chunkIndex, encryptedBytes, checksumHex)) {
                is Result.Success -> return Result.Success(Unit)
                is Result.Failure -> {
                    when (val err = r.error) {
                        // Typed UPLOAD_* sub-codes parsed from the 400/409 body
                        // by UploadApiService.putChunk. These let us distinguish
                        // fatal protocol errors from retryable transport flips.
                        UploadErrorCode.InvalidChunkSize ->
                            return Result.Failure(UploadError.FatalUploadProtocol)
                        UploadErrorCode.WrongChunkIndex ->
                            return Result.Failure(UploadError.FatalUploadProtocol)
                        UploadErrorCode.SessionExpired ->
                            return Result.Failure(UploadError.SessionExpired)
                        UploadErrorCode.SessionAlreadyCompleted ->
                            return Result.Failure(UploadError.FatalUploadProtocol)
                        UploadErrorCode.ChunkChecksumMismatch -> {
                            if (attempts >= MAX_CHUNK_CHECKSUM_RETRIES) {
                                return Result.Failure(UploadError.ChunkRetryExhausted(chunkIndex))
                            }
                            // Re-loop — same payload, same checksum. The chunk
                            // is deterministic so a successful retry proves the
                            // original failure was transport.
                        }
                        DataError.Remote.NO_INTERNET -> {
                            // AC-R5-1-035: suspend until connectivity returns,
                            // then retry the in-flight chunk transparently.
                            // Do NOT consume the protocol-retry budget — the
                            // network drop is exogenous to the protocol.
                            attempts--
                            networkObserver.isConnected.first { it }
                            // Re-loop — re-PUT once online. Server is
                            // idempotent for an accepted chunk (AC-R5-1-036).
                        }
                        DataError.Remote.BAD_REQUEST -> {
                            if (attempts >= MAX_CHUNK_CHECKSUM_RETRIES) {
                                return Result.Failure(UploadError.ChunkRetryExhausted(chunkIndex))
                            }
                            // Untyped 400 (body parse failure or body missing)
                            // — fall back to bounded retry.
                        }
                        DataError.Remote.CONFLICT ->
                            return Result.Failure(UploadError.FatalUploadProtocol)
                        DataError.Remote.NOT_FOUND ->
                            return Result.Failure(UploadError.SessionExpired)
                        DataError.Remote.UNAUTHORIZED,
                        DataError.Remote.FORBIDDEN,
                        DataError.Remote.SERIALIZATION ->
                            return Result.Failure(UploadError.Network(err as DataError.Remote))
                        else -> {
                            if (attempts >= MAX_CHUNK_CHECKSUM_RETRIES) {
                                return Result.Failure(UploadError.ChunkRetryExhausted(chunkIndex))
                            }
                            // Transport (5xx, timeout, unknown) — re-loop.
                        }
                    }
                }
            }
        }
    }

    /**
     * Phase E / Gap E (ADR-026 save-back promotion). On a successful
     * `/complete`, the temp ciphertext blob at [tempHandle] IS the new
     * version's exact envelope — its chunks were sealed under the fresh
     * per-version DEK whose wrap is [wrappedDek] (ADR-023). Instead of
     * deleting it outright (which strands the just-saved version uncached and
     * breaks single-device offline-edit-after-save), copy it into the right
     * cache keyed at the server-authoritative [currentVersionId], carrying
     * [wrappedDek] so the decrypt-on-access path can unwrap it later.
     *
     * Why this is decryptable later: the decrypt path reads `wrappedDek` from
     * Room by `(fileId, versionId)` and unwraps under the masterKey with
     * `EMPTY_AAD`; per-chunk open authenticates *position only*
     * (`chunkAadPosition`). Neither `fileId` nor `versionId` enters any AEAD
     * computation, so the `<fileId>_<versionId>.bin` cache name is a pure
     * storage coordinate (see `DefaultFileDecryptor` / `DekEnvelope`). The
     * promoted bytes are therefore byte-for-byte indistinguishable from a
     * normal download of the new version.
     *
     * Routing is intent-driven (ADR-026): a pinned file (a `downloads` row
     * exists at any version) promotes to the PERSISTENT cache and advances the
     * pin in place; an unpinned file promotes to the WARM cache as a
     * best-effort convenience (OS / sweeper may reclaim it).
     *
     * Best-effort by contract: the server already holds the new version, so
     * ANY failure here degrades to the pre-Phase-E behaviour (temp wiped, next
     * offline open falls through to the network) — never a data-loss
     * regression. Runs under [NonCancellable] so a Worker cancellation racing
     * `/complete 200` cannot tear the promotion half-way; a
     * [CancellationException] is still rethrown to preserve structured
     * concurrency. Ordering is load-bearing: the `.bin` write + Room upsert
     * happen here, BEFORE the caller deletes the temp — a crash in between
     * leaves a benign orphan `.bin` (no row → `resolvePlaintext` skips it),
     * never an undecryptable handle with no recovery source.
     */
    private suspend fun promoteTempToCache(
        fileId: String,
        currentVersionId: String,
        wrappedDek: String,
        plaintextSize: Long,
        tempHandle: String,
    ) {
        try {
            withContext(NonCancellable) {
                val size = tempCipherStore.size(tempHandle)
                val bytes = tempCipherStore.read(tempHandle, offset = 0L, length = size.toInt())

                val existing = downloadDao.byFileId(fileId)
                if (existing != null) {
                    // PINNED → persistent cache. Reuse the existing downloadId
                    // so the upsert REPLACES the row in place (PK = downloadId)
                    // and the Offline Files pin advances to the new version
                    // with no duplicate row — exactly the `refreshDownload`
                    // post-state.
                    val handle = downloadCacheStore.write(fileId, currentVersionId, bytes)
                    downloadDao.upsert(
                        DownloadEntity(
                            downloadId = existing.downloadId,
                            fileId = fileId,
                            versionId = currentVersionId,
                            displayName = existing.displayName,
                            state = DownloadState.COMPLETED.name,
                            bytesDownloaded = bytes.size.toLong(),
                            totalBytes = bytes.size.toLong(),
                            localCiphertextPath = handle,
                            sizeBytes = plaintextSize,
                            createdAt = existing.createdAt,
                            lastAccessedAt = existing.lastAccessedAt,
                            errorReason = null,
                            wrappedDek = wrappedDek,
                        ),
                    )
                    // Best-effort drop of the superseded version's bytes — the
                    // persistent cache is keyed on (fileId, versionId), so the
                    // new write doesn't clobber the old `.bin`; eviction is
                    // explicit. A failure here just leaves an orphan file (no
                    // row points at it), reaped on uninstall / next elevation.
                    if (currentVersionId != existing.versionId) {
                        downloadCacheStore.delete(fileId, existing.versionId)
                    }
                } else {
                    // UNPINNED → warm cache. Best-effort convenience copy; the
                    // OS / EditEnvelopeSweeper may reclaim it. Other-version
                    // warm rows are pruned by
                    // EditEnvelopeAligner.onItemVersionAdvanced on the user's
                    // own ITEM_VERSION_CREATED SSE (which preserves
                    // currentVersionId), so don't touch them here.
                    editEnvelopeCacheStore.write(fileId, currentVersionId, bytes)
                    val now = Clock.System.now().toEpochMilliseconds()
                    editEnvelopeDao.upsert(
                        EditEnvelopeEntity(
                            fileId = fileId,
                            versionId = currentVersionId,
                            wrappedDek = wrappedDek,
                            byteSize = bytes.size.toLong(),
                            lastAccessedAt = now,
                            createdAt = now,
                        ),
                    )
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            // Catch Throwable (incl. OOM-class from the full-blob read) so the
            // caller still wipes the temp + emits DONE. The server already has
            // the new version; the only cost of a failed promote is a network
            // hit on the next open — same as the pre-Phase-E behaviour.
            logger.warn(
                tag = TAG,
                message = "Phase E promote failed for fileId=$fileId version=$currentVersionId; " +
                    "degrading to temp-wipe (server already holds the version)",
                throwable = e,
            )
        }
    }

    private suspend fun finalize(
        uploadId: String,
        fileId: String,
        chunkCount: Int,
        ciphertextSha256: String,
        baseVersionId: String?,
        tempHandle: String,
        wrappedDek: String,
    ): Result<Item, UploadError> {
        emitProgress(
            UploadProgress(
                uploadId = uploadId,
                totalChunks = chunkCount,
                completedChunks = chunkCount,
                phase = Phase.FINALIZING,
            )
        )

        val completeRequest = CompleteUploadRequest(
            totalChunks = chunkCount,
            fileChecksum = "sha256:$ciphertextSha256",
            // Stamped server-side onto the new `FileVersion` row and echoed
            // back on subsequent fetches (FileVersionDto.deviceName), which
            // the versions screen renders under each row. Reuses
            // DeviceInfoProvider (the existing single source of truth for
            // "what is this device") rather than minting a parallel device
            // label. Read at finalize time so a test fake can mutate the
            // label between calls.
            deviceName = deviceInfoProvider.getDeviceInfo().deviceName.takeIf { it.isNotBlank() },
            baseVersionId = baseVersionId,
        )

        return when (val r = apiService.complete(uploadId, completeRequest)) {
            is Result.Success -> {
                // Phase E — promote the temp ciphertext into the persistent
                // (pinned) or warm (unpinned) cache BEFORE wiping it. Key on
                // the server-authoritative currentVersionId (NOT the
                // client-generated record.versionId, which can diverge on the
                // overwrite / Keep-Mine path per ADR-025). Read the DTO fields
                // before toDomain(). Best-effort: never fails the upload.
                promoteTempToCache(
                    fileId = fileId,
                    currentVersionId = r.data.currentVersionId,
                    wrappedDek = wrappedDek,
                    plaintextSize = r.data.plaintextSize,
                    tempHandle = tempHandle,
                )
                pendingUploadDao.delete(uploadId)
                tempCipherStore.delete(tempHandle)
                emitProgress(
                    UploadProgress(
                        uploadId = uploadId,
                        totalChunks = chunkCount,
                        completedChunks = chunkCount,
                        phase = Phase.DONE,
                    )
                )
                Result.Success(r.data.toDomain())
            }
            // A 404/410 on /complete is the session-gone case (expired or torn
            // down server-side) — terminal, recover via re-initiate, NOT a
            // transient Network retry (which would spin the Worker forever).
            // The S3-object-gone 500 already arrives mapped as
            // UploadErrorCode.SessionExpired (UploadApiService.complete) and
            // flows through toUploadError() -> SessionExpired below.
            is Result.Failure -> {
                // D1: a 409 on /complete is the "finalised under another
                // device's racing complete" path — same conflict body shape as
                // initiate. Synthesize off the body before propagating.
                maybeRecordEditEditConflict(r.error)
                val mapped =
                    if (r.error == DataError.Remote.NOT_FOUND) UploadError.SessionExpired
                    else r.error.toUploadError()
                // ADR-025 — chunk-stage VersionConflict quarantines the row.
                // The temp ciphertext blob stays on disk so Keep Mine can
                // re-upload it via /uploads/initiate with overwrite=true.
                // App-lifetime scope so a Worker cancellation racing with this
                // branch doesn't leak the temp.
                if (mapped is UploadError.VersionConflict) {
                    applicationScope.async {
                        pendingUploadDao.setStatus(
                            uploadId = uploadId,
                            status = PendingUploadEntity.STATUS_AWAITING_CONFLICT_RESOLUTION,
                        )
                    }.await()
                }
                Result.Failure(mapped)
            }
        }
    }

    /**
     * Tries to publish a progress snapshot without suspending. SharedFlow's
     * `tryEmit` returns false when the buffer is full — we silently drop in
     * that case (the next emit will surface the latest state).
     */
    private fun emitProgress(progress: UploadProgress) {
        progressEvents.tryEmit(progress)
    }

    /**
     * D2 Path II: synthesize a `DeletedElsewhere` conflict when
     * `POST /uploads/initiate` returns 404 against an UPDATE upload and
     * there's no keep-both token in flight.
     *
     * Preconditions (all must hold to fire the synthesis):
     *  - `error == DataError.Remote.NOT_FOUND`,
     *  - `request.baseVersionId != null` — a new-file upload (no base) can't
     *    be a D2 race; the error is some other "no parent" / "vanished"
     *    case the user surfaces differently,
     *  - `request.keepBothToken == null` — the keep-both re-upload uses a
     *    server-minted token; a 404 there is "token invalid", not a D2.
     *
     * Fire-and-forget: synthesis MUST NOT mask the upload error. The pending
     * row stays + the upload error propagates to the Worker (terminal) as
     * before; the conflict row appears alongside it.
     */
    private suspend fun maybeSynthesizeDeletedElsewhere(
        request: InitiateUploadRequest,
        error: DataError,
    ) {
        if (error != DataError.Remote.NOT_FOUND) return
        if (request.baseVersionId == null) return
        if (request.keepBothToken != null) return
        // CancellationException FIRST — it extends IllegalStateException →
        // RuntimeException → Exception, so any later catch arm (including
        // the IllegalStateException one below and the Exception one below
        // that) would absorb it and break structured concurrency.
        // Memory rule [[feedback_avoid_runcatching_swallows_cancellation]].
        // Possible non-cancellation throws:
        //  - IllegalStateException — Koin resolution edge case (singleton
        //    provider lambda) or Room/SQLite internal error.
        //  - Generic Exception — defensive catch-all for any other infra
        //    failure; the synthesis is fire-and-forget so logging + swallowing
        //    is the correct policy (the upload error still propagates).
        try {
            val r = conflictRepositoryProvider().synthesizeDeletedElsewhere(request.fileId)
            if (r is Result.Failure) {
                logger.warn(
                    TAG,
                    "D2 Path II synthesis returned Failure for ${request.fileId}: ${r.error}",
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: IllegalStateException) {
            logger.warn(TAG, "D2 Path II synthesis IllegalStateException for ${request.fileId}", e)
        } catch (e: Exception) {
            logger.warn(TAG, "D2 Path II synthesis threw for ${request.fileId}", e)
        }
    }

    /**
     * D1: synthesize a local `ConflictRecord` from a 409 `FILE_VERSION_CONFLICT`
     * response so the Sync screen lights up immediately, without waiting for
     * the SSE `FILE_VERSION_CONFLICT_DETECTED` round-trip. Called at every
     * `/uploads/initiate` and `/uploads/{id}/complete` failure path on the
     * conflicted device.
     *
     * The SSE handler on `SyncEventDispatcher` continues to drive cross-device
     * fan-out unchanged; when it later arrives on the conflicted device, the
     * upsert refreshes the same row by `fileId` PK (semantically identical
     * wire data).
     *
     * Fire-and-forget — synthesis MUST NOT mask the upload error. Skipped
     * silently when the 409 body lacks the structured `conflictDetected` block
     * (older servers; the SSE-only path still works).
     */
    private suspend fun maybeRecordEditEditConflict(error: DataError) {
        val versionConflict = error as? UploadErrorCode.VersionConflict ?: return
        val details = versionConflict.conflictDetected ?: return
        // Device-test 3.5 follow-up: the server's `mine.deviceName` is null at
        // initiate-stage 409 (the client hadn't minted a version yet, so the
        // server has no device label to echo back). But "mine" IS the current
        // device — we have authoritative info via `deviceInfoProvider`. Fall
        // back to that so the dialog shows the user's real device name
        // instead of a blank cell. Server-provided value wins when it exists
        // (e.g., 409 on /complete, where the server already wrote the row).
        val mineDeviceName: String? = details.mineDeviceName
            ?: deviceInfoProvider.getDeviceInfo().deviceName.takeIf { it.isNotBlank() }
        // CancellationException FIRST — see maybeSynthesizeDeletedElsewhere
        // above for the policy. CE extends Exception, so any other catch arm
        // would silently absorb it and break structured concurrency.
        // Memory rule [[feedback_avoid_runcatching_swallows_cancellation]].
        try {
            val r = conflictRepositoryProvider().recordEditEditConflict(
                // fileId is required on the wire (parseVersionConflictDetected
                // returns null otherwise) — taking it from the payload keeps
                // the helper callable from any failure path regardless of
                // local-variable scope (the /complete path doesn't have fileId
                // in its `finalize` signature).
                fileId = details.fileId,
                theirsVersionId = details.theirsVersionId,
                mineVersionId = details.mineVersionId,
                mineDeviceName = mineDeviceName,
                theirsDeviceName = details.theirsDeviceName,
                mineSizeBytes = details.mineSizeBytes,
                theirsSizeBytes = details.theirsSizeBytes,
            )
            if (r is Result.Failure) {
                logger.warn(
                    TAG,
                    "D1 conflict synthesis returned Failure for ${details.fileId}: ${r.error}",
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: IllegalStateException) {
            logger.warn(TAG, "D1 conflict synthesis IllegalStateException for ${details.fileId}", e)
        } catch (e: Exception) {
            logger.warn(TAG, "D1 conflict synthesis threw for ${details.fileId}", e)
        }
    }

    /**
     * ADR-025 — maps a `/uploads/initiate` failure into the typed
     * [UploadError] surface, with the extra refinement that a bare 404
     * (`DataError.Remote.NOT_FOUND`) against an UPDATE upload
     * (`baseVersionId != null` AND no `keepBothToken`) becomes
     * [UploadError.FileNotFound] — the recoverable D2 case — rather than
     * the generic [UploadError.Network] wrapper. Every other 404 (new file,
     * keepBoth) still maps via the generic mapper so the error surface
     * stays narrow.
     */
    private fun mapInitiateError(
        error: DataError,
        request: InitiateUploadRequest,
    ): UploadError {
        val isUpdateUpload = request.baseVersionId != null && request.keepBothToken == null
        if (error == DataError.Remote.NOT_FOUND && isUpdateUpload) {
            return UploadError.FileNotFound
        }
        return error.toUploadError()
    }

    /**
     * ADR-025 — returns `true` for the two recoverable initiate-error
     * classes that preserve the temp ciphertext: [UploadError.VersionConflict]
     * (D1 EditEdit at /initiate) and [UploadError.FileNotFound] (D2
     * DeletedElsewhere). Every other error class wipes the temp and lets
     * the user re-pick a file.
     */
    private fun isRecoverableInitiate(error: UploadError): Boolean = when (error) {
        is UploadError.VersionConflict, UploadError.FileNotFound -> true
        else -> false
    }

    /**
     * ADR-025 — persists a `pending_uploads` row with `status =
     * AWAITING_CONFLICT_RESOLUTION` so the resolution UI can find the
     * encrypted plaintext that was just produced by the encrypt pass. The
     * row carries everything Keep Mine / Save As New need to re-upload from
     * the preserved temp: handle, wrappedDek, plaintextSize, chunk plan,
     * expectedCiphertextSha256, displayName, mimeType, parentId,
     * baseVersionId, lastErrorCode. Status defaults to AWAITING here.
     *
     * The uploadId is synthesised locally (`awaiting-{fileId}-{nowMs}`)
     * because the server never minted one — the conflict happened before
     * `/uploads/initiate` returned a server session id. The locally-minted
     * id is human-debuggable and collision-free across concurrent
     * conflict-awaiting rows for the same file.
     *
     * `expiresAt` is set to now + 30 days per the ADR-025 §8 TTL policy.
     * The cold-start sweep (future follow-up) deletes rows whose expiresAt
     * has passed AND whose status is AWAITING.
     */
    private suspend fun persistConflictAwaitingRow(
        initiateRequest: InitiateUploadRequest,
        tempHandle: String,
        wrappedDek: String,
        ciphertextSha256: String,
        chunkCount: Int,
        lastErrorCode: String,
    ) {
        val now = Clock.System.now()
        val expiresAt = (now + 30.days).toString()
        val syntheticUploadId =
            "awaiting-${initiateRequest.fileId}-${now.toEpochMilliseconds()}"
        pendingUploadDao.upsert(
            PendingUploadEntity(
                uploadId = syntheticUploadId,
                fileId = initiateRequest.fileId,
                versionId = initiateRequest.versionId,
                plaintextSize = initiateRequest.plaintextSize,
                chunkSize = initiateRequest.chunkSize,
                chunkCount = chunkCount,
                lastSuccessfulChunk = -1,
                temporaryCipherFilePath = tempHandle,
                displayName = initiateRequest.fileName,
                mimeType = initiateRequest.mimeType,
                parentId = initiateRequest.parentId,
                baseVersionId = initiateRequest.baseVersionId,
                keepBothToken = initiateRequest.keepBothToken,
                expectedCiphertextSha256 = ciphertextSha256,
                expiresAt = expiresAt,
                createdAt = now.toEpochMilliseconds(),
                lastErrorCode = lastErrorCode,
                wrappedDek = wrappedDek,
                status = PendingUploadEntity.STATUS_AWAITING_CONFLICT_RESOLUTION,
            ),
        )
    }

    private companion object {

        const val TAG = "UploadRepository"

        /**
         * 1 GB — matches `foldio.upload.max-file-size-bytes` per
         * `docs/backend-api/04-upload-flow.md`. Pre-flight check only;
         * authoritative limit is enforced by the server.
         */
        const val MAX_UPLOAD_BYTES = 1_073_741_824L

        const val MAX_CHUNK_CHECKSUM_RETRIES = 3
    }
}
