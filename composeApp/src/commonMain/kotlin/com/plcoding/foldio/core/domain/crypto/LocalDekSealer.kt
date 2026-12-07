package com.plcoding.foldio.core.domain.crypto

/**
 * Seals one file's DEK under a single device-bound key so a background job can open it
 * with no user present and no master key (ADR-038 §2–3). Android: Keystore AES-GCM;
 * iOS: Secure Enclave P-256 ECIES.
 *
 * A `localDek` is opaque base64 whose size is platform-specific; callers must not parse it.
 */
interface LocalDekSealer {

    /**
     * Seals [dek] into a `localDek`, creating the device key on first use. The caller
     * still owns [dek] and must zero it.
     *
     * @throws LocalDekSealException if the device key can't be created or used.
     */
    suspend fun seal(dek: ByteArray): String

    /** Returns the DEK, or null when the device key is gone or [localDek] is malformed/tampered. */
    suspend fun open(localDek: String): ByteArray?

    /** Deletes the device key, which invalidates every `localDek` sealed so far (logout). */
    suspend fun clear()
}

class LocalDekSealException(message: String, cause: Throwable? = null) : Exception(message, cause)
