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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.plcoding.foldio.core.designsystem.theme.FoldioTheme
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.action_add
import org.jetbrains.compose.resources.stringResource

@Composable
fun FoldioFab(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: @Composable () -> Unit = {
        Icon(
            imageVector = Icons.Default.Add,
            contentDescription = stringResource(Res.string.action_add),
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
        modifier = modifier
            .size(56.dp)
            .semantics {
                role = Role.Button
                if (!enabled) disabled()
            },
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
