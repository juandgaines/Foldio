package com.plcoding.foldio.conflicts.domain

import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.Error

/**
 * Feature-local error type for conflict-resolution failures (W5' / ADR-025).
 *
 * ADR-025 simplified the resolution surface to three client-local paths:
 *
 *  - **Keep Mine** — re-upload preserved temp via `/uploads/initiate` with
 *    `overwrite=true`.
 *  - **Save As New** — re-upload preserved temp via `/uploads/initiate` with
 *    a renamed display name + no `baseVersionId`.
 *  - **Discard / Use Server** — purely local cleanup; no server call.
 *
 * Since there are no dedicated resolve endpoints, the
 * `KEEP_BOTH_TOKEN_INVALID` variant has been deleted — it could only ever
 * surface from the phantom `/resolve/keep-both` endpoint that the backend
 * never exposed. The remaining variants come either from local-side
 * failure (LocalSourceMissing) or from the `/uploads/initiate` re-upload
 * path (FileNotFound / Network / Unknown), mapped from the upload layer's
 * [com.plcoding.foldio.upload.domain.UploadError].
 *
 * Implements [DataError] so `Result<_, DataError>` contracts across the
 * repository boundary still hold — but kept in the feature's domain so
 * `core` doesn't have to know about the conflict-specific subtypes (per
 * [[feedback_error_layer_boundaries]]).
 *
 * UiText mapping for these variants lives in the presentation layer (the
 * VM at the call site dispatches `is ConflictResolutionError -> featureMap()
 * else -> coreMap()`).
 */
sealed interface ConflictResolutionError : DataError, Error {

    /**
     * 404 from `/uploads/initiate` (or the local upload path's
     * [com.plcoding.foldio.upload.domain.UploadError.FileNotFound]) — the
     * file has been deleted server-side. D1 callers retrying Keep Mine
     * after a parallel-device deletion hit this; D2's `saveAsNew` does
     * not — that path always uploads as a brand-new file regardless of
     * the original file's server-side state.
     */
    data object FileNotFound : ConflictResolutionError

    /**
     * 409 FILE_VERSION_CONFLICT — the resolution attempt itself raced with
     * yet another concurrent edit. UI: keep the dialog open, surface
     * "another device modified this again", let the user re-try.
     */
    data object VersionMismatch : ConflictResolutionError

    /**
     * Network / transport failure — DNS, socket, TLS, 5xx. UI: retryable
     * snackbar.
     */
    data object Network : ConflictResolutionError

    /**
     * Catch-all for unmapped error codes. [message] is best-effort context
     * for logging; the UI shows the generic copy.
     */
    data class Unknown(val message: String?) : ConflictResolutionError

    /**
     * Local-only failure: the preserved temp ciphertext, pending row, or
     * master key needed to discard / save-as-new / keep-mine is missing.
     * Surfaces when the user's cache has been evicted between the
     * conflict-detect synthesis and the resolve attempt, or when the vault
     * is locked at resolution time. UI: "local change no longer available".
     */
    data object LocalSourceMissing : ConflictResolutionError
}
