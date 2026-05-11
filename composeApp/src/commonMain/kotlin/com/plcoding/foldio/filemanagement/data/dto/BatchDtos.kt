package com.plcoding.foldio.filemanagement.data.dto

import kotlinx.serialization.Serializable

/**
 * Wire DTOs for the four batch endpoints in `docs/backend-api/03-items.md`.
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

/**
 * `POST /files/batch-delete-async` returns `202 Accepted` with an
 * operationId the client polls for status (or follows via SSE).
 */
@Serializable
internal data class BatchDeleteAcceptedDto(
    val operationId: String,
    val status: String,
    val totalItems: Int,
    val createdAt: String,
)

/**
 * `POST /files/batch-move-async` — same shape as
 * [BatchDeleteAcceptedDto] plus `targetParentId` for caller reference.
 */
@Serializable
internal data class BatchMoveAcceptedDto(
    val operationId: String,
    val status: String,
    val totalItems: Int,
    val targetParentId: String?,
    val createdAt: String,
)

/**
 * Per-item failure entry inside [BatchDeleteStatusDto] /
 * [BatchMoveStatusDto] `failedItemsDetail`.
 */
@Serializable
internal data class BatchFailedItemDto(
    val itemId: String,
    val errorCode: String,
    val name: String? = null,
)

/**
 * `GET /files/batch-delete-async/{operationId}` poll response.
 *
 * `status` is one of `IN_PROGRESS | COMPLETED | FAILED`. `failureKind`
 * is null until terminal — then `PRECONDITION` (rejected before the
 * loop) or `PARTIAL` (some items failed). `errorCode` is set for
 * preconditions; per-item failures ride on `failedItemsDetail`.
 */
@Serializable
internal data class BatchDeleteStatusDto(
    val operationId: String,
    val status: String,
    val totalItems: Int,
    val processedItems: Int,
    val failedItems: Int,
    val createdAt: String,
    val completedAt: String? = null,
    val failureKind: String? = null,
    val errorCode: String? = null,
    val failedItemsDetail: List<BatchFailedItemDto> = emptyList(),
)

/**
 * Same as [BatchDeleteStatusDto] plus `targetParentId` for the move op.
 */
@Serializable
internal data class BatchMoveStatusDto(
    val operationId: String,
    val status: String,
    val totalItems: Int,
    val processedItems: Int,
    val failedItems: Int,
    val targetParentId: String? = null,
    val createdAt: String,
    val completedAt: String? = null,
    val failureKind: String? = null,
    val errorCode: String? = null,
    val failedItemsDetail: List<BatchFailedItemDto> = emptyList(),
)
