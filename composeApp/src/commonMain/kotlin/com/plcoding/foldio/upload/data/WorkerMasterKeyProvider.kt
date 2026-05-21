package com.plcoding.foldio.upload.data

import com.plcoding.foldio.core.domain.crypto.MasterKey
import com.plcoding.foldio.core.domain.crypto.MasterKeyStore

/**
 * Single injection point for background upload code paths (R5.2c
 * `UploadWorker` on Android, `BGTaskScheduler` handler on iOS) so they NEVER
 * touch [com.plcoding.foldio.core.domain.crypto.MasterKeyVault] — the vault
 * is an in-memory foreground concern and is empty after process death, which
 * is exactly when a Worker / BGTask handler would be running. See ADR-011.
 *
 * Worker-slot lifecycle (enrol on login / clear on logout) lives in
 * `AuthRepositoryImpl` + `TokenRefresher`; this provider only exposes the
 * read side.
 */
class WorkerMasterKeyProvider(
    private val masterKeyStore: MasterKeyStore,
) {
    /**
     * Returns the master key from the platform Worker secure-storage slot or
     * `null` if no slot has been enrolled (e.g. user is logged out, or the
     * device is in direct-boot mode / pre-first-unlock).
     */
    suspend fun unwrapWorkerKey(): MasterKey? = masterKeyStore.unwrapWorkerKey()
}
