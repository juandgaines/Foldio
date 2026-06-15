package com.plcoding.foldio.upload.data.dto

import kotlinx.serialization.Serializable

/**
 * Wire shape of one element of the `GET /uploads` array response (#299) — see
 * `docs/backend-api/04-upload-flow.md` §List active uploads. Mapped to the
 * domain `ActiveUpload` at the repository boundary; never leaks past data.
 *
 * `deviceName` / `parentId` are nullable per the doc (older sessions / root
 * uploads). `lastSuccessfulChunk` is `-1` when no chunk has been accepted yet.
 */
@Serializable
internal data class ActiveUploadDto(
    val uploadId: String,
    val fileName: String,
    val deviceName: String? = null,
    val plaintextSize: Long,
    val reservedBytes: Long,
    val status: String,
    val parentId: String? = null,
    val lastSuccessfulChunk: Int,
    val totalChunks: Int,
    val createdAt: String? = null,
    val expiresAt: String? = null,
)
