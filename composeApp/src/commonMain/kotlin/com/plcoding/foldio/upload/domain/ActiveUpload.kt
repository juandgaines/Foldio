package com.plcoding.foldio.upload.domain

/**
 * #299 — domain projection of one in-flight upload session returned by
 * `GET /uploads` (see `docs/backend-api/04-upload-flow.md` §List active
 * uploads). The quota-recovery flow lists these, groups them by [deviceName],
 * and offers per-device / cancel-all via `DELETE /uploads/{id}`.
 *
 * Progress for a session ≈ `(lastSuccessfulChunk + 1) / totalChunks`;
 * `lastSuccessfulChunk == -1` ⇒ queued (no chunk accepted yet).
 *
 * [deviceName] is nullable — sessions started before the server stored the
 * field have `null`. [parentId] is `null` for root-level uploads.
 */
data class ActiveUpload(
    val uploadId: String,
    val fileName: String,
    val deviceName: String?,
    val plaintextSize: Long,
    val reservedBytes: Long,
    val status: String,
    val parentId: String?,
    val lastSuccessfulChunk: Int,
    val totalChunks: Int,
    val createdAt: String?,
    val expiresAt: String?,
)
