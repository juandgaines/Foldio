package com.plcoding.foldio.core.presentation

import com.plcoding.foldio.core.presentation.util.UiText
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
 * W5a (ADR-017) — maps a persisted `pending_uploads.lastErrorCode` string
 * (produced by `UploadError.toErrorCode()`) back to a [UiText] for the durable
 * Sync feed's Failed rows. A restored Failed row only has the persisted code,
 * not the original `UploadError` instance, so this is the reverse path.
 *
 * This is the STRING→UiText reverse mapper and is layer-neutral (it depends on
 * neither `upload.domain.UploadError` nor `core.domain.util.DataError`), so it
 * stays in `core.presentation`. The forward `UploadError.toUploadUiText()`
 * mapper lives in `upload.presentation` (EXT-002 — a core module must not
 * depend on a feature domain type).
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
