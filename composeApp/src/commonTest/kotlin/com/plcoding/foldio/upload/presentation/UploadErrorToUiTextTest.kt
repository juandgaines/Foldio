package com.plcoding.foldio.upload.presentation

import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.upload.domain.UploadError
import com.plcoding.foldio.upload.test.assertResourceEquals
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
import kotlin.test.Test
import kotlin.test.assertNull

/**
 * Pins the [UploadError] → [com.plcoding.foldio.core.presentation.util.UiText]
 * mapping per AC-R5-2a-025: every named variant has a dedicated, non-empty,
 * non-fallback string resource. [UploadError.PickerCancelled] is the only
 * variant allowed to map to `null` (AC-R5-2a-020).
 *
 * Lives in `upload.presentation` alongside the mapper it covers (EXT-002 — the
 * forward `UploadError.toUploadUiText()` mapper moved out of `core.presentation`
 * so a core module no longer depends on a feature domain type).
 */
class UploadErrorToUiTextTest {

    @Test
    fun `PickerCancelled returns null so the UI suppresses the snackbar`() {
        assertNull(UploadError.PickerCancelled.toUploadUiText())
    }

    @Test
    fun `VaultLocked maps to upload_error_vault_locked`() {
        assertResourceEquals(
            Res.string.upload_error_vault_locked,
            UploadError.VaultLocked.toUploadUiText(),
        )
    }

    @Test
    fun `SourceUnreadable maps to upload_error_source_unreadable`() {
        assertResourceEquals(
            Res.string.upload_error_source_unreadable,
            UploadError.SourceUnreadable().toUploadUiText(),
        )
    }

    @Test
    fun `SourceUnreadable with cause maps to the same resource`() {
        assertResourceEquals(
            Res.string.upload_error_source_unreadable,
            UploadError
                .SourceUnreadable(cause = IllegalStateException("boom"), detail = "diag")
                .toUploadUiText(),
        )
    }

    @Test
    fun `FileTooLarge maps to upload_error_file_too_large`() {
        assertResourceEquals(
            Res.string.upload_error_file_too_large,
            UploadError.FileTooLarge.toUploadUiText(),
        )
    }

    @Test
    fun `PayloadOverflow maps to upload_error_payload_overflow`() {
        assertResourceEquals(
            Res.string.upload_error_payload_overflow,
            UploadError.PayloadOverflow.toUploadUiText(),
        )
    }

    @Test
    fun `StorageQuotaExceeded maps to upload_error_storage_quota_exceeded`() {
        assertResourceEquals(
            Res.string.upload_error_storage_quota_exceeded,
            UploadError.StorageQuotaExceeded(details = null).toUploadUiText(),
        )
    }

    @Test
    fun `VersionConflict maps to upload_error_version_conflict`() {
        assertResourceEquals(
            Res.string.upload_error_version_conflict,
            UploadError.VersionConflict(currentVersionId = "v-1").toUploadUiText(),
        )
    }

    @Test
    fun `ChecksumMismatch maps to upload_error_checksum_mismatch`() {
        assertResourceEquals(
            Res.string.upload_error_checksum_mismatch,
            UploadError.ChecksumMismatch.toUploadUiText(),
        )
    }

    @Test
    fun `KeepBothTokenInvalid maps to upload_error_keep_both_token_invalid`() {
        assertResourceEquals(
            Res.string.upload_error_keep_both_token_invalid,
            UploadError.KeepBothTokenInvalid.toUploadUiText(),
        )
    }

    @Test
    fun `FatalUploadProtocol maps to upload_error_fatal_protocol`() {
        assertResourceEquals(
            Res.string.upload_error_fatal_protocol,
            UploadError.FatalUploadProtocol.toUploadUiText(),
        )
    }

    @Test
    fun `SessionExpired maps to upload_error_session_expired`() {
        assertResourceEquals(
            Res.string.upload_error_session_expired,
            UploadError.SessionExpired.toUploadUiText(),
        )
    }

    @Test
    fun `ChunkRetryExhausted maps to upload_error_chunk_retry_exhausted`() {
        assertResourceEquals(
            Res.string.upload_error_chunk_retry_exhausted,
            UploadError.ChunkRetryExhausted(chunkIndex = 3).toUploadUiText(),
        )
    }

    @Test
    fun `Network NO_INTERNET maps to the offline-specific string`() {
        assertResourceEquals(
            Res.string.upload_error_network_no_internet,
            UploadError.Network(cause = DataError.Remote.NO_INTERNET).toUploadUiText(),
        )
    }

    @Test
    fun `Network SERVER_ERROR maps to the generic upload-network string`() {
        assertResourceEquals(
            Res.string.upload_error_network_generic,
            UploadError.Network(cause = DataError.Remote.SERVER_ERROR).toUploadUiText(),
        )
    }

    @Test
    fun `Network REQUEST_TIMEOUT maps to the generic upload-network string`() {
        assertResourceEquals(
            Res.string.upload_error_network_generic,
            UploadError.Network(cause = DataError.Remote.REQUEST_TIMEOUT).toUploadUiText(),
        )
    }
}
