package com.plcoding.foldio.filemanagement.domain

/**
 * Async batch-operation handle returned by `batch-delete-async` /
 * `batch-move-async`. The UI shows the operationId and (optionally)
 * polls the corresponding status endpoint while SSE
 * `OPERATION_PROGRESS` / `OPERATION_COMPLETED` / `OPERATION_FAILED`
 * events drive the live state. See `docs/backend-api/03-items.md`.
 */
data class BatchOperationHandle(
    val operationId: String,
    val totalItems: Int,
)

/**
 * Status snapshot from `GET /files/batch-{type}-async/{operationId}`.
 *
 * `failureKind` distinguishes preconditions (rejected before the loop —
 * `errorCode` is populated) from per-item partial failures (errors ride
 * on [failedItems]). UI surfaces partial failures inline so the user
 * can retry only the failed entries (`docs/spec-sections/010-camera-...`).
 */
data class BatchOperationStatus(
    val operationId: String,
    val status: BatchStatus,
    val totalItems: Int,
    val processedItems: Int,
    val failedItemsCount: Int,
    val failureKind: BatchFailureKind?,
    val errorCode: String?,
    val failedItems: List<BatchFailedItem>,
)

enum class BatchStatus { IN_PROGRESS, COMPLETED, FAILED, UNKNOWN }

enum class BatchFailureKind { PRECONDITION, PARTIAL, UNKNOWN }

data class BatchFailedItem(
    val itemId: String,
    val errorCode: String,
    val name: String?,
)
