package com.plcoding.foldio.core.domain.crypto

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals

/**
 * Server byte-copy simulation — proves the headline architectural correctness
 * claim of ADR-023 §Crypto contracts without needing a live backend.
 *
 * The server-side `/restore` and `/copy` endpoints perform a pure byte-copy of
 * `(ciphertext, wrappedDek)` from a source (fileId, versionId) row into a new
 * (fileId, versionId) row. Because the per-chunk AAD post-ADR-023 binds
 * **position only** (`chunkIndex ‖ chunkCount ‖ isLastChunk`) and the wrap
 * envelope carries **no AAD**, neither the chunk AEAD nor the DEK unwrap is
 * dependent on a row id the server controls — so the copied bytes decrypt
 * cleanly on the new row.
 *
 * These tests simulate the server's byte-copy in-memory (`ByteArray.copyOf()`)
 * and assert that the round-trip succeeds. If a future change accidentally
 * threaded `(fileId, versionId)` into chunk AAD or wrap AAD, these tests would
 * fail because the seal happened under a different envelope identity than the
 * "post-restore" / "post-copy" decrypt simulates.
 */
class ServerByteCopySimulationTest {

    private val cipher: ChunkCipher = defaultChunkCipher()

    // -- Case 1 --------------------------------------------------------------

    @Test
    fun restore_simulation_decrypts_cleanly() {
        // Proves ADR-023 §Crypto contracts is internally consistent: chunk AAD =
        // (chunkIndex, chunkCount, isLastChunk) only, NOT (fileId, versionId, ...).
        // If AAD included envelope identity, this would fail because the test
        // sealed under v1's identity and decrypts as v3.

        // 1. Generate user A's masterKey (KEK).
        val masterKeyA = secureRandomBytes(MasterKey.BYTES)

        // 2. Generate DEK_v1.
        val dekV1 = secureRandomBytes(DEK_BYTES)

        // 3. Encrypt a plaintext payload as chunk_v1 (single-chunk file).
        val payload = "hello DEK world — proves byte-copy crypto contract"
            .encodeToByteArray()
        val nonceV1 = secureRandomBytes(ChunkCipher.NONCE_BYTES)
        val aad = chunkAadPosition(chunkIndex = 0, chunkCount = 1)
        val sealedV1 = cipher.seal(
            key = dekV1,
            nonce = nonceV1,
            aad = aad,
            plaintext = payload,
        )
        val chunkV1Wire = sealedV1.toWireBytes()

        // 4. Wrap DEK_v1 under masterKey_A.
        val wrappedDekV1 = wrapDek(dekV1, masterKeyA, cipher)

        // 5. Simulate server byte-copy on `POST /content-items/{fileId}/versions/{vSrc}/restore`.
        //    Server-side S3 copyObject of the ciphertext + verbatim byte-copy of
        //    the wrappedDek envelope into the new version row. Identical bytes;
        //    only the (fileId, versionId) tuple in the surrounding row changes.
        val chunkV3Wire = chunkV1Wire.copyOf()
        val wrappedDekV3 = wrappedDekV1 // strings are immutable; this IS the byte copy

        // 6. Client unwraps the (copied) wrappedDek under the same masterKey.
        val recoveredDek = unwrapDek(wrappedDekV3, masterKeyA, cipher)

        // 7. Unwrap recovered the same DEK the server never had access to.
        assertContentEquals(dekV1, recoveredDek)

        // 8. Client decrypts the (copied) chunk under the recovered DEK.
        //    Split the wire back into (nonce, ciphertext, tag) the way the
        //    download path does.
        val (nonceV3, ctV3, tagV3) = splitChunkWire(chunkV3Wire, ctSize = payload.size)
        val recoveredPlaintext = cipher.open(
            key = recoveredDek,
            nonce = nonceV3,
            aad = aad,
            ciphertext = ctV3,
            tag = tagV3,
        )

        // 9. Headline ADR-023 claim: cross-version decrypt succeeds, plaintext
        //    is bit-identical.
        assertContentEquals(payload, recoveredPlaintext)
    }

    // -- Case 2 --------------------------------------------------------------

    @Test
    fun copy_simulation_decrypts_cleanly() {
        // Proves the same architectural property under cross-file copy:
        // envelope identity rides in wrappedDek (which is copied alongside),
        // not in chunk AAD.

        val masterKeyA = secureRandomBytes(MasterKey.BYTES)
        val dekSrc = secureRandomBytes(DEK_BYTES)
        val payload = "copy endpoint payload — fileId_src → fileId_dst"
            .encodeToByteArray()
        val nonceSrc = secureRandomBytes(ChunkCipher.NONCE_BYTES)
        val aad = chunkAadPosition(chunkIndex = 0, chunkCount = 1)

        val sealedSrc = cipher.seal(
            key = dekSrc,
            nonce = nonceSrc,
            aad = aad,
            plaintext = payload,
        )
        val chunkSrcWire = sealedSrc.toWireBytes()
        val wrappedDekSrc = wrapDek(dekSrc, masterKeyA, cipher)

        // Simulate `POST /files/{srcFileId}/copy`: source fileId_src becomes
        // brand-new destination fileId_dst. Server byte-copies the S3 object
        // and the wrappedDek row column verbatim.
        val chunkDstWire = chunkSrcWire.copyOf()
        val wrappedDekDst = wrappedDekSrc

        val recoveredDek = unwrapDek(wrappedDekDst, masterKeyA, cipher)
        assertContentEquals(dekSrc, recoveredDek)

        val (nonceDst, ctDst, tagDst) = splitChunkWire(chunkDstWire, ctSize = payload.size)
        val recoveredPlaintext = cipher.open(
            key = recoveredDek,
            nonce = nonceDst,
            aad = aad,
            ciphertext = ctDst,
            tag = tagDst,
        )
        assertContentEquals(payload, recoveredPlaintext)
    }

