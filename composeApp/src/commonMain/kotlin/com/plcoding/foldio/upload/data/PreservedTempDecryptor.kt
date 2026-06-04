package com.plcoding.foldio.upload.data

import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import com.plcoding.foldio.core.domain.crypto.AeadIntegrityException
import com.plcoding.foldio.core.domain.crypto.ChunkCipher
import com.plcoding.foldio.core.domain.crypto.MasterKey
import com.plcoding.foldio.core.domain.crypto.chunkAadPosition
import com.plcoding.foldio.core.domain.crypto.unwrapDek
import com.plcoding.foldio.upload.domain.PendingUpload
import com.plcoding.foldio.upload.domain.PreservedTempDecoder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * ADR-025 helper — recovers the original plaintext bytes from a preserved
 * `pending_uploads.temporaryCipherFilePath` blob given the row's wrapped
 * DEK and the current master key.
 *
 * The temp blob is written by [UploadRepositoryImpl.encryptAllChunks] in
 * the standard wire format (`[12B nonce][ciphertext][16B tag]` per chunk,
 * concatenated in chunk-index order). This decryptor is the inverse of
 * that pass — it streams chunks back via [TempCipherStore.read], unwraps
 * the DEK once with the supplied master key, AEAD-opens each chunk under
 * the recovered position-AAD, and concatenates plaintext into a single
 * `ByteArray`.
 *
 * Used by the Keep Mine / Save As New paths in
 * [com.plcoding.foldio.conflicts.data.ConflictRepositoryImpl] — neither
 * path can call [com.plcoding.foldio.core.domain.crypto.FileDecryptor]
 * because that decoder assumes a full assembled envelope already in
 * memory (post-download), whereas here the blob lives on disk and we want
 * to stream-read it.
 *
 * ## Memory envelope
 *
 * V1 is in-memory. The returned `ByteArray` is bounded by the original
 * plaintext size (`PendingUploadEntity.plaintextSize`), which itself is
 * bounded by the 1 GB server cap. Streaming decrypt is tracked as a
 * follow-up for >100 MB files (see ADR-025 §Risks).
 *
 * ## Errors
 *
 *  - Wrong master key / tampered wrap → returns `null` (caller maps to
 *    [com.plcoding.foldio.conflicts.domain.ConflictResolutionError.LocalSourceMissing]).
 *  - Wrong chunk count / corrupt blob → returns `null`.
 *  - Read I/O failure → returns `null`.
 *  - [CancellationException] is rethrown per [[feedback_data_layer_patterns]].
 */
internal class PreservedTempDecryptor(
    private val tempCipherStore: TempCipherStore,
    private val chunkCipher: ChunkCipher,
    private val dispatchers: DispatcherProvider,
) : PreservedTempDecoder {

    /**
     * Reverses the chunk wire format of the preserved temp blob recorded
     * on [row], returning the original plaintext bytes. Dispatches to
     * [DispatcherProvider.default] because AEAD-open is CPU-bound.
     *
     * Returns `null` on any decryption / read failure — the caller maps
     * to a `LocalSourceMissing` outcome so the user is offered a re-pick
     * rather than a cryptic stack trace.
     */
    override suspend fun decryptPreservedTemp(
        row: PendingUpload,
        masterKey: MasterKey,
    ): ByteArray? = withContext(dispatchers.default) {
        val masterKeyBytes = masterKey.copyBytes()
        val dek = try {
            unwrapDek(row.wrappedDek, masterKeyBytes, chunkCipher)
        } catch (e: CancellationException) {
            throw e
        } catch (_: AeadIntegrityException) {
            return@withContext null
        } catch (_: IllegalArgumentException) {
            return@withContext null
        } finally {
            masterKeyBytes.fill(0)
        }

        try {
            val chunkSize = row.chunkSize
            val chunkCount = row.chunkCount
            val plaintextSize = row.plaintextSize
            val overhead = ChunkCipher.OVERHEAD_BYTES

            if (plaintextSize <= 0 || chunkCount <= 0) {
                return@withContext null
            }
            val plaintext = ByteArray(plaintextSize.toInt())
            var plainOffset = 0

            for (index in 0 until chunkCount) {
                // Long-running CPU loop — let a screen-leave / vault-clear
                // cancel be observed within a chunk rather than after the
                // entire pass completes.
                currentCoroutineContext().ensureActive()

                val wireOffset = index.toLong() * (chunkSize.toLong() + overhead)
                val plainLen = if (index == chunkCount - 1) {
                    (plaintextSize - index.toLong() * chunkSize).toInt()
                } else {
                    chunkSize
                }
                val wireLen = plainLen + overhead

                val wire = try {
                    tempCipherStore.read(row.temporaryCipherFilePath, wireOffset, wireLen)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    return@withContext null
                }
                if (wire.size != wireLen) return@withContext null

                val nonce = wire.copyOfRange(0, ChunkCipher.NONCE_BYTES)
                val ct = wire.copyOfRange(ChunkCipher.NONCE_BYTES, wireLen - ChunkCipher.TAG_BYTES)
                val tag = wire.copyOfRange(wireLen - ChunkCipher.TAG_BYTES, wireLen)
                val aad = chunkAadPosition(index, chunkCount)

                val chunkPlain = try {
                    chunkCipher.open(dek, nonce, aad, ct, tag)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: AeadIntegrityException) {
                    return@withContext null
                }
                if (chunkPlain.size != plainLen) return@withContext null
                chunkPlain.copyInto(plaintext, plainOffset)
                plainOffset += plainLen
            }
            return@withContext plaintext
        } finally {
            dek.fill(0)
        }
    }
}
