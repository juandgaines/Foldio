package com.plcoding.foldio.core.designsystem.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import foldio.composeapp.generated.resources.Res
import foldio.composeapp.generated.resources.ds_pagination_end_a11y
import foldio.composeapp.generated.resources.ds_pagination_end_with_count
import foldio.composeapp.generated.resources.ds_pagination_load_more
import foldio.composeapp.generated.resources.ds_pagination_loading_more
import foldio.composeapp.generated.resources.ds_pagination_loading_more_a11y
import foldio.composeapp.generated.resources.ds_pagination_no_more_items
import org.jetbrains.compose.resources.stringResource

/**
 * Pagination footer per Figma `pagination-footer` (1154:2592). 390×64
 * horizontal row with three semantic states:
 *
 * - [IDLE]    -> trailing "Load more" affordance.
 * - [LOADING] -> leading spinner + "Loading more…" copy.
 * - [END]     -> centered "End of list · <n> items" copy.
 *
 * Paging 3 LoadState.Error is intentionally NOT modelled here — Figma
 * doesn't define an inline error treatment for the footer; surfaces handle
 * pagination errors with `FoldioInlineCard` (kind = ERROR) above the list.
 */
enum class PaginationFooterState {
    IDLE,
    LOADING,
    END,
}

@Composable
fun FoldioPaginationFooter(
    state: PaginationFooterState,
    modifier: Modifier = Modifier,
    onLoadMore: () -> Unit = {},
    totalItemCount: Int = 0,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(64.dp)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        when (state) {
            PaginationFooterState.IDLE -> {
                FoldioGhostButton(
                    text = stringResource(Res.string.ds_pagination_load_more),
                    onClick = onLoadMore,
                    size = FoldioButtonSize.XS,
                )
            }
            PaginationFooterState.LOADING -> {
                val a11y = stringResource(Res.string.ds_pagination_loading_more_a11y)
                Row(
                    modifier = Modifier.semantics {
                        contentDescription = a11y
                        liveRegion = LiveRegionMode.Polite
                    },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        color = MaterialTheme.colorScheme.primary,
                        strokeWidth = 2.dp,
                    )
                    Text(
                        text = stringResource(Res.string.ds_pagination_loading_more),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            PaginationFooterState.END -> {
                val a11y = if (totalItemCount > 0) {
                    stringResource(Res.string.ds_pagination_end_a11y, totalItemCount)
                } else {
                    stringResource(Res.string.ds_pagination_no_more_items)
                }
                Box(
                    modifier = Modifier.semantics {
                        contentDescription = a11y
                    },
                    contentAlignment = Alignment.Center,
                ) {
                    val text = if (totalItemCount > 0) {
                        stringResource(Res.string.ds_pagination_end_with_count, totalItemCount)
                    } else {
                        stringResource(Res.string.ds_pagination_no_more_items)
                    }
                    Text(
                        text = text,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
