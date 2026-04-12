package com.plcoding.foldio.core.designsystem.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember

object FoldioTheme {
    val spacing: FoldioSpacing
        @Composable
        get() = LocalFoldioSpacing.current

    val shapes: FoldioShapes
        @Composable
        get() = LocalFoldioShapes.current

    val authTypography: FoldioAuthTypography
        @Composable
        get() = LocalFoldioAuthTypography.current
}

@Composable
fun FoldioTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) FoldioDarkColorScheme else FoldioLightColorScheme
    val extendedColors = if (darkTheme) DarkExtendedColors else LightExtendedColors
    val spacing = remember { FoldioSpacing() }
    val shapes = remember { FoldioShapes() }
    val authTypography = remember { FoldioAuthTypography() }

    CompositionLocalProvider(
        LocalFoldioExtendedColors provides extendedColors,
        LocalFoldioSpacing provides spacing,
        LocalFoldioShapes provides shapes,
        LocalFoldioAuthTypography provides authTypography
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = FoldioTypography,
            content = content
        )
    }
}
