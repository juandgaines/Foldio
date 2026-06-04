package com.plcoding.foldio.upload.domain

import com.plcoding.foldio.core.domain.crypto.MasterKey

/**
 * ADR-025 — cross-feature contract for recovering the plaintext bytes of
 * a preserved `pending_uploads.temporaryCipherFilePath` blob.
 *
 * Consumed by `conflicts.data.ConflictRepositoryImpl` (Keep Mine + Save As
 * New paths) to decrypt the temp blob before re-uploading it through
 * `/uploads/initiate` (with `overwrite=true` for Keep Mine, with a renamed
 * `fileName` + `baseVersionId = null` for Save As New).
 *
 * The interface stays in the upload domain so the data-layer
 * implementation can hold concrete dependencies (TempCipherStore,
 * ChunkCipher, dispatcher provider) without leaking them across feature
 * boundaries.
 */
interface PreservedTempDecoder {

    /**
     * Reverses the chunk wire format recorded on [row] back to plaintext.
     *
     * Returns:
     *  - the decrypted plaintext bytes on success, OR
     *  - `null` when the temp blob is missing / corrupt, the master key
     *    is wrong, or any chunk's AEAD tag fails validation. The caller
     *    maps `null` to a `LocalSourceMissing`-style outcome.
     *
     * V1 is in-memory (bounded by the original plaintext size and the
     * 1 GB server cap). Streaming variant is tracked as a follow-up.
     */
    suspend fun decryptPreservedTemp(
        row: PendingUpload,
        masterKey: MasterKey,
    ): ByteArray?
}
