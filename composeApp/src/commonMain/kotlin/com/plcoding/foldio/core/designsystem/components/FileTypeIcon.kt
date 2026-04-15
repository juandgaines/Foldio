package com.plcoding.foldio.core.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.plcoding.foldio.core.designsystem.theme.FoldioTheme

@Composable
fun FileTypeIcon(
    isFolder: Boolean,
    extension: String?,
    modifier: Modifier = Modifier,
) {
    val style = rememberFileTypeStyle(isFolder = isFolder, extension = extension)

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
