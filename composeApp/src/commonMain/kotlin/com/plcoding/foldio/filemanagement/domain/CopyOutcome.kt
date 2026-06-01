package com.plcoding.foldio.filemanagement.domain

/**
 * Domain view of the dual-mode `POST /files/{sourceFileId}/copy` response.
 *
 * - [SyncFileCopy] when the source is a single file (HTTP 200): the new file
 *   is materialised server-side immediately and the [Item] + [newVersionId]
 *   are available inline.
 * - [AsyncFolderCopy] when the source is a folder (HTTP 202): the server
 *   accepted an async operation and the client follows progress via SSE
 *   `OPERATION_PROGRESS` / `OPERATION_COMPLETED` / `OPERATION_FAILED` events
 *   with `operationType = "COPY"` (or polls `pollCopyAsyncStatus`).
 *
 * The repository surface ([FileRepository.copyFile]) returns this sealed type
 * so the ViewModel can render the right post-action UI (immediate row vs.
 * progress chip) without re-introspecting the HTTP status code.
 */
sealed interface CopyOutcome {
    data class SyncFileCopy(val item: Item, val newVersionId: String) : CopyOutcome
    data class AsyncFolderCopy(val handle: BatchOperationHandle) : CopyOutcome
}

/**
 * Polled status of an async folder-copy operation. Mirrors the
 * batch-delete / batch-move status shape so the ViewModel can render a single
 * "operation progress" UI surface across all three async operation kinds.
 *
 * [newFolderId] is non-null once [status] is COMPLETED — the UI can navigate
 * the user to the new root.
 */
data class FolderCopyStatus(
    val operationId: String,
    val status: BatchStatus,
    val totalItems: Int,
    val processedItems: Int,
    val failedItemsCount: Int,
    val newFolderId: String?,
    val failureKind: BatchFailureKind?,
    val errorCode: String?,
    val failedItems: List<BatchFailedItem>,
)
