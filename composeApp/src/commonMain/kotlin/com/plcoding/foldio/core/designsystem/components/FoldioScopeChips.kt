package com.plcoding.foldio.core.designsystem.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.ds_scope_chips_current
import foldio.composeapp.generated.resources.ds_scope_chips_everywhere
import org.jetbrains.compose.resources.stringResource

/**
 * Two-option search-scope toggle per Figma `scope-chips` (1204:6736).
 * `Current` (within the active folder) vs `Everywhere` (full library).
 */
enum class SearchScope {
    CURRENT,
    EVERYWHERE,
}

@Composable
fun FoldioScopeChips(
    scope: SearchScope,
    onScopeChange: (SearchScope) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        ScopeChip(
            selected = scope == SearchScope.CURRENT,
            label = stringResource(Res.string.ds_scope_chips_current),
            onClick = { onScopeChange(SearchScope.CURRENT) },
        )
        ScopeChip(
            selected = scope == SearchScope.EVERYWHERE,
            label = stringResource(Res.string.ds_scope_chips_everywhere),
            onClick = { onScopeChange(SearchScope.EVERYWHERE) },
        )
    }
}

@Composable
private fun ScopeChip(selected: Boolean, label: String, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label) },
        colors = FilterChipDefaults.filterChipColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
            labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
            selectedContainerColor = MaterialTheme.colorScheme.primary,
            selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
        ),
    )
}
