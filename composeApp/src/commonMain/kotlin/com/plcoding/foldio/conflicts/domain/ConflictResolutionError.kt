package com.plcoding.foldio.conflicts.domain

import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.Error

/**
 * Feature-local error type for conflict-resolution API failures (W5').
 * Implements [DataError] so `Result<_, DataError>` contracts across the
 * repository boundary still hold — but kept in the feature's domain so
 * `core` doesn't have to know about KEEP_BOTH_TOKEN_INVALID / version-mismatch
 * subtypes (per [[feedback_error_layer_boundaries]]).
 *
 * UiText mapping for these variants lives in the presentation layer (the
 * VM at the call site dispatches `is ConflictResolutionError -> featureMap()
 * else -> coreMap()`).
 */
sealed interface ConflictResolutionError : DataError, Error {

    /**
     * 400 KEEP_BOTH_TOKEN_INVALID from `POST /uploads/initiate` (or the
     * resolve endpoint itself) — the opaque keep-both token is missing,
     * expired, or owned by another user. The token is single-use; a second
     * attempt with the same token returns this error. UI: re-prompt the
     * user to restart the keep-both flow.
     */
    data object KeepBothTokenInvalid : ConflictResolutionError

    /**
     * 404 FILE_NOT_FOUND from any of the three resolve endpoints — the file
     * has been deleted server-side (e.g. another device deleted it after
     * the conflict was raised). For D1 EditEdit this is rare; for D2 the
     * server returns 404 by design and we never call resolve at all
     * (the discard / save-as-new paths are client-side only).
     */
    data object FileNotFound : ConflictResolutionError

    /**
     * 409 FILE_VERSION_CONFLICT — the resolution attempt itself raced with
     * yet another concurrent edit. The server returns a fresh
     * `ConflictDetectedPayload` and the SSE re-fires `..._DETECTED`. UI:
     * keep the dialog open, surface "another device modified this again",
     * let the user re-try.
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
     * Local-only failure (D2 paths): the cached plaintext / pending row
     * needed to discard / save-as-new is missing. Surfaces when the user's
     * cache has been evicted between the conflict-detect synthesis and the
     * resolve attempt. UI: "local change no longer available".
     */
    data object LocalSourceMissing : ConflictResolutionError
}
