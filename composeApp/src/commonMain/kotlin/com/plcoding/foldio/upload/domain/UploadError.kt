package com.plcoding.foldio.upload.domain

import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.Error

/**
 * Feature-local error hierarchy for the encrypted upload pipeline (R5.1).
 *
 * Kept separate from `FileManagementError` per the R5.1 delta regression
 * register: re-using `FileManagementError.VersionConflict` here would couple
 * file-CRUD error handling to upload error handling, and the UI mappings for
 * "rename collision" vs "upload-time version conflict" diverge meaningfully
 * (the former offers `Rename`, the latter offers `KeepBoth` / `Discard`).
 *
 * Implements [DataError] so repository signatures returning `Result<_, DataError>`
 * compose with existing data-layer extensions (`safeCall`, `map`, etc.) without
 * type widening at every call site.
 */
sealed interface UploadError : DataError, Error {

    /**
     * `MasterKeyVault.get()` returned null at the start of the upload
     * coroutine. The pipeline does not attempt encryption with a null key
     * (AC-R5-1-037); the caller is expected to route the user to biometric
     * unlock / password re-entry before retrying.
     *
     * **Background-upload plan (R5.2):** the Worker MUST be able to load
     * the master key without re-prompting biometric — re-asking the user
     * mid-upload (especially after process death while the device is in
     * the user's pocket) is the wrong UX. R5.2 will extend [MasterKeyVault]
     * with a Worker-accessible secure-storage slot:
     *
     * - **Android:** Keystore-backed key with `setUserAuthenticationRequired(false)`
     *   (any in-process consumer can read it; the device-lock screen still
     *   gates whether the Worker runs at all).
     * - **iOS:** Keychain item with `kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly`
     *   (same property — first device unlock after boot is the gate).
     *
     * The foreground biometric unlock at login writes the unwrapped master
     * key to that slot; the Worker reads it on background invocations.
     * R5.1 stops at `VaultLocked` — it does not silently reschedule and
     * does not auto-prompt biometric. The Worker-secure-storage write +
     * read path lands in R5.2 alongside the actual Worker integration.
     */
    data object VaultLocked : UploadError

    /**
     * `409 FILE_VERSION_CONFLICT` returned by `/uploads/initiate` or
     * `/uploads/complete`. [currentVersionId] is the server's authoritative
     * head; the UI surfaces a conflict resolution flow (R5.3) with this id.
     */
    data class VersionConflict(val currentVersionId: String) : UploadError

    /**
     * `400 CIPHERTEXT_CHECKSUM_MISMATCH` from `/uploads/complete`. Fatal,
     * non-retryable per AC-R5-1-033 — the assembled-ciphertext digest the
     * client declared at initiate did not match what the server reassembled.
     * Indicates a client-side bug or storage corruption mid-upload.
     */
    data object ChecksumMismatch : UploadError

    /**
     * `400 KEEP_BOTH_TOKEN_INVALID` from `/uploads/initiate`. Stub for the
     * R5.3 KEEP_BOTH consumer (AC-R5-1-034).
     */
    data object KeepBothTokenInvalid : UploadError

    /**
     * `409 FILE_DUPLICATE_NAME` from `/uploads/initiate` for a NEW-file upload
     * whose name already exists in the target folder. Server-authoritative
     * name-collision detection — the presentation layer surfaces the
     * name-collision dialog (Replace / Keep both / Skip) instead of a snackbar
     * (`toUploadUiText()` returns `null` for this variant).
     *
     * [currentVersionId] is the existing file's head version; **Replace
     * forwards it as `baseVersionId`**, which is mandatory at `/complete` for an
     * existing-file upload (omitting it yields `400 INVALID_COMPLETE_REQUEST`).
     * [existingName] / [sizeBytes] populate the dialog's file-preview row; both
     * are best-effort (`null` on a partial server body).
     */
    data class DuplicateName(
        val existingFileId: String,
        val existingName: String?,
        val currentVersionId: String?,
        val sizeBytes: Long?,
    ) : UploadError

    /**
     * `400 FILE_TOO_LARGE` from `/uploads/initiate` — the encrypted-envelope
     * size exceeded the 1 GB limit.
     */
    data object FileTooLarge : UploadError

    /**
     * `409 STORAGE_QUOTA_EXCEEDED` from `/uploads/initiate`. [details] carries
     * the parsed quota breakdown (#299) so the recovery dialog can branch
     * full-vs-reclaimable; `null` when the server omitted or sent a malformed
     * `details` object (older server / partial body) — the dialog then shows a
     * generic out-of-space message.
     */
    data class StorageQuotaExceeded(val details: QuotaDetails? = null) : UploadError

    /**
     * `400 INVALID_CHUNK_SIZE` or `409 WRONG_CHUNK_INDEX` from chunk PUT.
     * Treated as fatal (not retried) per AC-R5-1-030 / AC-R5-1-031 because
     * either indicates a client-side logic bug.
     */
    data object FatalUploadProtocol : UploadError

    /**
     * `410 UPLOAD_SESSION_EXPIRED`. The pipeline must initiate a new session
     * per AC-R5-1-028.
     */
    data object SessionExpired : UploadError

    /**
     * The pipeline exhausted its retry budget for one chunk (e.g. repeated
     * `400 CHUNK_CHECKSUM_MISMATCH` per AC-R5-1-029, or repeated transport
     * failures).
     */
    data class ChunkRetryExhausted(val chunkIndex: Int) : UploadError

    /**
     * Pre-upload validation: the encrypted file would exceed the 1 GB
     * server limit so the client never opens a session.
     */
    data object PayloadOverflow : UploadError

    /**
     * The picked source could not be opened or read — e.g.
     * `ContentResolver.openInputStream(uri)` threw, `NSFileManager` failed
     * the read, the file was deleted between pick and open, or the source
     * was truncated mid-stream (R5.2a AC-R5-2a-021). The optional [cause]
     * preserves the underlying exception for diagnostics; the UI maps this
     * variant to a stable user-facing string and does not surface [cause]
     * or [detail] to the user.
     */
    data class SourceUnreadable(
        val cause: Throwable? = null,
        val detail: String? = null,
    ) : UploadError

    /**
     * The user dismissed the OS file picker before selecting a file —
     * `RESULT_CANCELED` on Android, `documentPickerWasCancelled` on iOS
     * (R5.2a AC-R5-2a-020). Modeled as an error variant for type
     * completeness of the upload-failure surface, but the presentation
     * layer MUST treat this as a neutral user action and suppress any
     * snackbar / error UI: `UploadError.toUploadUiText()` returns `null`
     * for this case so callers can `?.let { showSnackbar(it) }` without
     * special-casing.
     */
    data object PickerCancelled : UploadError

    /**
     * Any underlying `DataError.Remote` (network, 5xx, serialization, etc.)
     * that doesn't have a dedicated upload-layer mapping. Wrapping it here
     * lets the ViewModel pattern-match on the upload's failure surface
     * without re-importing the core `DataError.Remote` enum at the UI layer.
     */
    data class Network(val cause: DataError.Remote) : UploadError

    /**
     * 404 NOT_FOUND from `/uploads/initiate` against an UPDATE upload
     * (`baseVersionId != null`): the file the client is trying to add a
     * new version to has been deleted server-side while the upload was
     * queued. Recoverable per ADR-025 — the temp ciphertext is preserved
     * and the user is given Save As New / Discard via the D2 conflict
     * dialog. Distinct from [Network] so the repository's recoverable-error
     * branch can pattern-match cleanly without re-deriving the meaning of
     * a bare 404.
     */
    data object FileNotFound : UploadError
}
