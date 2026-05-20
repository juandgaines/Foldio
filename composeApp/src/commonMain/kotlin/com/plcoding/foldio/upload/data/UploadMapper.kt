package com.plcoding.foldio.upload.data

import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.filemanagement.domain.FileType
import com.plcoding.foldio.filemanagement.domain.Item
import com.plcoding.foldio.upload.data.dto.CompleteUploadDto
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
    UploadErrorCode.FileTooLarge -> UploadError.FileTooLarge
    UploadErrorCode.StorageQuotaExceeded -> UploadError.StorageQuotaExceeded
    UploadErrorCode.ChunkChecksumMismatch -> UploadError.FatalUploadProtocol
    UploadErrorCode.InvalidChunkSize -> UploadError.FatalUploadProtocol
    UploadErrorCode.WrongChunkIndex -> UploadError.FatalUploadProtocol
    UploadErrorCode.SessionAlreadyCompleted -> UploadError.FatalUploadProtocol
    UploadErrorCode.SessionExpired -> UploadError.SessionExpired
    is DataError.Remote -> UploadError.Network(this)
    is UploadError -> this // pass-through for already-mapped values
    else -> UploadError.Network(DataError.Remote.UNKNOWN)
}
