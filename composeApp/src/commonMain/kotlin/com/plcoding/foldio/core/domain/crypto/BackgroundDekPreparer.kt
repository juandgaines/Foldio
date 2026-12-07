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
     * Mints a fresh DEK (external-edit save-back). Returns null when the vault is locked.
     *
     * @throws LocalDekSealException if sealing fails.
     */
    suspend fun prepareNew(): PreparedDek? {
        val masterKey = vault.get()?.copyBytes() ?: return null
        val dek = generateDek()
        try {
            val wrappedDek = wrapDek(dek, masterKey, chunkCipher)
            return PreparedDek(wrappedDek = wrappedDek, localDek = sealer.seal(dek))
        } finally {
            dek.fill(0)
            masterKey.fill(0)
        }
    }

    /**
     * Re-seals the DEK inside an existing [wrappedDek] (export). Returns null when the vault is locked.
     *
     * @throws AeadIntegrityException if [wrappedDek] wasn't wrapped under the current master key.
     * @throws LocalDekSealException if sealing fails.
     */
    suspend fun prepareExisting(wrappedDek: String): PreparedDek? {
        val masterKey = vault.get()?.copyBytes() ?: return null
        try {
            val dek = unwrapDek(wrappedDek, masterKey, chunkCipher)
            try {
                return PreparedDek(wrappedDek = wrappedDek, localDek = sealer.seal(dek))
            } finally {
                dek.fill(0)
            }
        } finally {
            masterKey.fill(0)
        }
    }
}
