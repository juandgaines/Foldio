package com.plcoding.foldio.upload.data.dto

import com.plcoding.foldio.core.domain.crypto.ChunkCipher
import kotlinx.serialization.Serializable

/**
 * Body of `POST /uploads/initiate` per `docs/backend-api/04-upload-flow.md`.
 *
 * Wire-format invariants:
 *
 * - [fileSize] is the **encrypted-envelope** byte count = `plaintextSize + chunkCount * 28`.
 * - [expectedCiphertextSha256] is raw 64-lowercase-hex (no `sha256:` prefix).
 * - [checksum] is `sha256:` + the same 64-hex value as [expectedCiphertextSha256].
 * - [chunkSize] must equal the server constant `foldio.upload.chunk-size-bytes`
 *   (`5_242_880` — surface as [ChunkCipher.CHUNK_SIZE_BYTES]).
 * - [chunkCount] = `ceil(plaintextSize / chunkSize)`.
 * - [wrappedDek] is the base64-encoded per-version DEK envelope (ADR-023):
 *   `base64(nonce(12) ‖ AES-256-GCM(masterKey, dek)(32) ‖ tag(16))` — exactly
 *   60 raw bytes. The server stores it on the new version row verbatim; the
 *   wrap is AAD-free so the server-side ciphertext byte-copy (restore + copy)
 *   produces a decryptable new row.
 */
@Serializable
internal data class InitiateUploadRequest(
    // ADR-023: the client OWNS the file/version identity AND the per-version
    // DEK. A fresh random 32-byte DEK is generated per upload, wrapped under
    // the masterKey, and sent as `wrappedDek` below. Chunks are then encrypted
    // under the DEK; per-chunk AAD authenticates chunk position only
    // (chunkIndex, chunkCount, isLastChunk). The masterKey acts as a KEK for
    // the DEK envelope — it never seals chunks directly.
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
    val wrappedDek: String,
    val baseVersionId: String? = null,
    val keepBothToken: String? = null,
    /**
     * ADR-025 — when `true`, the server skips OCC and advances
     * `currentVersionId` unconditionally on `/uploads/complete`. Used by
     * Keep Mine conflict resolution to promote the client's edits over the
     * server's current version without an OCC round-trip. The field is
     * omitted on the wire when `null` (server treats `null` and `false`
     * identically — see `docs/backend-api/04-upload-flow.md:101`).
     */
    val overwrite: Boolean? = null,
    /**
     * #299 — friendly device label (same value sent on `/complete`). The
     * server stores it on the `upload_sessions` row so `GET /uploads` can
     * attribute reserved quota per device in the quota-recovery flow. Omitted
     * on the wire when `null` (`encodeDefaults = false`). Sourced from
     * `DeviceInfoProvider`, never a user-editable field (SEC-Q002).
     */
    val deviceName: String? = null,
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
            wrappedDek: String,
            baseVersionId: String? = null,
            keepBothToken: String? = null,
            overwrite: Boolean? = null,
            deviceName: String? = null,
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
            require(wrappedDek.isNotBlank()) { "wrappedDek must not be blank" }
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
                wrappedDek = wrappedDek,
                baseVersionId = baseVersionId,
                keepBothToken = keepBothToken,
                // Null-when-false so the field is elided on the wire for the
                // common case (`encodeDefaults = false` on the shared Ktor
                // Json plugin). Only Keep Mine resolution sets `true`.
                overwrite = overwrite.takeIf { it == true },
                deviceName = deviceName,
            )
        }
    }
}
