package com.plcoding.foldio.filemanagement.presentation.util

import com.plcoding.foldio.core.domain.util.DataError
import com.plcoding.foldio.core.presentation.util.UiText
import com.plcoding.foldio.core.presentation.util.toUiText
import com.plcoding.foldio.filemanagement.domain.FileManagementError
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.error_active_upload
import foldio.composeapp.generated.resources.error_circular_move
import foldio.composeapp.generated.resources.error_duplicate_name
import foldio.composeapp.generated.resources.error_version_conflict
import foldio.composeapp.generated.resources.upload_error_storage_quota_exceeded

/**
 * Maps a file-management error to UiText. Keeps feature-specific conflict
 * strings out of the core DataErrorToUiText.
 */
fun FileManagementError.toUiText(): UiText = when (this) {
    FileManagementError.DuplicateName -> UiText.Resource(Res.string.error_duplicate_name)
    FileManagementError.CircularMove -> UiText.Resource(Res.string.error_circular_move)
    is FileManagementError.VersionConflict -> UiText.Resource(Res.string.error_version_conflict)
    FileManagementError.ActiveUpload -> UiText.Resource(Res.string.error_active_upload)
    FileManagementError.StorageQuotaExceeded ->
        UiText.Resource(Res.string.upload_error_storage_quota_exceeded)
}

/**
 * Routes a `DataError` to the right mapping: `FileManagementError` variants
 * get the feature-specific string; everything else falls back to the core
 * `DataError.toUiText()`. Shared between `FileBrowserViewModel`,
 * `MovePickerViewModel`, and the `FileBrowserScreen` refresh-error snackbar.
 */
fun DataError.toDispatchedUiText(): UiText = when (this) {
    is FileManagementError -> toUiText()
    else -> toUiText()
}
