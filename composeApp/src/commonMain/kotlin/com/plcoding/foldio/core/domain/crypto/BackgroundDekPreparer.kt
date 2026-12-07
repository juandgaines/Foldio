package com.plcoding.foldio.core.domain.crypto

/** A DEK in both envelopes: [wrappedDek] (portable, under the master key) and [localDek] (this device). */
data class PreparedDek(val wrappedDek: String, val localDek: String)

/**
 * Foreground half of a background crypto job (ADR-038 §4): uses the unlocked master key to
 * hand the job a [PreparedDek], so the job itself never needs the master key.
 */
class BackgroundDekPreparer(
    private val vault: MasterKeyVault,
    private val sealer: LocalDekSealer,
    private val chunkCipher: ChunkCipher,
) {

    /**
     * Mints a fresh DEK (external-edit save-back). Returns null when the vault is locked, or
     * gets locked or cleared while sealing.
     *
     * @throws LocalDekSealException if sealing fails.
     */
    suspend fun prepareNew(): PreparedDek? {
        val key = vault.get() ?: return null
        val masterKey = key.copyBytes()
        val dek = generateDek()
        try {
            val wrappedDek = wrapDek(dek, masterKey, chunkCipher)
            val localDek = sealer.seal(dek)
            return if (sessionStillOpen(key)) PreparedDek(wrappedDek = wrappedDek, localDek = localDek) else null
        } finally {
            dek.fill(0)
            masterKey.fill(0)
        }
    }

    /**
     * Re-seals the DEK inside an existing [wrappedDek] (export). Returns null when the vault is
     * locked, or gets locked or cleared while sealing.
     *
     * @throws AeadIntegrityException if [wrappedDek] wasn't wrapped under the current master key.
     * @throws LocalDekSealException if sealing fails.
     */
    suspend fun prepareExisting(wrappedDek: String): PreparedDek? {
        val key = vault.get() ?: return null
        val masterKey = key.copyBytes()
        try {
            val dek = unwrapDek(wrappedDek, masterKey, chunkCipher)
            try {
                val localDek = sealer.seal(dek)
                return if (sessionStillOpen(key)) PreparedDek(wrappedDek = wrappedDek, localDek = localDek) else null
            } finally {
                dek.fill(0)
            }
        } finally {
            masterKey.fill(0)
        }
    }

    // A logout racing the seal may already have run LocalDekSessionCleanup; a key minted
    // after it must not be handed to a job that would outlive the session.
    private fun sessionStillOpen(key: MasterKey): Boolean = vault.get() === key
}
