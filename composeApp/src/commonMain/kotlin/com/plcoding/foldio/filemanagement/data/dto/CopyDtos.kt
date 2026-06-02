package com.plcoding.foldio.filemanagement.data.dto

import kotlinx.serialization.Serializable

/**
 * Wire DTOs for the dual-mode `POST /files/{sourceFileId}/copy` endpoint
 * per `docs/backend-api/03-items.md`.
 *
 * The same endpoint serves two response shapes distinguished by HTTP status:
 *  - **200 OK** with [CopyFileResultDto] when the source is a single file
 *    (synchronous; the new file row is returned inline).
 *  - **202 Accepted** with [FolderCopyAcceptedDto] when the source is a
 *    folder (async; the caller polls progress via
 *    `GET /files/copy-async/{operationId}` returning [FolderCopyStatusDto]
 *    OR follows SSE `OPERATION_PROGRESS` / `OPERATION_COMPLETED` /
 *    `OPERATION_FAILED` events with `operationType = "COPY"`).
 *
 * Under ADR-023 the server byte-copies the source version's ciphertext +
 * `wrappedDek` onto the new file row. The client does NO re-encryption — the
 * new file decrypts cleanly because its `wrappedDek` was copied verbatim from
 * the source (the wrap is AAD-free).
 */

/**
 * Request body for `POST /files/{sourceFileId}/copy`. All fields optional:
 *
 * - [sourceVersionId] — copy a specific past version, not the source's
 *   current. Null = copy current.
 * - [parentId] — destination folder; null = same folder as source.
 * - [name] — new filename; null = server picks a "Copy of …" default.
 * - [deviceName] — stamp on the new version row for the version-list UI;
 *   null = server picks (or stays empty).
 */
@Serializable
internal data class CopyFileRequest(
    val sourceVersionId: String? = null,
    val parentId: String? = null,
    val name: String? = null,
    val deviceName: String? = null,
)

/**
 * 200 OK response shape for a FILE-source copy.
 *
 * Per `docs/backend-api/03-items.md` and confirmed on-device against the
 * live server (Ktor log from PR #195 device-test, 2026-06-02), the server
 * returns ONLY the new file's identifiers — NOT the full content item:
 *
 * ```json
 * { "fileId": "uuid", "versionId": "uuid", "createdAt": "iso8601" }
 * ```
 *
 * The PR #190 implementation declared `item: ContentItemDto` + `newVersionId`,
 * which caused every successful copy to fail deserialization with
 * `JsonConvertException` ("Field 'item' is required"). The server-side copy
 * itself succeeded; only the response decode failed, surfacing as the generic
 * "Unknown error" snackbar even though the new file landed in the destination.
 *
 * The full content item is materialised into Room asynchronously by the SSE
 * `ItemCreated` handler (which fetches `GET /files/{id}` and upserts) — the
 * VM only needs "success" to clear the clipboard + fire the Pasted snackbar.
 */
@Serializable
internal data class CopyFileResultDto(
    val fileId: String,
    val versionId: String,
    val createdAt: String,
)

/**
 * 202 Accepted response shape for a FOLDER-source copy. The recursive copy
 * runs asynchronously server-side; the client follows progress via SSE
 * (`OPERATION_PROGRESS` / `OPERATION_COMPLETED` / `OPERATION_FAILED` with
 * `operationType = "COPY"`) or polls [FolderCopyStatusDto].
 */
@Serializable
internal data class FolderCopyAcceptedDto(
    val operationId: String,
    val status: String,
    val sourceFolderId: String,
    val parentId: String? = null,
    val createdAt: String,
)

/**
 * `GET /files/copy-async/{operationId}` poll response.
 *
 * Mirrors the [BatchMoveStatusDto] shape but adds `newFolderId` (populated on
 * COMPLETED for FOLDER sources so the UI can navigate to the new root) and
 * `targetParentId` (the destination folder the user picked).
 *
 * `status` is one of `IN_PROGRESS | COMPLETED | FAILED`. `failureKind` is null
 * until terminal — then `PRECONDITION` (rejected before the loop) or
 * `PARTIAL` (some descendant items failed). `errorCode` is set for
 * preconditions; per-item failures ride on `failedItemsDetail`.
 */
@Serializable
internal data class FolderCopyStatusDto(
    val operationId: String,
    val status: String,
    val totalItems: Int,
    val processedItems: Int,
    val failedItems: Int,
    val sourceFolderId: String,
    val parentId: String? = null,
    val newFolderId: String? = null,
    val createdAt: String,
    val completedAt: String? = null,
    val failureKind: String? = null,
    val errorCode: String? = null,
    val failedItemsDetail: List<BatchFailedItemDto> = emptyList(),
)
