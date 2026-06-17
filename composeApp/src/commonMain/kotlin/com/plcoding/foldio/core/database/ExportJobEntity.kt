package com.plcoding.foldio.core.database

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * One row per in-flight "Download to Files → On My iPhone → Foldio → Downloads"
 * export (#298, iOS parity for Android's `DownloadExportWorker`).
 *
 * ## Why a durable row is mandatory on iOS
 *
 * The transfer runs in a background `NSURLSession` that the OS owns out of
 * process: it can finish while the app is suspended or even terminated, then
 * relaunch the app to deliver the completion. The relaunched process has none
 * of the in-flight state from `enqueueExport` — the only way the URLSession
 * delegate (or a foreground resume scan) can map a finished download task back
 * to "which file, which version, which DEK, what's the next step" is a record
 * that survived the death. The OS-assigned `NSURLSessionTask.taskIdentifier`
 * (stable per task within a session) is the join key.
 *
 * Force-quit / restart also interrupts the background download — the row lets
 * the next foreground launch re-enqueue (`AWAITING_BYTES`) or finish the
 * decrypt (`AWAITING_DECRYPT`) instead of silently dropping the user's export.
 *
 * This is an iOS-only consumer, but the entity lives in commonMain (Room's KMP
 * code-gen needs every `@Entity` referenced by `FoldioDatabase` to be common).
 * Android's export uses WorkManager's own durable queue and never writes here.
 *
 * Stored columns:
 *
 *  - `jobId` — client-generated UUID, PK. Stable across the whole export so the
 *    decrypt step and the completion notification reference one identity.
 *  - `fileId` / `versionId` — canonical UUID strings of the file + version to
 *    decrypt. `versionId` also gates the cache-hit reuse (must match the cached
 *    `downloads` row's version).
 *  - `displayName` — final file name written under `Documents/Downloads/`.
 *  - `mimeType` — informational; iOS infers the UTType from the extension.
 *  - `wrappedDek` — base64 AES-GCM wrap of the per-version DEK under the user's
 *    masterKey (ADR-023), captured at enqueue from `getDownloadUrl` (or the
 *    cache-hit `downloads` row). The decrypt step unwraps it with the ADR-011
 *    worker key. Sensitive — relies on the SQLCipher-at-rest DB encryption.
 *  - `urlSessionTaskId` — the OS-assigned `NSURLSessionTask.taskIdentifier` of
 *    the background download task. `-1` until the task is created (e.g. a
 *    cache-hit job that skips the network entirely, or before the task starts).
 *    The URLSession delegate looks the row up by this on `didFinishDownloadingTo`
 *    / `didCompleteWithError` after a relaunch.
 *  - `cipherPath` — opaque `file://…` path to the moved-in-place ciphertext
 *    under a NON-exposed app dir (`NSDocumentDirectory/export_cipher/`), set by
 *    the delegate's `didFinishDownloadingTo` before flipping to AWAITING_DECRYPT.
 *    Null while AWAITING_BYTES; the encrypted bytes never land in Documents/Downloads.
 *  - `state` — [com.plcoding.foldio.externaledit.domain.ExportJobState] name
 *    string (human-debuggable, additive-safe — never an ordinal).
 *  - `createdAt` — enqueue time (epoch millis); the foreground resume scan and
 *    any cleanup order oldest-first.
 *  - `errorReason` — stable code persisted on a terminal FAILED so a restored
 *    row can show / log the real reason after process death. Null otherwise.
 */
@Entity(
    tableName = "export_jobs",
    indices = [Index(value = ["urlSessionTaskId"])],
)
data class ExportJobEntity(
    @PrimaryKey val jobId: String,
    val fileId: String,
    val versionId: String,
    val displayName: String,
    val mimeType: String,
    val wrappedDek: String,
    val urlSessionTaskId: Long,
    val cipherPath: String?,
    val state: String,
    val createdAt: Long,
    val errorReason: String?,
)
