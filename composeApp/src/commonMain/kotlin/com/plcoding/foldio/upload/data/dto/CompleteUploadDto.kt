package com.plcoding.foldio.upload.data.dto

import kotlinx.serialization.Serializable

/**
 * Response body of `POST /uploads/{id}/complete` per
 * `docs/backend-api/04-upload-flow.md`.
 *
 * `sizeBytes` is the encrypted-envelope size on the wire; `plaintextSize`
 * is the original cleartext byte count (needed for decrypt-side reassembly
 * in R5.4). `chunkSize` / `chunkCount` echo the values the client declared
 * at initiate.
 */
@Serializable
internal data class CompleteUploadDto(
    val fileId: String,
    val fileName: String,
    val sizeBytes: Long,
    val currentVersionId: String,
    val versionNumber: Int,
    val downloadUrl: String? = null,
    val downloadUrlExpiresAt: String? = null,
    val plaintextSize: Long,
    val chunkSize: Int,
    val chunkCount: Int,
    val mimeType: String? = null,
    val parentId: String? = null,
    val createdAt: String? = null,
    val updatedAt: String? = null,
)
