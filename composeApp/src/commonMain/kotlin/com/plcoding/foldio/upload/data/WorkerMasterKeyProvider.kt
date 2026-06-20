package com.plcoding.foldio.upload.data

import com.plcoding.foldio.core.domain.crypto.MasterKey
import com.plcoding.foldio.core.domain.crypto.MasterKeyStore
import com.plcoding.foldio.core.domain.crypto.MasterKeyVault

/**
 * Master-key source for background upload code paths (R5.2c `UploadWorker` /
 * `ExternalEditUploadWorker` on Android, `BGTaskScheduler` handler on iOS).
 *
 * Primary source is the hardware Worker slot ([MasterKeyStore.unwrapWorkerKey],
 * ADR-011) — the only key available after process death, when the foreground
 * [MasterKeyVault] is empty.
 *
 * **Foreground-vault fallback (device-tested):** a save-back / upload Worker is
 * frequently kicked off by a FOREGROUND action (external-edit close, an in-app
 * upload) and runs while the app is alive and unlocked — so the vault holds the
 * same master key. The hardware slot proved unreliable in practice
 * (`unwrapWorkerKey` returned `null` even with a blob present — a StrongBox /
 * keystore-alias mismatch), which terminally failed save-back with "master key
 * slot empty". Falling back to the vault when the slot is unavailable AND the
 * vault is unlocked makes foreground-triggered uploads robust to that flakiness.
 * It does NOT weaken the post-death contract: after a kill the vault is empty,
 * so the fallback yields `null` exactly as before and the slot remains the only
 * source (this relaxes ADR-011's "never touch the vault" to "prefer the slot,
 * fall back to the vault only while unlocked").
 */
class WorkerMasterKeyProvider(
    private val masterKeyStore: MasterKeyStore,
    private val masterKeyVault: MasterKeyVault,
) {
    /**
     * Returns the master key from the hardware Worker slot, falling back to the
     * in-memory foreground vault when the slot is unavailable (empty / corrupt /
     * keystore-alias mismatch) and the app is currently unlocked. `null` only
     * when BOTH are unavailable (e.g. true background run after process death
     * before any unlock).
     */
    suspend fun unwrapWorkerKey(): MasterKey? =
        masterKeyStore.unwrapWorkerKey() ?: masterKeyVault.get()
}
