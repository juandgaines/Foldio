package com.plcoding.foldio.upload.domain

/**
 * [SourceFile] decorator that overrides only [displayName], delegating every
 * byte-level operation to [delegate]. Used by the name-collision "Keep both"
 * action to upload the picked file under a fresh, non-colliding name
 * (e.g. `report (1).pdf`) without re-opening the platform handle — the new
 * name flows straight onto `/uploads/initiate` via
 * `UploadRepositoryImpl` (`fileName = source.displayName`).
 *
 * The name is metadata only; it does NOT affect chunk encryption (AAD/nonce are
 * sealed against the fileId, not the name), so wrapping is safe.
 */
class RenamedSourceFile(
    private val delegate: SourceFile,
    override val displayName: String,
) : SourceFile {

    override val mimeType: String get() = delegate.mimeType

    override val length: Long get() = delegate.length

    override suspend fun readChunk(offset: Long, length: Int): ByteArray =
        delegate.readChunk(offset, length)

    override fun close() = delegate.close()
}
