package com.plcoding.foldio.core.presentation

import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.presentation.util.UiText
import com.plcoding.foldio.upload.domain.UploadError
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.upload_error_checksum_mismatch
import foldio.composeapp.generated.resources.upload_error_chunk_retry_exhausted
import foldio.composeapp.generated.resources.upload_error_fatal_protocol
import foldio.composeapp.generated.resources.upload_error_file_too_large
import foldio.composeapp.generated.resources.upload_error_keep_both_token_invalid
import foldio.composeapp.generated.resources.upload_error_network_generic
import foldio.composeapp.generated.resources.upload_error_network_no_internet
import foldio.composeapp.generated.resources.upload_error_payload_overflow
import foldio.composeapp.generated.resources.upload_error_session_expired
import foldio.composeapp.generated.resources.upload_error_source_unreadable
import foldio.composeapp.generated.resources.upload_error_storage_quota_exceeded
import foldio.composeapp.generated.resources.upload_error_vault_locked
import foldio.composeapp.generated.resources.upload_error_version_conflict

/**
 * Feature-specific [UploadError] → [UiText] mapper for R5.2a (and beyond).
 *
 * Every named [UploadError] variant that can surface during the foreground
 * upload path is mapped to a dedicated string resource (AC-R5-2a-025) — no
 * variant is silently swallowed by a generic `error_unknown` fallback.
 *
 * [UploadError.PickerCancelled] returns `null` because cancelling the OS
 * file picker is a neutral user action and the presentation layer MUST
 * suppress any snackbar for it (AC-R5-2a-020). Call sites should use
 * `error.toUploadUiText()?.let { showSnackbar(it) }` so the null short-
 * circuit is explicit at the use site.
 */
fun UploadError.toUploadUiText(): UiText? = when (this) {
    UploadError.PickerCancelled -> null

    UploadError.VaultLocked -> UiText.Resource(Res.string.upload_error_vault_locked)
    is UploadError.SourceUnreadable ->
        UiText.Resource(Res.string.upload_error_source_unreadable)
    UploadError.FileTooLarge -> UiText.Resource(Res.string.upload_error_file_too_large)
    UploadError.PayloadOverflow -> UiText.Resource(Res.string.upload_error_payload_overflow)
    UploadError.StorageQuotaExceeded ->
        UiText.Resource(Res.string.upload_error_storage_quota_exceeded)
    is UploadError.VersionConflict ->
        UiText.Resource(Res.string.upload_error_version_conflict)
    UploadError.ChecksumMismatch ->
        UiText.Resource(Res.string.upload_error_checksum_mismatch)
    UploadError.KeepBothTokenInvalid ->
        UiText.Resource(Res.string.upload_error_keep_both_token_invalid)
    UploadError.FatalUploadProtocol ->
        UiText.Resource(Res.string.upload_error_fatal_protocol)
    UploadError.SessionExpired ->
        UiText.Resource(Res.string.upload_error_session_expired)
    is UploadError.ChunkRetryExhausted ->
        UiText.Resource(Res.string.upload_error_chunk_retry_exhausted)
    is UploadError.Network -> when (cause) {
        DataError.Remote.NO_INTERNET ->
            UiText.Resource(Res.string.upload_error_network_no_internet)
        else -> UiText.Resource(Res.string.upload_error_network_generic)
    }
}

/**
 * W5a (ADR-017) — maps a persisted `pending_uploads.lastErrorCode` string
 * (produced by `UploadError.toErrorCode()`) back to a [UiText] for the durable
 * Sync feed's Failed rows. A restored Failed row only has the persisted code,
 * not the original [UploadError] instance, so this is the reverse path.
 *
 * Returns the generic upload-failed copy when [code] is `null` (Worker died
 * before persisting a reason) or unrecognized (a newer build wrote a code this
 * build doesn't know). Codes are matched as a persistence contract — keep in
 * lockstep with `UploadError.toErrorCode()`.
 */
fun uploadErrorCodeToUiText(code: String?): UiText = when (code) {
    "VAULT_LOCKED" -> UiText.Resource(Res.string.upload_error_vault_locked)
    "VERSION_CONFLICT" -> UiText.Resource(Res.string.upload_error_version_conflict)
    "CHECKSUM_MISMATCH" -> UiText.Resource(Res.string.upload_error_checksum_mismatch)
    "KEEP_BOTH_TOKEN_INVALID" ->
        UiText.Resource(Res.string.upload_error_keep_both_token_invalid)
    "FILE_TOO_LARGE" -> UiText.Resource(Res.string.upload_error_file_too_large)
    "STORAGE_QUOTA_EXCEEDED" ->
        UiText.Resource(Res.string.upload_error_storage_quota_exceeded)
    "FATAL_PROTOCOL" -> UiText.Resource(Res.string.upload_error_fatal_protocol)
    "SESSION_EXPIRED" -> UiText.Resource(Res.string.upload_error_session_expired)
    "CHUNK_RETRY_EXHAUSTED" ->
        UiText.Resource(Res.string.upload_error_chunk_retry_exhausted)
    "PAYLOAD_OVERFLOW" -> UiText.Resource(Res.string.upload_error_payload_overflow)
    "SOURCE_UNREADABLE" -> UiText.Resource(Res.string.upload_error_source_unreadable)
    "NETWORK_NO_INTERNET" ->
        UiText.Resource(Res.string.upload_error_network_no_internet)
    else -> UiText.Resource(Res.string.upload_error_network_generic)
}
