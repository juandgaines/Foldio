package com.plcoding.foldio.filemanagement.presentation.util

import com.plcoding.foldio.core.presentation.util.UiText
import com.plcoding.foldio.filemanagement.domain.FileManagementError
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.error_active_upload
import foldio.composeapp.generated.resources.error_circular_move
import foldio.composeapp.generated.resources.error_duplicate_name
import foldio.composeapp.generated.resources.error_version_conflict

/**
 * Maps a file-management error to UiText. Keeps feature-specific conflict
 * strings out of the core DataErrorToUiText.
 *
 * ViewModels dispatch at the call site:
 * ```
 * val uiText = if (error is FileManagementError) error.toUiText() else error.toUiText()
 * ```
 * The compiler resolves the receiver type: the first branch picks this
 * extension; the else uses the core `DataError.toUiText()`.
 */
fun FileManagementError.toUiText(): UiText = when (this) {
    FileManagementError.DuplicateName -> UiText.Resource(Res.string.error_duplicate_name)
    FileManagementError.CircularMove -> UiText.Resource(Res.string.error_circular_move)
    is FileManagementError.VersionConflict -> UiText.Resource(Res.string.error_version_conflict)
    FileManagementError.ActiveUpload -> UiText.Resource(Res.string.error_active_upload)
}
