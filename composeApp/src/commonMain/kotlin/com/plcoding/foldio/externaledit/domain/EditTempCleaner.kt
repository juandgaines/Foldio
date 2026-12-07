package com.plcoding.foldio.externaledit.domain

/**
 * Narrow domain seam for clearing the transient decrypted edit-temp plaintext,
 * so the Settings "Clear cache" path can wipe it without depending on the
 * external-edit feature's concrete data class (constitution §II — no lateral
 * feature → feature data-layer dependency). Implemented by the platform
 * edit-temp store.
 */
interface EditTempCleaner {
    /** Deletes all edit-temp plaintext and its save-back keys. Idempotent, best-effort, never throws. */
    suspend fun deleteAll()
}
