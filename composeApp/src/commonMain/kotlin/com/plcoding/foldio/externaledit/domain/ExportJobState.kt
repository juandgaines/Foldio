package com.plcoding.foldio.externaledit.domain

/**
 * Lifecycle of a background-URLSession Files-Downloads export (#298, iOS).
 * Stored as the enum `name` on [com.plcoding.foldio.core.database.ExportJobEntity].
 *
 * Forward-only state machine:
 *
 * ```
 *  AWAITING_BYTES ──(URLSession didFinishDownloadingTo)──▶ AWAITING_DECRYPT
 *       │                                                        │
 *       │ (didCompleteWithError, non-recoverable)                │ (decrypt + write OK)
 *       ▼                                                        ▼
 *     FAILED ◀──(decrypt integrity / write failure)──────────  DONE
 * ```
 *
 *  - [AWAITING_BYTES] — the background download task is running (or pending a
 *    relaunch). On a cache-hit job the bytes are already on disk, so the
 *    scheduler skips straight past this state.
 *  - [AWAITING_DECRYPT] — the ciphertext has landed under the non-exposed
 *    `export_cipher/` dir; the decrypt + plaintext write is pending. This is the
 *    resumable state: if the ~30s background-relaunch CPU budget runs out before
 *    the decrypt finishes, the row stays here and the next foreground launch
 *    finishes it (the foreground resume scan).
 *  - [DONE] — plaintext fully written to `Documents/Downloads/`; the row is kept
 *    briefly for the completion notification then may be pruned. NEVER set until
 *    the plaintext is fully on disk.
 *  - [FAILED] — terminal failure (decrypt integrity, write error, or a
 *    non-recoverable transfer error). [errorReason] carries the code.
 */
enum class ExportJobState {
    AWAITING_BYTES,
    AWAITING_DECRYPT,
    DONE,
    FAILED,
}
