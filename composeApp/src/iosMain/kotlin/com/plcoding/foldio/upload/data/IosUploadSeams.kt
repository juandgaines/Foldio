package com.plcoding.foldio.upload.data

import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSURLRequest

/**
 * Seam the [IosUploadEngine] depends on so its ordered-chunk state machine is unit-testable without
 * a live `NSURLSession` (absent in `iosSimulatorArm64Test`). Prod impl is [IosUploadUrlSession].
 *
 * `uploadId|chunkIndex` rides in the task's `taskDescription` — `nsurlsessiond` persists it WITH the
 * task out of process, so it survives app death (no `pending_uploads.urlSessionTaskId` column; the
 * server-authoritative `lastSuccessfulChunk` mirrored onto the row is the durable cursor instead).
 */
@OptIn(ExperimentalForeignApi::class)
internal interface UploadTransfer {

    /**
     * Create a background `uploadTask(with:fromFile:)` for one encrypted chunk WITHOUT starting it.
     * MANDATORY `fromFile:` — a background-session `Data`/stream body fails after suspension and can
     * crash `nsurlsessiond` (-997). Returns the OS task id (or [NO_TASK]).
     */
    suspend fun createUpload(request: NSURLRequest, fromFilePath: String, uploadId: String, chunkIndex: Int): Long

    /** Start a task previously created by [createUpload]. */
    suspend fun resume(taskId: Long)

    /** Cancel every in-flight chunk task (logout / cancel-all). Best-effort. */
    suspend fun cancelAll()

    /** Cancel any in-flight chunk task carrying [uploadId]. Best-effort. */
    suspend fun cancel(uploadId: String)

    companion object {
        /** Sentinel "no URLSession task" id. Real task identifiers are ≥ 0. */
        const val NO_TASK = -1L

        /** Reassociation key encoded into `taskDescription`. `|` is safe — uploadId is a UUID. */
        fun key(uploadId: String, chunkIndex: Int) = "$uploadId|$chunkIndex"
    }
}

/**
 * HYBRID auth seam (PR4b): builds the chunk `PUT` request so the ENGINE never depends on concrete
 * auth. Today's [AuthedChunkRequestFactory] targets our authenticated backend; a future
 * `PresignedChunkRequestFactory` (presigned-S3 per-chunk URL) is a drop-in DI swap with zero engine
 * change. [refreshCredentials] is the foreground 401-recovery hook (§2.5).
 */
@OptIn(ExperimentalForeignApi::class)
internal interface ChunkRequestFactory {

    /** Build `PUT /uploads/{uploadId}/chunks/{chunkIndex}`. `null` when it can't (e.g. no bearer). */
    suspend fun requestFor(uploadId: String, chunkIndex: Int, checksumHex: String): NSURLRequest?

    /** Force a token refresh before the resume scan re-enqueues rows that may have 401'd in background. */
    suspend fun refreshCredentials()
}
