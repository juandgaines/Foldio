package com.plcoding.foldio.core.domain.crypto

import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/**
 * Per-version DEK envelope helpers (ADR-023 / ZK guide §14).
 *
 * Each upload mints a fresh random 32-byte **Data Encryption Key (DEK)** that
 * encrypts the chunks of that one version. The DEK itself is wrapped under the
 * user's [MasterKey] (which acts as a Key Encryption Key, "KEK") and sent on
 * the wire as a base64 string alongside the chunks. The server stores the
 * wrapped DEK on the version row but never sees plaintext DEK bytes.
 *
 * ## Wire shape (locked, AC-DEK-CRYPTO-001)
 *
 * `wrappedDek = base64( nonce(12 B) ‖ ciphertext(32 B) ‖ AEAD tag(16 B) )` — exactly
 * 60 raw bytes → ≤ 88 characters of base64.
 *
 * ## AAD on the wrap is empty (AC-DEK-CRYPTO-005)
 *
 * The wrap intentionally carries **no** AAD binding to `(fileId, versionId)`.
 * This is what makes server-side ciphertext **byte-copy** legal under
 * zero-knowledge: a restore or copy operation reuses the source version's
 * `wrappedDek` verbatim on the new row, and the client still decrypts cleanly
 * because the unwrap doesn't depend on a row id the server controls.
 *
 * Threat model: a server that swaps a `wrappedDek` between two of the same
 * user's rows still produces a hard integrity failure — the per-chunk AEAD tag
 * fails because the wrong DEK was unwrapped (see AC-DEK-INTEGRATION-005). A
 * cross-user swap fails the unwrap tag itself (different KEK,
 * AC-DEK-INTEGRATION-006).
 *
 * ## DEK lifecycle
 *
 * - On upload: caller generates 32 random bytes via [generateDek], wraps with
 *   [wrapDek], holds the unwrapped bytes locally for the chunk-encryption pass,
 *   then drops the reference. The wrapped blob is persisted on the
 *   `pending_uploads` row so a Worker resume can re-send it (no key needed, ADR-038).
 * - On download: caller obtains `wrappedDek` from the API response, calls
 *   [unwrapDek] once per file-open, holds the bytes for the decrypt pass, then
 *   drops the reference.
 *
 * Plaintext DEK bytes never reach disk in the clear and never appear in logs.
 *
 * ## Implementation
 *
 * Both functions are thin wrappers over [ChunkCipher.seal] / [ChunkCipher.open]
 * with an empty AAD. The platform AES-256-GCM primitive is the same one the
 * chunk path uses — no separate engine. [generateDek] reads from the platform
 * CSPRNG via [secureRandomBytes].
 */

/** Length of a raw DEK in bytes. AES-256 key length. */
const val DEK_BYTES: Int = 32

/** Length of the wrapped DEK envelope on the wire (`nonce(12) ‖ ct(32) ‖ tag(16)`). */
const val WRAPPED_DEK_BYTES: Int = ChunkCipher.NONCE_BYTES + DEK_BYTES + ChunkCipher.TAG_BYTES

/**
 * Returns a fresh, cryptographically-random 32-byte DEK suitable for a single
 * upload session. Callers must:
 *
 * - Wrap it with [wrapDek] before sending the initiate request.
 * - Hold the unwrapped bytes only for the lifetime of the encrypt pass.
 * - Drop the reference and let the GC reclaim the array; do NOT cache it.
 */
fun generateDek(): ByteArray = secureRandomBytes(DEK_BYTES)

/**
 * Wraps the [dek] under the user's [masterKey] using AES-256-GCM with a random
 * 12-byte nonce and an empty AAD (AC-DEK-CRYPTO-005). Returns the base64-encoded
 * wire envelope.
 *
 * The wrap output is non-deterministic — two calls with identical inputs
 * produce different wrappedDek strings because the nonce is fresh
 * (AC-DEK-CRYPTO-004). This is the desired property: a deterministic wrap
 * would let an observer of the wire detect when two file versions reuse the
 * same DEK (they never should, but the wrap protects the property
 * defensively).
 *
 * @throws IllegalArgumentException if [dek] is not exactly 32 bytes or
 *   [masterKey] is not exactly 32 bytes.
 */
@OptIn(ExperimentalEncodingApi::class)
fun wrapDek(
    dek: ByteArray,
    masterKey: ByteArray,
    chunkCipher: ChunkCipher = defaultChunkCipher(),
): String {
    require(dek.size == DEK_BYTES) { "dek must be $DEK_BYTES bytes, was ${dek.size}" }
    require(masterKey.size == MasterKey.BYTES) {
        "masterKey must be ${MasterKey.BYTES} bytes, was ${masterKey.size}"
    }
    val nonce = secureRandomBytes(ChunkCipher.NONCE_BYTES)
    val sealed = chunkCipher.seal(
        key = masterKey,
        nonce = nonce,
        aad = EMPTY_AAD,
        plaintext = dek,
    )
    // `nonce ‖ ciphertext ‖ tag` per AC-DEK-CRYPTO-001.
    val wire = sealed.toWireBytes()
    check(wire.size == WRAPPED_DEK_BYTES) {
        "wrapped DEK wire size ${wire.size} != expected $WRAPPED_DEK_BYTES"
    }
    return Base64.encode(wire)
}

/**
 * Reverses [wrapDek]: decodes the base64 envelope, splits into
 * `nonce ‖ ciphertext ‖ tag`, and runs AES-256-GCM decrypt under [masterKey].
 *
 * @return The 32-byte DEK on success.
 * @throws AeadIntegrityException if the wrap was produced under a different
 *   masterKey or the envelope is tampered (AC-DEK-CRYPTO-003,
 *   AC-DEK-INTEGRATION-006).
 * @throws IllegalArgumentException if [wrappedDek] is not valid base64 or
 *   decodes to a length other than [WRAPPED_DEK_BYTES].
 */
@OptIn(ExperimentalEncodingApi::class)
fun unwrapDek(
    wrappedDek: String,
    masterKey: ByteArray,
    chunkCipher: ChunkCipher = defaultChunkCipher(),
): ByteArray {
    require(masterKey.size == MasterKey.BYTES) {
        "masterKey must be ${MasterKey.BYTES} bytes, was ${masterKey.size}"
    }
    val wire = try {
        Base64.decode(wrappedDek)
    } catch (e: IllegalArgumentException) {
        throw IllegalArgumentException("wrappedDek is not valid base64", e)
    }
    require(wire.size == WRAPPED_DEK_BYTES) {
        "wrapped DEK wire size ${wire.size} != expected $WRAPPED_DEK_BYTES"
    }
    val nonce = wire.copyOfRange(0, ChunkCipher.NONCE_BYTES)
    val ct = wire.copyOfRange(ChunkCipher.NONCE_BYTES, ChunkCipher.NONCE_BYTES + DEK_BYTES)
    val tag = wire.copyOfRange(ChunkCipher.NONCE_BYTES + DEK_BYTES, wire.size)
    return chunkCipher.open(
        key = masterKey,
        nonce = nonce,
        aad = EMPTY_AAD,
        ciphertext = ct,
        tag = tag,
    )
}

private val EMPTY_AAD = ByteArray(0)

/**
 * Cryptographically-secure random bytes from the platform CSPRNG. Implemented
 * by `SecureRandom` on JVM/Android and `SecRandomCopyBytes` on Apple.
 */
expect fun secureRandomBytes(size: Int): ByteArray
