package com.plcoding.foldio.upload.data

import com.plcoding.foldio.upload.data.database.PendingUploadDao
import com.plcoding.foldio.upload.data.database.PendingUploadEntity
import com.plcoding.foldio.upload.domain.PendingUpload
import com.plcoding.foldio.upload.domain.PendingUploadQuery

/**
 * Thin adapter binding the upload data-layer DAO to the published domain
 * [PendingUploadQuery] contract. The only mapper between
 * [PendingUploadEntity] and [PendingUpload] lives here so cross-feature
 * consumers (conflicts, sync) never touch Room types.
 */
internal class PendingUploadQueryImpl(
    private val dao: PendingUploadDao,
) : PendingUploadQuery {

    override suspend fun findByFileId(fileId: String): PendingUpload? =
        dao.findByFileId(fileId)?.toDomain()

    override suspend fun findAllWithBaseVersionId(): List<PendingUpload> =
        dao.findAllWithBaseVersionId().map { it.toDomain() }
}

private fun PendingUploadEntity.toDomain(): PendingUpload = PendingUpload(
    uploadId = uploadId,
    fileId = fileId,
    baseVersionId = baseVersionId,
    parentId = parentId,
    displayName = displayName,
    mimeType = mimeType,
    plaintextSize = plaintextSize,
    wrappedDek = wrappedDek,
    temporaryCipherFilePath = temporaryCipherFilePath,
    chunkSize = chunkSize,
    chunkCount = chunkCount,
)
