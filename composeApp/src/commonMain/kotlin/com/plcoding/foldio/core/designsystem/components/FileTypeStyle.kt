package com.plcoding.foldio.core.designsystem.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Article
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Slideshow
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.plcoding.foldio.core.designsystem.theme.extended

data class FileTypeStyle(
    val icon: ImageVector,
    val backgroundColor: Color,
    val iconTint: Color,
)

/**
 * Resolves the icon + semantic colors for a given file type. Routes every
 * color through `MaterialTheme.colorScheme` / `.extended` so tokens stay
 * in sync with the rest of the design system (no raw `Color.White` or
 * top-level `FoldioPrimary` references).
 */
@Composable
@ReadOnlyComposable
fun rememberFileTypeStyle(
    isFolder: Boolean,
    extension: String?,
): FileTypeStyle {
    val colorScheme = MaterialTheme.colorScheme
    val extended = colorScheme.extended

    if (isFolder) {
        return FileTypeStyle(
            icon = Icons.Default.Folder,
            backgroundColor = colorScheme.surfaceVariant,
            iconTint = colorScheme.onSurfaceVariant,
        )
    }
    return when (extension?.lowercase()) {
        "png", "jpg", "jpeg", "gif", "webp" -> FileTypeStyle(
            icon = Icons.Default.Image,
            backgroundColor = colorScheme.primary,
            iconTint = colorScheme.onPrimary,
        )
        "pdf" -> FileTypeStyle(
            icon = Icons.Default.PictureAsPdf,
            backgroundColor = colorScheme.error,
            iconTint = colorScheme.onError,
        )
        // Figma DS file-list-item: video category is RED (the `rememberFileTypeStyle`
        // KDoc + sync-rows-spec §2 both call out "red for video"). Use the same
        // `error`/`onError` token PDF uses — `tertiary` (purple) was a miscolor.
        "mp4", "mov", "avi" -> FileTypeStyle(
            icon = Icons.Default.Videocam,
            backgroundColor = colorScheme.error,
            iconTint = colorScheme.onError,
        )
        "doc", "docx" -> FileTypeStyle(
            icon = Icons.Default.Description,
            backgroundColor = colorScheme.primary,
            iconTint = colorScheme.onPrimary,
        )
        "xls", "xlsx" -> FileTypeStyle(
            icon = Icons.Default.TableChart,
            backgroundColor = extended.success,
            iconTint = extended.onSuccess,
        )
        "ppt", "pptx" -> FileTypeStyle(
            icon = Icons.Default.Slideshow,
            backgroundColor = extended.warning,
            iconTint = extended.onWarning,
        )
        "zip", "rar" -> FileTypeStyle(
            icon = Icons.Default.Archive,
            backgroundColor = extended.offline,
            iconTint = extended.onOffline,
        )
        "txt", "md" -> FileTypeStyle(
            icon = Icons.AutoMirrored.Default.Article,
            backgroundColor = extended.offline,
            iconTint = extended.onOffline,
        )
        else -> FileTypeStyle(
            icon = Icons.AutoMirrored.Default.InsertDriveFile,
            backgroundColor = extended.offline,
            iconTint = extended.onOffline,
        )
    }
}
