package com.plcoding.foldio.upload.data.dto

import com.plcoding.foldio.core.domain.crypto.ChunkCipher
import kotlinx.serialization.Serializable

/**
 * Body of `POST /uploads/initiate` per `docs/backend-api/04-upload-flow.md`.
 *
 * Wire-format invariants (AC-R5-1-017..021):
 *
 * - [fileSize] is the **encrypted-envelope** byte count = `plaintextSize + chunkCount * 28`.
 * - [expectedCiphertextSha256] is raw 64-lowercase-hex (no `sha256:` prefix).
 * - [checksum] is `sha256:` + the same 64-hex value as [expectedCiphertextSha256].
 * - [chunkSize] must equal the server constant `foldio.upload.chunk-size-bytes`
 *   (`5_242_880` — surface as [ChunkCipher.CHUNK_SIZE_BYTES]).
 * - [chunkCount] = `ceil(plaintextSize / chunkSize)`.
 */
@Serializable
internal data class InitiateUploadRequest(
    // ZK §10: the client OWNS the file/version identity. The nonce + AAD of every
    // chunk are sealed with HKDF(masterKey, fileId‖versionId‖chunkIndex), derived
    // BEFORE initiate (the encrypt pass produces the ciphertext SHA initiate needs).
    // So these client-generated UUIDs MUST be the canonical ids the server adopts —
    // if the server minted its own, decrypt-on-access could never reproduce the
    // nonce/AAD (every chunk fails INTEGRITY). The server uses these verbatim as the
    // contentItem id (new file) / version id (every version). See the backend prompt
    // `docs/backend-changes/initiate-adopt-client-ids.md`.
    val fileId: String,
    val versionId: String,
    val fileName: String,
    val fileSize: Long,
    val mimeType: String,
    val parentId: String?,
    val checksum: String,
    val plaintextSize: Long,
    val chunkSize: Int,
    val chunkCount: Int,
    val expectedCiphertextSha256: String,
    val baseVersionId: String? = null,
    val keepBothToken: String? = null,
) {
    companion object {
        /**
         * Builds the request body from the canonical inputs. Encapsulates the
         * derived-fields math so callers cannot drift `fileSize` /
         * `chunkCount` / `checksum` out of agreement with each other.
         */
        fun build(
            fileId: String,
            versionId: String,
            fileName: String,
            plaintextSize: Long,
            mimeType: String,
            parentId: String?,
            chunkSize: Int,
            ciphertextSha256: String,
            baseVersionId: String? = null,
            keepBothToken: String? = null,
        ): InitiateUploadRequest {
            require(plaintextSize >= 1) { "plaintextSize must be >= 1, was $plaintextSize" }
            require(chunkSize == ChunkCipher.CHUNK_SIZE_BYTES) {
                "chunkSize must equal server constant ${ChunkCipher.CHUNK_SIZE_BYTES}, was $chunkSize"
            }
            require(ciphertextSha256.length == 64) {
                "ciphertextSha256 must be 64 hex chars, was ${ciphertextSha256.length}"
            }
            require(ciphertextSha256.all { it in '0'..'9' || it in 'a'..'f' }) {
                "ciphertextSha256 must be lowercase hex"
            }
            val chunkCount = ((plaintextSize + chunkSize - 1) / chunkSize).toInt()
            val encryptedSize = plaintextSize + chunkCount.toLong() * ChunkCipher.OVERHEAD_BYTES
            return InitiateUploadRequest(
                fileId = fileId,
                versionId = versionId,
                fileName = fileName,
                fileSize = encryptedSize,
                mimeType = mimeType,
                parentId = parentId,
                checksum = "sha256:$ciphertextSha256",
                plaintextSize = plaintextSize,
                chunkSize = chunkSize,
                chunkCount = chunkCount,
                expectedCiphertextSha256 = ciphertextSha256,
                baseVersionId = baseVersionId,
                keepBothToken = keepBothToken,
            )
        }
    }
}
