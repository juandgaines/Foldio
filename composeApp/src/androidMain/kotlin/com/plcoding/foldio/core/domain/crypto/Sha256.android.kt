package com.plcoding.foldio.core.domain.crypto

import java.security.MessageDigest

/**
 * Android [sha256] backed by `MessageDigest("SHA-256")` — the JCE provider's
 * native SHA-256, same API as [CiphertextDigest]'s Android actual. `digest()`
 * returns the raw 32-byte hash.
 */
actual fun sha256(bytes: ByteArray): ByteArray =
    MessageDigest.getInstance("SHA-256").digest(bytes)
