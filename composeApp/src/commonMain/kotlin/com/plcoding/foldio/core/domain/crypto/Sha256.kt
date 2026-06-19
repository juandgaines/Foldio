package com.plcoding.foldio.core.domain.crypto

/**
 * One-shot SHA-256 returning the **raw 32 digest bytes** (no hex, no prefix).
 *
 * Distinct from [sha256Hex] (which returns a 64-char hex string for the upload
 * chunk-checksum wire contract). This raw variant exists for the zero-knowledge
 * authKey wire value: the client sends `Base64.encode(sha256(argon2idOutput))`
 * so the raw Argon2id output never reaches server memory — the server then
 * applies its own second SHA-256 before comparing against the stored hash.
 *
 * The result is always [KdfParams.OUTPUT_BYTES] (32) bytes — base64-encoding it
 * yields the exact 32-byte payload the backend base64-decodes and re-hashes.
 */
expect fun sha256(bytes: ByteArray): ByteArray
