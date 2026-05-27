package com.plcoding.foldio.settings.domain

import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.Result
import com.plcoding.foldio.filemanagement.domain.StorageUsage

/**
 * Reads the user's server-side storage quota + usage for the Settings →
 * Storage section. Returns the existing [StorageUsage] domain model (owned by
 * the file-management feature) so the breakdown rendering is shared with Home /
 * the file browser rather than duplicated.
 */
interface StorageRepository {

    /** Fetches quota + usage breakdown from `GET /storage/usage`. */
    suspend fun getUsage(): Result<StorageUsage, DataError>
}