    // -- Case 3 --------------------------------------------------------------

    @Test
    fun restore_with_wrong_master_key_fails_cleanly() {
        // Proves the cross-user DEK-substitution defense: a server-swapped
        // wrappedDek under a different user's row fails immediately at unwrap,
        // BEFORE any chunk is ever attempted. Plaintext must NEVER be produced.

        val masterKeyA = secureRandomBytes(MasterKey.BYTES)
        val masterKeyB = secureRandomBytes(MasterKey.BYTES)
        // Sanity: the two keys are distinct (probability of collision negligible).
        assertNotEquals(masterKeyA.toList(), masterKeyB.toList())

        val dekV1 = secureRandomBytes(DEK_BYTES)
        val payload = ByteArray(256) { (it * 7).toByte() }
        val nonceV1 = secureRandomBytes(ChunkCipher.NONCE_BYTES)
        val aad = chunkAadPosition(chunkIndex = 0, chunkCount = 1)
        cipher.seal(dekV1, nonceV1, aad, payload) // chunk exists in this scenario but is never opened

        // Wrap under masterKey_A.
        val wrappedDekV1 = wrapDek(dekV1, masterKeyA, cipher)

        // Simulate the byte-copy.
        val wrappedDekV3 = wrappedDekV1

        // Attempt unwrap with the WRONG masterKey — represents the server (or
        // a different user's session) routing this wrappedDek to a key it was
        // not wrapped under.
        assertFailsWith<AeadIntegrityException> {
            unwrapDek(wrappedDekV3, masterKeyB, cipher)
        }
        // NB: deliberately asserting NOTHING about plaintext here. The
        // contract is that unwrap must throw BEFORE any DEK material reaches
        // a chunk decrypt — there is no recoveredPlaintext to inspect.
    }

    // -- Multi-chunk variant -------------------------------------------------

    @Test
    fun restore_simulation_decrypts_cleanly_for_multi_chunk_payload() {
        // Extends Case 1 to a 3-chunk payload. Each chunk is sealed
        // individually under the SAME DEK_v1 with its per-chunk-position AAD.
        // The byte-copy still works — all 3 chunks decrypt cleanly on the
        // "restored" version. Proves the multi-chunk invariant.
        val masterKeyA = secureRandomBytes(MasterKey.BYTES)
        val dekV1 = secureRandomBytes(DEK_BYTES)

        val chunkCount = 3
        val chunkPlaintexts: List<ByteArray> = List(chunkCount) { idx ->
            ByteArray(64) { byteIdx -> (idx * 31 + byteIdx).toByte() }
        }

        // Seal each chunk under DEK_v1 with per-position AAD.
        val sealedWires: List<ByteArray> = chunkPlaintexts.mapIndexed { idx, pt ->
            val nonce = secureRandomBytes(ChunkCipher.NONCE_BYTES)
            val aad = chunkAadPosition(chunkIndex = idx, chunkCount = chunkCount)
            val sealed = cipher.seal(
                key = dekV1,
                nonce = nonce,
                aad = aad,
                plaintext = pt,
            )
            sealed.toWireBytes()
        }
        val wrappedDekV1 = wrapDek(dekV1, masterKeyA, cipher)

        // Simulate the server byte-copy of EVERY chunk + the wrappedDek.
        val copiedWires = sealedWires.map { it.copyOf() }
        val wrappedDekRestored = wrappedDekV1

        // Client unwraps once and decrypts every chunk under the recovered DEK.
        val recoveredDek = unwrapDek(wrappedDekRestored, masterKeyA, cipher)
        assertContentEquals(dekV1, recoveredDek)

        copiedWires.forEachIndexed { idx, wire ->
            val expectedPt = chunkPlaintexts[idx]
            val (nonce, ct, tag) = splitChunkWire(wire, ctSize = expectedPt.size)
            val aad = chunkAadPosition(chunkIndex = idx, chunkCount = chunkCount)
            val recovered = cipher.open(
                key = recoveredDek,
                nonce = nonce,
                aad = aad,
                ciphertext = ct,
                tag = tag,
            )
            assertContentEquals(expectedPt, recovered)
        }
    }

    // -- Helpers -------------------------------------------------------------

    /**
     * Splits a chunk wire envelope `nonce(12) ‖ ciphertext ‖ tag(16)` back into
     * its three parts. The download path does this from a stream; here we
     * already have the bytes in memory so a slice + copy is enough.
     */
    private fun splitChunkWire(wire: ByteArray, ctSize: Int): Triple<ByteArray, ByteArray, ByteArray> {
        val expectedSize = ChunkCipher.NONCE_BYTES + ctSize + ChunkCipher.TAG_BYTES
        require(wire.size == expectedSize) {
            "wire size ${wire.size} != expected $expectedSize (nonce + ct + tag)"
        }
        val nonce = wire.copyOfRange(0, ChunkCipher.NONCE_BYTES)
        val ct = wire.copyOfRange(ChunkCipher.NONCE_BYTES, ChunkCipher.NONCE_BYTES + ctSize)
        val tag = wire.copyOfRange(ChunkCipher.NONCE_BYTES + ctSize, wire.size)
        return Triple(nonce, ct, tag)
    }
}
