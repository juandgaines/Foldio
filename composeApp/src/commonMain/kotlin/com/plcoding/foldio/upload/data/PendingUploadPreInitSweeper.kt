package com.plcoding.foldio.upload.data

import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import com.plcoding.foldio.upload.data.database.PendingUploadDao
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Boot-time cleanup for orphaned pre-init `pending_uploads` placeholders.
 *
 * Fix-7 (Option A, user #10) inserts a placeholder row keyed on the
 * client-generated `fileId` at the start of `UploadRepositoryImpl.upload()`
 * so the Sync feed surfaces the upload during the encrypt + initiate window.
 * If the host process dies before initiate returns the real `uploadId`, the
 * placeholder is unrecoverable (no server session to re-enter, no temp blob
 * that would survive a fresh encrypt pass) — left behind it would pin a
 * stale Queued row to the Sync feed forever.
 *
 * Bound as a `createdAtStart` Koin `single` so the cleanup runs during
 * `initKoin` on the process-lifetime application scope (no floating coroutine
 * scope per WARN-002); a `deleteAllPreInit()` failure logs through the DAO
 * and never blocks boot.
 *
 * Mirrors the `EditTempSweeper` shape so the wider boot-time-cleanup pattern
 * stays uniform across modules.
 */
internal class PendingUploadPreInitSweeper(
    pendingUploadDao: PendingUploadDao,
    applicationScope: CoroutineScope,
    dispatchers: DispatcherProvider,
) {
    init {
        applicationScope.launch(dispatchers.io) {
            pendingUploadDao.deleteAllPreInit()
        }
    }
}
