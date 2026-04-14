package com.plcoding.foldio.core.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.automirrored.filled.Article
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Slideshow
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.plcoding.foldio.core.designsystem.theme.FoldioAccent
import com.plcoding.foldio.core.designsystem.theme.FoldioError
import com.plcoding.foldio.core.designsystem.theme.FoldioOffline
import com.plcoding.foldio.core.designsystem.theme.FoldioPrimary
import com.plcoding.foldio.core.designsystem.theme.FoldioSuccess
import com.plcoding.foldio.core.designsystem.theme.FoldioTheme
import com.plcoding.foldio.core.designsystem.theme.FoldioWarning

data class FileTypeStyle(
    val icon: ImageVector,
    val backgroundColor: Color,
    val iconTint: Color,
)

fun resolveFileTypeStyle(
    isFolder: Boolean,
    extension: String?,
    folderBackground: Color,
    folderIconTint: Color,
): FileTypeStyle {
    if (isFolder) {
        return FileTypeStyle(
            icon = Icons.Default.Folder,
            backgroundColor = folderBackground,
            iconTint = folderIconTint,
        )
    }
    return when (extension?.lowercase()) {
        "png", "jpg", "jpeg", "gif", "webp" -> FileTypeStyle(
            icon = Icons.Default.Image,
            backgroundColor = FoldioPrimary,
            iconTint = Color.White,
        )
        "pdf" -> FileTypeStyle(
            icon = Icons.Default.PictureAsPdf,
            backgroundColor = FoldioError,
            iconTint = Color.White,
        )
        "mp4", "mov", "avi" -> FileTypeStyle(
            icon = Icons.Default.Videocam,
            backgroundColor = FoldioAccent,
            iconTint = Color.White,
        )
        "doc", "docx" -> FileTypeStyle(
            icon = Icons.Default.Description,
            backgroundColor = FoldioPrimary,
            iconTint = Color.White,
        )
        "xls", "xlsx" -> FileTypeStyle(
            icon = Icons.Default.TableChart,
            backgroundColor = FoldioSuccess,
            iconTint = Color.White,
        )
        "ppt", "pptx" -> FileTypeStyle(
            icon = Icons.Default.Slideshow,
            backgroundColor = FoldioWarning,
            iconTint = Color.White,
        )
        "zip", "rar" -> FileTypeStyle(
            icon = Icons.Default.Archive,
            backgroundColor = FoldioOffline,
            iconTint = Color.White,
        )
        "txt", "md" -> FileTypeStyle(
            icon = Icons.AutoMirrored.Default.Article,
            backgroundColor = FoldioOffline,
            iconTint = Color.White,
        )
        else -> FileTypeStyle(
            icon = Icons.AutoMirrored.Default.InsertDriveFile,
            backgroundColor = FoldioOffline,
            iconTint = Color.White,
        )
    }
}

@Composable
fun FileTypeIcon(
    isFolder: Boolean,
    extension: String?,
    modifier: Modifier = Modifier,
) {
    val style = resolveFileTypeStyle(
        isFolder = isFolder,
        extension = extension,
        folderBackground = MaterialTheme.colorScheme.surfaceVariant,
        folderIconTint = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    Box(
        modifier = modifier
            .size(40.dp)
            .clip(FoldioTheme.shapes.thumbnailShape)
            .background(style.backgroundColor),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = style.icon,
            contentDescription = null,
            tint = style.iconTint,
            modifier = Modifier.size(24.dp),
        )
    }
}
