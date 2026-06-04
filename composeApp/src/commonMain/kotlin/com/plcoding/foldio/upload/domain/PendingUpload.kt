package com.plcoding.foldio.upload.domain

/**
 * Domain projection of an in-flight upload session row, exposed to other
 * features through [PendingUploadQuery]. Holds the fields cross-feature
 * consumers actually read — see EXT-007 / EXT-008 in
 * `docs/reviews/w5-prime-conflicts-external-review.md`.
 *
 * Field provenance is the equivalent column on
 * `com.plcoding.foldio.upload.data.database.PendingUploadEntity`; the adapter
 * in `upload/data/PendingUploadQueryImpl` is the only mapper.
 *
 * Consumers:
 *  - `conflicts.data.ConflictRepositoryImpl.discardLocal` reads
 *    [baseVersionId] (cache-key wipe) and [uploadId] (cancel + delete row);
 *  - `conflicts.data.ConflictRepositoryImpl.saveAsNew` /
 *    `.keepMine` (ADR-025) read [parentId], [displayName], [mimeType],
 *    [wrappedDek], [temporaryCipherFilePath], [chunkSize], [chunkCount],
 *    [plaintextSize] to decrypt + re-upload the preserved temp blob;
 *  - `sync.data.SyncEventDispatcher.synthesizeDeletedElsewhereIfNeeded`
 *    reads [baseVersionId], [uploadId], and [plaintextSize].
 *
 * Any new field a future consumer needs should be added here AND in the
 * mapper — never widened by leaking the Room entity back through this
 * interface.
 */
data class PendingUpload(
    val uploadId: String,
    val fileId: String,
    val baseVersionId: String?,
    val parentId: String?,
    val displayName: String,
    val mimeType: String,
    val plaintextSize: Long,
    /**
     * ADR-025 — base64-encoded wrapped DEK for this upload session.
     * Consumed by `ConflictRepositoryImpl` (Keep Mine / Save As New) to
     * unwrap the DEK and decrypt the preserved temp blob before
     * re-uploading. Field shape mirrors
     * [com.plcoding.foldio.upload.data.database.PendingUploadEntity.wrappedDek].
     */
    val wrappedDek: String,
    /**
     * ADR-025 — opaque handle to the preserved temp ciphertext blob (an
     * absolute file path on both platforms). Read via
     * [com.plcoding.foldio.upload.data.TempCipherStore.read] by the
     * Keep Mine / Save As New paths to recover plaintext.
     */
    val temporaryCipherFilePath: String,
    /** Chunk size used during the original encrypt pass (5 MiB on both platforms). */
    val chunkSize: Int,
    /** Total chunk count (= `ceil(plaintextSize / chunkSize)`). */
    val chunkCount: Int,
)
