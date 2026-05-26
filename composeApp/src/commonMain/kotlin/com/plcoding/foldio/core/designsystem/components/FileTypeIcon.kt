package com.plcoding.foldio.core.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Coloured file-type square (icon over a tinted rounded box). The colour maps to
 * the file's extension category (blue for images, red for video, …) via
 * [rememberFileTypeStyle].
 *
 * Sizing is parameterised so a larger variant can be requested without forking
 * the component (stateless, all sizing hoisted to the caller). The defaults
 * ([DEFAULT_CONTAINER_SIZE] / [DEFAULT_GLYPH_SIZE] / 8dp corner) keep every
 * existing call site rendering exactly as before. The Sync transfer/failed rows
 * pass the 48dp box / 22dp glyph / 10dp corner from `file-list-item · v2`
 * (sync-rows-spec §2).
 *
 * @param containerSize edge length of the coloured square.
 * @param glyphSize edge length of the inner icon glyph.
 * @param shape the box clip shape (defaults to an 8dp rounded square; Sync passes
 *   a 10dp `RoundedCornerShape`).
 */
@Composable
fun FileTypeIcon(
    isFolder: Boolean,
    extension: String?,
    modifier: Modifier = Modifier,
    containerSize: Dp = DEFAULT_CONTAINER_SIZE,
    glyphSize: Dp = DEFAULT_GLYPH_SIZE,
    shape: Shape = RoundedCornerShape(8.dp),
) {
    val style = rememberFileTypeStyle(isFolder = isFolder, extension = extension)

    Box(
        modifier = modifier
            .size(containerSize)
            .clip(shape)
            .background(style.backgroundColor),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = style.icon,
            contentDescription = null,
            tint = style.iconTint,
            modifier = Modifier.size(glyphSize),
        )
    }
}

/** Default 40dp box / 24dp glyph — matches every pre-existing call site. */
val DEFAULT_CONTAINER_SIZE: Dp = 40.dp
val DEFAULT_GLYPH_SIZE: Dp = 24.dp
