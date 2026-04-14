package com.plcoding.foldio.core.designsystem.components

import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.plcoding.foldio.core.designsystem.theme.FoldioTheme

@Composable
fun FoldioFab(
    onClick: () -> Unit,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    icon: @Composable () -> Unit = {
        Icon(
            imageVector = Icons.Default.Add,
            contentDescription = "Add",
            tint = if (enabled) {
                MaterialTheme.colorScheme.onPrimary
            } else {
                MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.6f)
            },
        )
    },
) {
    FloatingActionButton(
        onClick = { if (enabled) onClick() },
        modifier = modifier.size(56.dp),
        shape = FoldioTheme.shapes.fabShape,
        containerColor = if (enabled) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)
        },
        elevation = FloatingActionButtonDefaults.elevation(
            defaultElevation = 6.dp,
        ),
    ) {
        icon()
    }
}
