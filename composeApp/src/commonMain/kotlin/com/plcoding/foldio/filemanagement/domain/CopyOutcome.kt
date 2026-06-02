package com.plcoding.foldio.filemanagement.domain

/**
 * Domain view of the dual-mode `POST /files/{sourceFileId}/copy` response.
 *
 * - [SyncFileCopy] when the source is a single file (HTTP 200): the server
 *   returns only the identifiers of the new file row. The full content item
 *   is materialised into Room asynchronously by the SSE `ItemCreated` handler
 *   (verified on-device: SSE `RX ItemCreated id=... itemId=<fileId>` →
 *   `GET /files/<fileId>` → Room upsert follows automatically). The VM only
 *   needs "success" to clear the clipboard + fire the Pasted snackbar.
 * - [AsyncFolderCopy] when the source is a folder (HTTP 202): the server
 *   accepted an async operation and the client follows progress via SSE
 *   `OPERATION_PROGRESS` / `OPERATION_COMPLETED` / `OPERATION_FAILED` events
 *   with `operationType = "COPY"` (or polls `pollCopyAsyncStatus`).
 *
 * The repository surface ([FileRepository.copyFile]) returns this sealed type
 * so the ViewModel can render the right post-action UI (snackbar variant +
 * clipboard clear) without re-introspecting the HTTP status code.
 *
 * Pre-PR #195 device-test the variant carried `item: Item + newVersionId`,
 * but the wire DTO didn't actually return the full item — the JsonConvertException
 * surfaced as a generic "Unknown error" snackbar even though the copy succeeded
 * server-side. See `CopyDtos.kt` for the wire shape fix.
 */
sealed interface CopyOutcome {
    /**
     * @property fileId New file's identifier.
     * @property newVersionId New version row's identifier.
     * @property createdAt Server-stamped creation time (ISO-8601 string,
     *   passed through opaque — the VM doesn't parse it; consumers that
     *   need to render it can.
     */
    data class SyncFileCopy(
        val fileId: String,
        val newVersionId: String,
        val createdAt: String,
    ) : CopyOutcome
    data class AsyncFolderCopy(val handle: BatchOperationHandle) : CopyOutcome
}

/**
 * Polled status of an async folder-copy operation. Mirrors the
 * batch-delete / batch-move status shape so the ViewModel can render a single
 * "operation progress" UI surface across all three async operation kinds.
 *
 * Pre-PR #195 audit (third DTO retest atop `bd83992`) this carried a
 * `newFolderId: String?` field that didn't exist on the wire — see the
 * `FolderCopyStatusDto` KDoc for the audit narrative. No UI consumer ever
 * read it; the destination root is the caller-supplied `parentId`, which
 * the VM already has from `state.currentFolder`.
 */
data class FolderCopyStatus(
    val operationId: String,
    val status: BatchStatus,
    val totalItems: Int,
    val processedItems: Int,
    val failedItemsCount: Int,
    val failureKind: BatchFailureKind?,
    val errorCode: String?,
    val failedItems: List<BatchFailedItem>,
)
