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

    /** Start a task previously created by [createDownload]. */
    suspend fun resume(taskId: Long)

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
