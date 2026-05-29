package com.plcoding.foldio.upload.data.dto

import kotlinx.serialization.Serializable

/**
 * Body of `POST /uploads/{id}/complete` per
 * `docs/backend-api/04-upload-flow.md`.
 *
 * `fileChecksum` MUST be `sha256:` + the same 64-hex value the client sent
 * as `expectedCiphertextSha256` at initiate.
 *
 * `deviceName` is sourced from
 * [com.plcoding.foldio.deviceinfo.domain.DeviceInfoProvider.getDeviceInfo]
 * and stamped onto the server-side `FileVersion` row so the versions screen
 * can render "Pixel 8 Pro · 4.5 MB" instead of the localised
 * "Unknown device" fallback (Fix-1, file-versioning device-test triage).
 */
@Serializable
internal data class CompleteUploadRequest(
    val totalChunks: Int,
    val fileChecksum: String,
    val deviceName: String? = null,
    val baseVersionId: String? = null,
)
