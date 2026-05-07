package com.plcoding.foldio.core.designsystem.components

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * Binary switch per Figma `toggle` (816:190). Wraps Material 3 [Switch] with
 * the project palette: primary thumb track when on, surfaceVariant when off.
 *
 * Settings (Wave 6) is the first consumer.
 *
 * TODO(DSM-003 design audit): Figma calls for a 180×44 container. Currently
 * we use Material 3 defaults (~52×32). Verify on first consumer (Settings)
 * whether 180×44 is the row container (label + switch) or the glyph itself,
 * and apply `Modifier.size(width = 180.dp, height = 44.dp)` if the latter.
 */
@Composable
fun FoldioSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier,
        enabled = enabled,
        colors = SwitchDefaults.colors(
            checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
            checkedTrackColor = MaterialTheme.colorScheme.primary,
            checkedBorderColor = MaterialTheme.colorScheme.primary,
            uncheckedThumbColor = MaterialTheme.colorScheme.onSurfaceVariant,
            uncheckedTrackColor = MaterialTheme.colorScheme.surfaceVariant,
            uncheckedBorderColor = MaterialTheme.colorScheme.outline,
        ),
    )
}
