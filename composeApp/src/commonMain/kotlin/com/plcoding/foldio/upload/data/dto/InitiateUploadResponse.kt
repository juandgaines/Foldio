package com.plcoding.foldio.upload.data.dto

import kotlinx.serialization.Serializable

/**
 * Response body of `POST /uploads/initiate` per
 * `docs/backend-api/04-upload-flow.md`.
 *
 * `totalChunks` echoes the `chunkCount` the client sent — kept here for the
 * client to assert agreement before streaming chunks.
 */
@Serializable
internal data class InitiateUploadResponse(
    val uploadId: String,
    val chunkSize: Int,
    val totalChunks: Int,
    val expiresAt: String,
)
