package com.plcoding.foldio.upload.data

import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.filemanagement.domain.FileType
import com.plcoding.foldio.filemanagement.domain.Item
import com.plcoding.foldio.upload.data.dto.ActiveUploadDto
import com.plcoding.foldio.upload.data.dto.CompleteUploadDto
import com.plcoding.foldio.upload.domain.ActiveUpload
import com.plcoding.foldio.upload.domain.UploadError
import kotlin.time.Clock
import kotlin.time.Instant

/**
 * Maps a successful `/uploads/complete` response into the
 * [com.plcoding.foldio.filemanagement.domain.Item] domain model used by the
 * rest of the app. Uploaded files are always `REGULAR`.
 *
 * `createdAt` / `updatedAt` are optional on the wire — the backend currently
 * does not echo them on the complete response. The injected [clock] supplies
 * the fallback so tests can pin the synthesized timestamp; production calls
 * with `Clock.System` (the default). The Wave-3 SSE `ITEM_CREATED` will
 * overwrite the timestamps on next sync.
 */
internal fun CompleteUploadDto.toDomain(clock: Clock = Clock.System): Item {
    val now = clock.now()
    return Item(
        id = fileId,
        name = fileName,
        type = FileType.REGULAR,
        parentId = parentId,
        mimeType = mimeType,
        sizeBytes = sizeBytes,
        currentVersionId = currentVersionId,
        createdAt = createdAt?.let { runCatching { Instant.parse(it) }.getOrNull() } ?: now,
        updatedAt = updatedAt?.let { runCatching { Instant.parse(it) }.getOrNull() } ?: now,
    )
}

/**
 * Maps the typed upload error sub-codes parsed from response bodies (and the
 * core transport `DataError.Remote`) onto the public [UploadError] surface.
 */
internal fun DataError.toUploadError(): UploadError = when (this) {
    is UploadErrorCode.VersionConflict -> UploadError.VersionConflict(currentVersionId)
    UploadErrorCode.ChecksumMismatch -> UploadError.ChecksumMismatch
    UploadErrorCode.KeepBothTokenInvalid -> UploadError.KeepBothTokenInvalid
    is UploadErrorCode.DuplicateName -> UploadError.DuplicateName(
        existingFileId = existingFileId,
        existingName = existingName,
        currentVersionId = currentVersionId,
        sizeBytes = sizeBytes,
    )
    UploadErrorCode.FileTooLarge -> UploadError.FileTooLarge
    // #299 — forward the parsed quota breakdown through unchanged.
    is UploadErrorCode.StorageQuotaExceeded -> UploadError.StorageQuotaExceeded(details)
    UploadErrorCode.ChunkChecksumMismatch -> UploadError.FatalUploadProtocol
    UploadErrorCode.InvalidChunkSize -> UploadError.FatalUploadProtocol
    UploadErrorCode.WrongChunkIndex -> UploadError.FatalUploadProtocol
    UploadErrorCode.SessionAlreadyCompleted -> UploadError.FatalUploadProtocol
    UploadErrorCode.SessionExpired -> UploadError.SessionExpired
    UploadErrorCode.InvalidCompleteRequest -> UploadError.FatalUploadProtocol
    is DataError.Remote -> UploadError.Network(this)
    is UploadError -> this // pass-through for already-mapped values
    else -> UploadError.Network(DataError.Remote.UNKNOWN)
}

/**
 * W5a (ADR-017) — stable string code for persisting an [UploadError] into
 * `pending_uploads.lastErrorCode`, so a Failed row that survives process death
 * can be mapped back to a user-facing message after a restart (the in-memory
 * [UploadError] instance is long gone).
 *
 * These names are a **persistence contract**: they are written to disk and
 * read back across app upgrades, so DO NOT rename an existing code — only add
 * new ones. The reverse mapping (code → message) lives in
 * `uploadErrorCodeToUiText` in the presentation layer.
 *
 * [UploadError.Network] collapses to the underlying `DataError.Remote` name so
 * NO_INTERNET stays distinguishable from a generic transport failure on
 * restore (the only Network distinction the UI renders). `PickerCancelled` is
 * intentionally not persisted (a cancelled pick never opens a session, so it
 * can't reach the durable table) but is given a code for totality.
 */
fun UploadError.toErrorCode(): String = when (this) {
    UploadError.VaultLocked -> "VAULT_LOCKED"
    is UploadError.VersionConflict -> "VERSION_CONFLICT"
    UploadError.ChecksumMismatch -> "CHECKSUM_MISMATCH"
    UploadError.KeepBothTokenInvalid -> "KEEP_BOTH_TOKEN_INVALID"
    // Totality only — a FILE_DUPLICATE_NAME 409 fires at `/initiate` before any
    // `pending_uploads` row is persisted, so this never reaches the durable table.
    is UploadError.DuplicateName -> "DUPLICATE_NAME"
    UploadError.FileTooLarge -> "FILE_TOO_LARGE"
    // REG-002: persistence contract — the durable string must NOT change even
    // though the variant gained a `details` payload (ADR-017). `is` because
    // it is now a data class.
    is UploadError.StorageQuotaExceeded -> "STORAGE_QUOTA_EXCEEDED"
    UploadError.FatalUploadProtocol -> "FATAL_PROTOCOL"
    UploadError.SessionExpired -> "SESSION_EXPIRED"
    is UploadError.ChunkRetryExhausted -> "CHUNK_RETRY_EXHAUSTED"
    UploadError.PayloadOverflow -> "PAYLOAD_OVERFLOW"
    is UploadError.SourceUnreadable -> "SOURCE_UNREADABLE"
    UploadError.PickerCancelled -> "PICKER_CANCELLED"
    is UploadError.Network -> "NETWORK_${cause.name}"
    // ADR-025 — recoverable initiate-404 (file deleted server-side). The row
    // stays in `pending_uploads` with `status = AWAITING_CONFLICT_RESOLUTION`
    // so the durable Sync feed can surface it.
    UploadError.FileNotFound -> "FILE_NOT_FOUND"
}

/**
 * #299 — maps a `GET /uploads` row DTO onto the [ActiveUpload] domain model.
 * Field-for-field; no DTO type leaks past the repository boundary.
 */
internal fun ActiveUploadDto.toDomain(): ActiveUpload = ActiveUpload(
    uploadId = uploadId,
    fileName = fileName,
    deviceName = deviceName,
    plaintextSize = plaintextSize,
    reservedBytes = reservedBytes,
    status = status,
    parentId = parentId,
    lastSuccessfulChunk = lastSuccessfulChunk,
    totalChunks = totalChunks,
    createdAt = createdAt,
    expiresAt = expiresAt,
)
