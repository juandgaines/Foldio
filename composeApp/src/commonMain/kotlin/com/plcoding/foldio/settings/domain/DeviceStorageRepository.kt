package com.plcoding.foldio.settings.domain

import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.Result

/**
 * Assembles the Settings → Storage "Device storage" breakdown
 * ([DeviceStorageReport]) from the raw platform numbers
 * ([com.plcoding.foldio.core.domain.storage.DeviceStorageProvider]) plus the
 * offline-downloads byte total (Unit 2, issue #162).
 *
 * Kept distinct from [StorageRepository] (server-side quota via
 * `GET /storage/usage`, still used by Home + the upload quota guard, AC
 * U2-REG-001) — this one reports *physical device* storage, not the account
 * quota.
 */
interface DeviceStorageRepository {

    /**
     * One-shot device-storage report. Returns [DataError] (rather than leaving
     * the call to throw) so the ViewModel can keep the card in its skeleton
     * state and surface a recoverable snackbar without blanking the screen
     * (AC U2-ERR-001, REL-001).
     */
    suspend fun getReport(): Result<DeviceStorageReport, DataError>
}
