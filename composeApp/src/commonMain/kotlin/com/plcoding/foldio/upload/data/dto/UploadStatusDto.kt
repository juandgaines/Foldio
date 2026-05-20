package com.plcoding.foldio.upload.data.dto

import kotlinx.serialization.Serializable

/**
 * Response body of `GET /uploads/{id}/status` per
 * `docs/backend-api/04-upload-flow.md`.
 *
 * `status` is one of `INITIATED | IN_PROGRESS | COMPLETED | FAILED | CANCELLED`.
 * Resume picks up from `lastSuccessfulChunk + 1` when in `INITIATED` /
 * `IN_PROGRESS`.
 */
@Serializable
internal data class UploadStatusDto(
    val uploadId: String,
    val status: String,
    val lastSuccessfulChunk: Int,
    val totalChunks: Int,
    val expiresAt: String,
)

internal enum class UploadSessionStatus {
    INITIATED, IN_PROGRESS, COMPLETED, FAILED, CANCELLED, UNKNOWN;

    companion object {
        fun parse(raw: String): UploadSessionStatus =
            entries.find { it.name == raw } ?: UNKNOWN
    }
}
