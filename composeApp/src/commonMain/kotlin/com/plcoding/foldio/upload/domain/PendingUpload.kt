package com.plcoding.foldio.upload.domain

/**
 * Domain projection of an in-flight upload session row, exposed to other
 * features through [PendingUploadQuery]. Holds only the fields cross-feature
 * consumers actually read today — see EXT-007 / EXT-008 in
 * `docs/reviews/w5-prime-conflicts-external-review.md`.
 *
 * Field provenance is the equivalent column on
 * `com.plcoding.foldio.upload.data.database.PendingUploadEntity`; the adapter
 * in `upload/data/PendingUploadQueryImpl` is the only mapper.
 *
 * Consumers:
 *  - `conflicts.data.ConflictRepositoryImpl.discardLocal` reads
 *    [baseVersionId] (cache-key wipe) and [uploadId] (cancel + delete row);
 *  - `conflicts.data.ConflictRepositoryImpl.saveAsNew` reads [baseVersionId],
 *    [displayName], [mimeType], [parentId], and [uploadId];
 *  - `conflicts.data.ConflictRepositoryImpl.keepBoth` reads [parentId] /
 *    [mimeType] as a fallback when the cached [Item] doesn't have them yet;
 *  - `sync.data.SyncEventDispatcher.synthesizeDeletedElsewhereIfNeeded` reads
 *    [baseVersionId], [uploadId], and [plaintextSize].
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
)
