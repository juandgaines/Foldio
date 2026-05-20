package com.plcoding.foldio.upload.data.dto

import kotlinx.serialization.Serializable

/**
 * Body of `POST /uploads/{id}/complete` per
 * `docs/backend-api/04-upload-flow.md`.
 *
 * `fileChecksum` MUST be `sha256:` + the same 64-hex value the client sent
 * as `expectedCiphertextSha256` at initiate.
 *
 * `deviceName` is currently `null` in R5.1 — wired up by a future
 * `DeviceInfoProvider.uploaderName` extension (open question in the R5.1
 * delta doc).
 */
@Serializable
internal data class CompleteUploadRequest(
    val totalChunks: Int,
    val fileChecksum: String,
    val deviceName: String? = null,
    val baseVersionId: String? = null,
)
