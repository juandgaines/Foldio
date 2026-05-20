package com.plcoding.foldio.upload.data

import com.plcoding.foldio.core.domain.crypto.MasterKey
import com.plcoding.foldio.core.domain.crypto.MasterKeyStore

/**
 * [FUTURE-PHASE] STUB — not for end-user use. Bound in DI this PR (R5.2b);
 * consumed by the R5.2c `UploadWorker` (Android) and `BGTaskScheduler` handler
 * (iOS) once those land. R5.2b owns the Worker-slot lifecycle (enrol on
 * login / clear on logout) plus this provider so the consumer wiring in the
 * next PR is a small diff.
 *
 * Single injection point for background upload code paths so they NEVER touch
 * [com.plcoding.foldio.core.domain.crypto.MasterKeyVault] — the vault is an
 * in-memory foreground concern and is empty after process death, which is
 * exactly when a Worker / BGTask handler would be running. See ADR-011.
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
