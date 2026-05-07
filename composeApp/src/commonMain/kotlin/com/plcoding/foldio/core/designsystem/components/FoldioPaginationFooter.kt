package com.plcoding.foldio.core.designsystem.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/**
 * Pagination footer per Figma `pagination-footer` (1154:2592) plus an extra
 * `ERROR` value to support Paging 3 `LoadState.Error` (delta open-question
 * #3 default = ship the error rendering rather than swallow it).
 */
enum class PaginationFooterState {
    IDLE,
    LOADING,
    END,
    ERROR,
}

@Composable
fun FoldioPaginationFooter(
    state: PaginationFooterState,
    modifier: Modifier = Modifier,
    onRetry: () -> Unit = {},
) {
    when (state) {
        PaginationFooterState.IDLE -> Unit
        PaginationFooterState.LOADING -> Box(
            modifier = modifier
                .fillMaxWidth()
                .height(64.dp),
            contentAlignment = Alignment.Center,
        ) {
            CircularProgressIndicator(
                modifier = Modifier.size(28.dp),
                color = MaterialTheme.colorScheme.primary,
                strokeWidth = 2.dp,
            )
        }
        PaginationFooterState.END -> Box(
            modifier = modifier
                .fillMaxWidth()
                .padding(vertical = 20.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "No more items",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        PaginationFooterState.ERROR -> Column(
            modifier = modifier
                .fillMaxWidth()
                .padding(vertical = 20.dp, horizontal = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "Couldn't load more",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.error,
                textAlign = TextAlign.Center,
            )
            FoldioSecondaryButton(
                text = "Retry",
                onClick = onRetry,
                size = FoldioButtonSize.XS,
            )
        }
    }
}
