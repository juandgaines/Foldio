package com.plcoding.foldio.filemanagement.data.dto

import kotlinx.serialization.Serializable

/**
 * Wire DTOs for the sync batch endpoints in `docs/backend-api/03-items.md`.
 *
 * The request body field is `itemIds` (matches the API doc; the v1 spec
 * 002 text used `fileIds` but the spec was corrected in UPG-002 R3 PR1
 * commit 1 to match the API doc). All endpoints are capped at 100 entries
 * per request.
 */

@Serializable
internal data class BatchDeleteRequestDto(
    val itemIds: List<String>,
)

@Serializable
internal data class BatchMoveRequestDto(
    val itemIds: List<String>,
    val targetParentId: String?,
)
