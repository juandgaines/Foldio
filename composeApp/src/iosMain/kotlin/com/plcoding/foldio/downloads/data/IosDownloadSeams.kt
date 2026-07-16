package com.plcoding.foldio.downloads.data

/**
 * Thin seam the [IosDownloadEngine] depends on so its state-machine logic is unit-testable without a
 * live `NSURLSession` (absent in `iosSimulatorArm64Test`). Prod impl is [IosDownloadUrlSession];
 * tests supply a fake. (fileId, versionId) rides in the task's `taskDescription` — the reassociation
 * key that survives app death.
 */
internal interface DownloadTransfer {

    /** Create (but don't start) a background download of the presigned [url]; returns its OS task id
     *  (or [NO_TASK]). The task carries `fileId|versionId` in its `taskDescription`. */
    suspend fun createDownload(url: String, fileId: String, versionId: String): Long

    /** Start a task previously created by [createDownload] (or [resumeWithData]). */
    suspend fun resume(taskId: Long)

    /**
     * Recreate a task from the persisted URLSession resume-data blob for [fileId] (captured on an
     * interrupted `didCompleteWithError`) so it continues at the byte offset instead of restarting.
     * Returns the new task id (carrying `fileId|versionId`) WITHOUT starting it, or [NO_TASK] if no
     * usable blob exists — the caller then falls back to [createDownload].
     */
    suspend fun resumeWithData(fileId: String, versionId: String): Long

    /** Delete the persisted resume-data blob for [fileId] (on COMPLETED / FAILED / cancel / evict). */
    suspend fun clearResumeData(fileId: String)

    /** `fileId|versionId` keys of every in-flight task (from `getAllTasksWithCompletionHandler`), so
     *  the resume scan skips rows a live task still carries (no double-start). */
    suspend fun activeKeys(): Set<String>

    /** Cancel any in-flight task carrying [fileId], or all of them (logout). Best-effort. */
    suspend fun cancel(fileId: String)
    suspend fun cancelAll()

    companion object {
        /** Sentinel "no URLSession task" id. Real task identifiers are ≥ 0. */
        const val NO_TASK = -1L

        /** `taskDescription` reassociation key. `|` is safe — both ids are UUIDs. */
        fun key(fileId: String, versionId: String) = "$fileId|$versionId"
    }
}
