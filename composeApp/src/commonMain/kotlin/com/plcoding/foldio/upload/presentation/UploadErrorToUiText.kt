package com.plcoding.foldio.upload.presentation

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
 * Lives in `upload.presentation` (not `core.presentation`): mapping the
 * upload feature's [UploadError] is feature presentation, and a CORE module
 * must not depend on a FEATURE domain type (EXT-002 — Clean-Architecture
 * layering fix).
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
    // Server-authoritative name collision — handled by the name-collision
    // dialog (Replace / Keep both / Skip), never a snackbar. Returning null
    // lets the `?.let { showSnackbar(it) }` call sites short-circuit cleanly.
    is UploadError.DuplicateName -> null

    UploadError.VaultLocked -> UiText.Resource(Res.string.upload_error_vault_locked)
    is UploadError.SourceUnreadable ->
        UiText.Resource(Res.string.upload_error_source_unreadable)
    UploadError.FileTooLarge -> UiText.Resource(Res.string.upload_error_file_too_large)
    UploadError.PayloadOverflow -> UiText.Resource(Res.string.upload_error_payload_overflow)
    // #299 — `is` (now a data class). The snackbar keeps the generic copy;
    // the rich full-vs-reclaimable dialog (later slice) owns the quota UX.
    is UploadError.StorageQuotaExceeded ->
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
    // ADR-025 — file deleted server-side while upload queued. The user is
    // routed to the D2 conflict dialog (Save As New / Discard); the
    // snackbar surfaces the version_conflict copy as a stand-in because
    // "needs user decision" is the same UX shape.
    UploadError.FileNotFound -> UiText.Resource(Res.string.upload_error_version_conflict)
}
