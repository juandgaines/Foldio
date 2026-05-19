package com.plcoding.foldio.core.designsystem.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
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

/**
 * @param currentVisible when false the `Current` chip is omitted from the
 *   strip (AC-W6-030: hidden at root, where there is no "current" folder).
 *   The caller is responsible for never passing `scope = CURRENT` while
 *   [currentVisible] is false.
 * @param everywhereEnabled when false the `Everywhere` chip renders in a
 *   visually disabled state and ignores taps (AC-W6-015 / OFF-002: offline
 *   disables Everywhere). Selection state is unaffected.
 * @param currentLabel optional override for the `Current` chip label. When
 *   non-null replaces the default "Current" copy — used by Search to show
 *   the launching folder's name (e.g. "Projects") instead of the generic
 *   word. When null the default `ds_scope_chips_current` string is used,
 *   keeping the API back-compat for any non-Search caller.
 */
@Composable
fun FoldioScopeChips(
    scope: SearchScope,
    onScopeChange: (SearchScope) -> Unit,
    modifier: Modifier = Modifier,
    currentVisible: Boolean = true,
    everywhereEnabled: Boolean = true,
    currentLabel: String? = null,
) {
    Row(
        modifier = modifier
            .height(44.dp)
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (currentVisible) {
            ScopeChip(
                selected = scope == SearchScope.CURRENT,
                label = currentLabel ?: stringResource(Res.string.ds_scope_chips_current),
                onClick = { onScopeChange(SearchScope.CURRENT) },
                enabled = true,
            )
        }
        ScopeChip(
            selected = scope == SearchScope.EVERYWHERE,
            label = stringResource(Res.string.ds_scope_chips_everywhere),
            onClick = { onScopeChange(SearchScope.EVERYWHERE) },
            enabled = everywhereEnabled,
        )
    }
}

@Composable
private fun ScopeChip(
    selected: Boolean,
    label: String,
    onClick: () -> Unit,
    enabled: Boolean,
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        enabled = enabled,
        label = { Text(label) },
        colors = FilterChipDefaults.filterChipColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant,
            labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
            selectedContainerColor = MaterialTheme.colorScheme.primary,
            selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
        ),
    )
}
