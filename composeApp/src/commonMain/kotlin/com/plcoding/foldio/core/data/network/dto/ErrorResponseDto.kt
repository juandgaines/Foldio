package com.plcoding.foldio.core.data.network.dto

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

/**
 * Generic backend error envelope shared by every API service.
 *
 * Promoted from `filemanagement/data/dto` to `core/data/network/dto` per
 * EXT-009 (`docs/reviews/w5-prime-conflicts-external-review.md`, Round 2-bis) —
 * the DTO has no filemanagement-specific semantics and was being imported
 * cross-feature by `conflicts.data.ConflictApiService` and
 * `upload.data.UploadApiService` (a `data → data` violation). It now lives
 * with `ApiErrorDto` / `ApiErrorParser` as a piece of network infrastructure.
 */
@Serializable
internal data class ErrorResponseDto(
    val code: String,
    val message: String,
    val details: JsonObject? = null,
)
