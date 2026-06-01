package com.plcoding.foldio.filemanagement.domain

import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.domain.util.Error

/**
 * Feature-local error type for file-management conflicts that don't fit
 * the core transport/persistence taxonomy. Implements [DataError] so
 * Result<_, DataError> contracts across the repository boundary still
 * hold — but kept in the feature's domain so core doesn't have to know
 * about DuplicateName / CircularMove / etc.
 */
sealed interface FileManagementError : DataError, Error {
    data object DuplicateName : FileManagementError
    data object CircularMove : FileManagementError
    data class VersionConflict(val currentVersionId: String) : FileManagementError
    data object ActiveUpload : FileManagementError

    /**
     * Returned for `STORAGE_QUOTA_EXCEEDED` on 409 responses from the copy
     * endpoint (see `FilesApiService.copyFile` KDoc and AC-DEK-API-004). The VM
     * uses this variant to render the actionable "you've used your storage
     * limit" message instead of the generic CONFLICT copy.
     */
    data object StorageQuotaExceeded : FileManagementError
}
